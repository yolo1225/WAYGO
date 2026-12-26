<script setup lang="ts">
import { computed, nextTick, onMounted, onScopeDispose, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { apiClient } from '../api/client'
import { apiError, useCollection } from '../composables/useCollection'
import { dateLabel } from '../api/types'
import { useSessionStore } from '../stores/session'
import FeedbackState from '../components/FeedbackState.vue'

interface Summary { reportId: string; targetKind: string; status: string; assigneeId: string | null; createdAt: string }
interface Handler { userId: string; nickname: string | null }
interface Action { action: string; actorId: string; createdAt: string; internalNote: string | null; publicResult: string | null; assigneeId: string | null }
interface Evidence { position: number; userId?: string; nickname?: string; tripId?: string; origin?: string; destination?: string; departureStart?: string; departureEnd?: string; status?: string; messageId?: string; conversationId?: string; senderId?: string; createdAt?: string; text?: string }
interface Detail { reportId: string; targetKind: string; status: string; createdAt: string; publicResult: string | null; targetId: string | null; reason: string; evidence: Evidence[]; actions: Action[] }
const session = useSessionStore(), route = useRoute(), router = useRouter()
const can = (permission: string) => session.profile?.permissions?.includes(permission) ?? false
const canQueue = computed(() => can('REPORT_QUEUE_READ'))
const canAssign = computed(() => can('REPORT_ASSIGN'))
const canHandle = computed(() => can('REPORT_HANDLE'))
const allowed = computed(() => canQueue.value || canAssign.value || canHandle.value)
const states: Record<string, string> = { PENDING: '待处理', PROCESSING: '处理中', CLOSED: '已关闭' }
const kinds: Record<string, string> = { USER: '账号', TRIP: '行程', MESSAGE: '消息', FEEDBACK: '反馈' }
const actions: Record<string, string> = { ASSIGN: '分派', REASSIGN: '改派', READ_EVIDENCE: '查看证据', START: '开始处理', CLOSE: '结案' }
const statusFilter = ref(''), assignmentFilter = ref(''), assigneeFilter = ref('')
const filters = ref('')
const queue = useCollection<Summary>(() => canQueue.value ? `/admin/reports?${filters.value}` : '')
const handlers = useCollection<Handler>(() => canAssign.value ? '/admin/report-handlers' : '')
const selectedId = ref(''), handlerId = ref('')
const detail = ref<Detail | null>(null), reading = ref(false), busy = ref(false)
const error = ref(''), notice = ref(''), permissionError = ref('')
const internalNote = ref(''), publicResult = ref('')
const noteInput = ref<HTMLTextAreaElement | null>(null), resultInput = ref<HTMLTextAreaElement | null>(null)
const invalidText = ref('')
const workspaceHeading = ref<HTMLHeadingElement | null>(null)
let generation = 0, actionKey = '', actionSnapshot = ''
watch(() => route.query.reportId, value => {
  selectedId.value = typeof value === 'string' ? value : ''
}, { immediate: true })
watch(selectedId, () => { clearEvidence(); handlerId.value = ''; error.value = ''; notice.value = '' })
watch(() => `${session.profile?.userId}:${session.profile?.permissions?.join(',')}`, () => { clearEvidence(); if (!canAssign.value) handlerId.value = '' })
function clearEvidence() { generation++; reading.value = false; detail.value = null; internalNote.value = ''; publicResult.value = ''; invalidText.value = '' }
function visibility() { if (document.hidden) clearEvidence() }
onMounted(() => document.addEventListener('visibilitychange', visibility))
onScopeDispose(() => { clearEvidence(); document.removeEventListener('visibilitychange', visibility) })
async function refreshPermissions() {
  try { await session.refresh(); permissionError.value = '' }
  catch (failure) { clearEvidence(); permissionError.value = apiError(failure); throw failure }
}
async function refresh() {
  clearEvidence(); error.value = ''
  try { await refreshPermissions(); await Promise.all([queue.load(), handlers.load()]) }
  catch { /* The permission error is displayed separately. */ }
}
function filterQueue() {
  const params = new URLSearchParams()
  if (statusFilter.value) params.set('status', statusFilter.value)
  if (assignmentFilter.value === 'person') {
    if (!/^[1-9][0-9]*$/.test(assigneeFilter.value)) { error.value = '请填写有效的处理人编号。'; return }
    params.set('assigneeId', assigneeFilter.value)
  } else if (assignmentFilter.value) params.set('unassigned', assignmentFilter.value)
  error.value = ''; filters.value = params.toString()
}
async function choose(id: string) {
  clearEvidence()
  await router.replace({ path: '/admin/reports', query: { reportId: id } })
  await nextTick()
  workspaceHeading.value?.focus()
  workspaceHeading.value?.scrollIntoView({ block: 'start' })
}
function validId() {
  if (!/^[1-9][0-9]*$/.test(selectedId.value)) { error.value = '请先选择案件或填写有效的案件编号。'; return false }
  return true
}
async function readEvidence() {
  if (busy.value || !validId()) return
  clearEvidence(); error.value = ''; notice.value = ''
  const id = selectedId.value
  try { await refreshPermissions() } catch { return }
  if (!canHandle.value) return
  const current = ++generation
  reading.value = true
  try {
    const response = await apiClient.get<Detail>(`/admin/reports/${id}`)
    if (current === generation && selectedId.value === id && !document.hidden) detail.value = response.data
  } catch (failure) { if (current === generation) { detail.value = null; error.value = apiError(failure) } }
  finally { if (current === generation) reading.value = false }
}
async function assign() {
  if (busy.value || !validId() || !handlerId.value) return
  const id = selectedId.value, handler = handlerId.value
  busy.value = true; error.value = ''; notice.value = ''; clearEvidence()
  try {
    await apiClient.put(`/admin/reports/${id}/assignee`, { adminId: handler })
    notice.value = `案件 #${id} 已分派给 #${handler}。`
    await queue.load()
  } catch (failure) { error.value = apiError(failure); await refreshPermissions().catch(() => {}) }
  finally { busy.value = false }
}
async function act(action: 'START' | 'CLOSE') {
  if (busy.value || !detail.value) return
  const note = internalNote.value.trim(), result = publicResult.value.trim()
  if (Array.from(note).length > 1000 || action === 'CLOSE' && (Array.from(result).length < 1 || Array.from(result).length > 1000)) {
    error.value = '内部备注最多 1000 字，结案公开结果须为 1–1000 字。'
    invalidText.value = Array.from(note).length > 1000 ? 'note' : 'result'
    ;(invalidText.value === 'note' ? noteInput.value : resultInput.value)?.focus()
    return
  }
  const id = detail.value.reportId
  const payload = { action, ...(note ? { internalNote: note } : {}), ...(action === 'CLOSE' ? { publicResult: result } : {}) }
  const snapshot = JSON.stringify({ id, ...payload })
  if (snapshot !== actionSnapshot || !actionKey) { actionSnapshot = snapshot; actionKey = crypto.randomUUID() }
  busy.value = true; error.value = ''; notice.value = ''
  try {
    await apiClient.post(`/admin/reports/${id}/actions`, payload, { headers: { 'Idempotency-Key': actionKey } })
    actionKey = ''; clearEvidence(); notice.value = `案件 #${id} ${action === 'START' ? '已开始处理' : '已结案'}，举报人将收到状态通知。`
    await queue.load()
  } catch (failure) {
    error.value = apiError(failure)
    const status = (failure as { response?: { status?: number } }).response?.status
    if (status && [401, 403, 404, 409].includes(status)) clearEvidence()
    await refreshPermissions().catch(() => {})
  } finally { busy.value = false }
}
</script>

<template>
  <section class="page admin-reports">
    <header class="content-head">
      <h1>举报案件管理</h1><button
        class="button outline"
        :disabled="busy || reading"
        @click="refresh"
      >
        刷新权限与案件
      </button>
    </header>
    <p
      v-if="permissionError || error"
      id="admin-case-error"
      class="form-error"
      role="alert"
    >
      {{ permissionError || error }}
    </p>
    <p
      v-if="notice"
      class="success"
      role="status"
    >
      {{ notice }}
    </p>
    <FeedbackState
      v-if="!allowed"
      title="没有案件管理权限"
      description="请联系部署管理员确认当前账号的授权。"
    />
    <template v-else>
      <form
        v-if="canQueue"
        class="surface fields"
        aria-label="队列筛选"
        @submit.prevent="filterQueue"
      >
        <label for="case-status">案件状态<select
          id="case-status"
          v-model="statusFilter"
        ><option value="">全部状态</option><option
          v-for="(label, code) in states"
          :key="code"
          :value="code"
        >{{ label }}</option></select></label>
        <label for="case-assignment">分派范围<select
          id="case-assignment"
          v-model="assignmentFilter"
        ><option value="">全部案件</option><option value="true">未分派</option><option value="false">已分派</option><option value="person">指定处理人</option></select></label>
        <label
          v-if="assignmentFilter === 'person'"
          for="case-assignee"
        >处理人编号<input
          id="case-assignee"
          v-model="assigneeFilter"
          required
          inputmode="numeric"
          pattern="[1-9][0-9]*"
        ></label>
        <button
          class="button outline"
          type="submit"
        >
          筛选案件
        </button>
      </form>
      <div class="admin-case-grid">
        <section
          v-if="canQueue"
          class="surface"
        >
          <h2>案件队列</h2>
          <p
            v-if="queue.loading.value && queue.items.value.length"
            class="muted"
          >
            正在更新队列…
          </p>
          <p
            v-if="queue.error.value && queue.items.value.length"
            class="form-error"
            role="alert"
          >
            {{ queue.error.value }}
          </p>
          <FeedbackState
            v-if="!queue.items.value.length"
            :loading="queue.loading.value"
            :error="queue.error.value"
            title="没有符合条件的案件"
            @retry="queue.load()"
          />
          <button
            v-for="item in queue.items.value"
            :key="item.reportId"
            class="report-item"
            :aria-pressed="selectedId === item.reportId"
            :disabled="busy"
            @click="choose(item.reportId)"
          >
            <span><b>#{{ item.reportId }} · {{ kinds[item.targetKind] }}</b><span class="badge">{{ states[item.status] }}</span></span>
            <small>{{ item.assigneeId ? `处理人 #${item.assigneeId}` : '未分派' }} · {{ dateLabel(item.createdAt) }}</small>
          </button>
          <button
            v-if="queue.nextCursor.value"
            class="text-button"
            :disabled="queue.loading.value"
            @click="queue.load(true)"
          >
            加载更多案件
          </button>
        </section>
        <section class="surface case-workspace">
          <h2
            ref="workspaceHeading"
            tabindex="-1"
          >
            {{ selectedId ? `案件 #${selectedId}` : '选择案件' }}
          </h2>
          <label for="case-id">案件编号<input
            id="case-id"
            v-model="selectedId"
            inputmode="numeric"
            :disabled="busy"
            placeholder="选择队列案件或输入编号"
          ></label>
          <form
            v-if="canAssign"
            class="form-stack"
            aria-label="分派案件"
            @submit.prevent="assign"
          >
            <label for="case-handler">分派给<select
              id="case-handler"
              v-model="handlerId"
              required
              :disabled="busy || handlers.loading.value"
            ><option
              value=""
              disabled
            >选择处理人</option><option
              v-for="handler in handlers.items.value"
              :key="handler.userId"
              :value="handler.userId"
            >{{ handler.nickname || '处理人' }} #{{ handler.userId }}</option></select></label>
            <p
              v-if="handlers.error.value"
              class="form-error"
              role="alert"
            >
              {{ handlers.error.value }}
            </p>
            <button
              v-if="handlers.nextCursor.value"
              class="text-button"
              type="button"
              :disabled="handlers.loading.value"
              @click="handlers.load(true)"
            >
              加载更多处理人
            </button>
            <button
              class="button outline"
              :disabled="busy || !selectedId"
            >
              分派 / 改派
            </button>
          </form>
          <button
            v-if="canHandle"
            class="button outline"
            :disabled="busy || reading || !selectedId"
            @click="readEvidence"
          >
            {{ reading ? '正在读取…' : '查看证据（记录审计）' }}
          </button>
          <p
            v-else
            class="privacy-note"
          >
            队列和分派权限不包含证据访问权。
          </p>
          <template v-if="detail">
            <div class="notice">
              {{ kinds[detail.targetKind] }} · {{ states[detail.status] }} · {{ dateLabel(detail.createdAt) }}
            </div>
            <h3>举报原因</h3><p class="case-text">
              {{ detail.reason }}
            </p>
            <h3>必要证据</h3>
            <p
              v-if="!detail.evidence.length"
              class="muted"
            >
              一般反馈无目标证据。
            </p>
            <article
              v-for="(evidence, index) in detail.evidence"
              :key="index"
              class="case-evidence"
            >
              <small>{{ evidence.position === 0 ? '目标快照' : `上下文 ${evidence.position}` }}</small>
              <p v-if="evidence.messageId">
                消息 #{{ evidence.messageId }} · 会话 #{{ evidence.conversationId }} · 发送人 #{{ evidence.senderId }} · {{ dateLabel(evidence.createdAt || '') }}
              </p>
              <p
                v-if="evidence.text"
                class="case-text"
              >
                {{ evidence.text }}
              </p>
              <p v-if="evidence.userId">
                账号 #{{ evidence.userId }} · {{ evidence.nickname || '未填写昵称' }}
              </p>
              <template v-if="evidence.tripId">
                <p>行程 #{{ evidence.tripId }} · {{ evidence.origin }} → {{ evidence.destination }}</p><p>{{ dateLabel(evidence.departureStart || '') }} — {{ dateLabel(evidence.departureEnd || '') }} · {{ evidence.status }}</p>
              </template>
            </article>
            <h3>操作记录</h3>
            <ol class="case-history">
              <li
                v-for="(item, index) in detail.actions"
                :key="index"
              >
                <b>{{ actions[item.action] || item.action }}</b> · #{{ item.actorId }} · {{ dateLabel(item.createdAt) }}<span v-if="item.assigneeId"> → #{{ item.assigneeId }}</span><p
                  v-if="item.internalNote"
                  class="case-text"
                >
                  内部备注：{{ item.internalNote }}
                </p><p
                  v-if="item.publicResult"
                  class="case-text"
                >
                  公开结果：{{ item.publicResult }}
                </p>
              </li>
            </ol>
            <p
              v-if="detail.publicResult"
              class="notice case-text"
            >
              公开结果：{{ detail.publicResult }}
            </p>
            <form
              v-if="detail.status !== 'CLOSED'"
              class="form-stack"
              aria-label="处理案件"
              @submit.prevent="act(detail?.status === 'PENDING' ? 'START' : 'CLOSE')"
            >
              <label for="case-note">内部备注<textarea
                id="case-note"
                ref="noteInput"
                v-model="internalNote"
                rows="3"
                :disabled="busy"
                :aria-describedby="invalidText === 'note' ? 'case-note-help admin-case-error' : 'case-note-help'"
                :aria-invalid="invalidText === 'note' || undefined"
                @input="invalidText = ''; error = ''"
              /></label><small id="case-note-help">仅当前获授权处理人可见，最多 1000 字。</small>
              <label
                v-if="detail.status === 'PROCESSING'"
                for="case-result"
              >公开处理结果<textarea
                id="case-result"
                ref="resultInput"
                v-model="publicResult"
                rows="3"
                :disabled="busy"
                required
                :aria-describedby="invalidText === 'result' ? 'case-result-help admin-case-error' : 'case-result-help'"
                :aria-invalid="invalidText === 'result' || undefined"
                @input="invalidText = ''; error = ''"
              /></label><small
                v-if="detail.status === 'PROCESSING'"
                id="case-result-help"
              >向举报人展示，1–1000 字，不填写内部备注或他人敏感信息。</small>
              <button
                class="button primary"
                :disabled="busy"
              >
                {{ busy ? '正在保存…' : detail.status === 'PENDING' ? '开始处理' : '确认结案' }}
              </button>
            </form>
          </template>
        </section>
      </div>
    </template>
  </section>
</template>

<style scoped>
.admin-case-grid { display: grid; grid-template-columns: minmax(0, .8fr) minmax(0, 1.2fr); gap: 20px; margin-top: 20px; align-items: start; }
.case-workspace { display: grid; gap: 16px; min-width: 0; }
.case-text { white-space: pre-wrap; overflow-wrap: anywhere; margin: 0; }
.case-workspace h2 { overflow-wrap: anywhere; scroll-margin-top: 88px; }
.case-evidence { border-inline-start: 3px solid var(--waygo-outline); padding-inline-start: 12px; overflow-wrap: anywhere; }
.case-evidence p { margin-block: 8px; }
.case-history { padding-inline-start: 24px; overflow-wrap: anywhere; }
.case-history li + li { margin-top: 12px; }
.admin-reports .report-item { overflow-wrap: anywhere; }
@media (max-width: 767px) { .admin-case-grid { grid-template-columns: minmax(0, 1fr); } }
</style>
