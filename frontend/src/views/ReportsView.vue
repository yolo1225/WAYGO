<script setup lang="ts">
import { useToast } from '../composables/useToast'
import { computed, nextTick, onScopeDispose, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { apiClient } from '../api/client'
import { apiError, useCollection } from '../composables/useCollection'
import { dateLabel } from '../api/types'
import FeedbackState from '../components/FeedbackState.vue'
interface Report { reportId: string; targetKind: string; status: string; createdAt: string; publicResult: string | null }
const route = useRoute(), router = useRouter()
const filter = ref('')
const { items, loading, error, load, nextCursor } = useCollection<Report>(() => `/me/reports?status=${filter.value}`)
const selectedId = ref('')
const selected = ref<Report | null>(null)
const detailLoading = ref(false), detailError = ref('')
let detailGeneration = 0
const creating = ref(false)
const targetKind = ref('FEEDBACK')
const targetId = ref('')
const reason = ref('')
const busy = ref(false)
const actionError = ref('')
const status = ref('')
const reasonInput = ref<HTMLTextAreaElement | null>(null)
const invalidReason = ref(false)
const reasonLength = computed(() => Array.from(reason.value.trim()).length)
let key = '', payloadSnapshot = ''
const states: Record<string, string> = { PENDING: '待受理', PROCESSING: '处理中', CLOSED: '已结案' }
const kinds: Record<string, string> = { USER: '用户', TRIP: '行程', MESSAGE: '消息', FEEDBACK: '产品反馈' }
watch(() => route.query, query => {
  if (typeof query.reportId === 'string') { selectedId.value = query.reportId; creating.value = false }
  if (typeof query.targetKind === 'string' && kinds[query.targetKind]) {
    const nextTarget = String(query.targetId || '')
    if (targetKind.value !== query.targetKind || targetId.value !== nextTarget) {
      reason.value = ''; actionError.value = ''; invalidReason.value = false
    }
    creating.value = true; targetKind.value = query.targetKind; targetId.value = nextTarget
  }
}, { immediate: true })
watch(items, value => { if (!selectedId.value && value[0]) selectedId.value = value[0].reportId })
watch(selectedId, () => { selected.value = null; void loadDetail() }, { immediate: true })
onScopeDispose(() => { detailGeneration++ })
async function loadDetail() {
  const current = ++detailGeneration
  const id = selectedId.value
  detailError.value = ''; detailLoading.value = false
  if (!id) return
  detailLoading.value = true
  try {
    const response = await apiClient.get<Report>(`/me/reports/${encodeURIComponent(id)}`)
    if (current === detailGeneration) selected.value = response.data
  } catch (failure) {
    if (current === detailGeneration) { selected.value = null; detailError.value = apiError(failure) }
  } finally { if (current === detailGeneration) detailLoading.value = false }
}
async function chooseReport(id: string) {
  await router.replace({ path: '/my-reports', query: { reportId: id } })
}
async function refresh() { await Promise.all([load(), loadDetail()]) }
async function submit() {
  if (busy.value) return
  invalidReason.value = reasonLength.value < 1 || reasonLength.value > 1000
  if (invalidReason.value) {
    actionError.value = '请填写 1–1000 字的具体说明。'
    await nextTick(); reasonInput.value?.focus(); return
  }
  if (targetKind.value !== 'FEEDBACK' && !/^[1-9][0-9]*$/.test(targetId.value)) { actionError.value = '请填写有效的举报对象编号，或从相关页面打开举报。'; return }
  const payload = { targetKind: targetKind.value, ...(targetKind.value === 'FEEDBACK' ? {} : { targetId: targetId.value.trim() }), reason: reason.value.trim() }
  const snapshot = JSON.stringify(payload)
  if (snapshot !== payloadSnapshot || !key) { key = crypto.randomUUID(); payloadSnapshot = snapshot }
  busy.value = true; actionError.value = ''; status.value = ''
  try {
    const response = await apiClient.post<Report>('/reports', payload, { headers: { 'Idempotency-Key': key } })
    creating.value = false; reason.value = ''; key = ''; status.value = `已提交，案件 #${response.data.reportId}，当前待处理。`
    await chooseReport(response.data.reportId)
    await load()
  } catch (failure) { actionError.value = apiError(failure, true) }
  finally { busy.value = false }
}
const toast = useToast()
watch(status, value => { if (value) toast.success(value) })
</script>

<template>
  <section class="page">
    <header class="content-head">
      <div>
        <p class="eyebrow">
          SAFETY & FEEDBACK
        </p><h1>举报与反馈</h1><p class="muted">
          仅展示你本人提交的案件与公开进度
        </p>
      </div><button
        class="button primary"
        :disabled="busy"
        @click="creating = !creating"
      >
        {{ creating ? '查看案件' : '提交举报 / 反馈' }}
      </button>
    </header>
    <p
      v-if="actionError"
      id="report-action-error"
      class="form-error"
      role="alert"
    >
      {{ actionError }}
    </p>
    <form
      v-if="creating"
      class="surface form-stack"
      aria-labelledby="report-form-title"
      @submit.prevent="submit"
    >
      <h2 id="report-form-title">
        提交举报或产品反馈
      </h2><div class="fields">
        <label for="report-kind">对象类型<select
          id="report-kind"
          v-model="targetKind"
          :disabled="busy"
        ><option
          v-for="(label, kind) in kinds"
          :key="kind"
          :value="kind"
        >{{ label }}</option></select></label><label
          v-if="targetKind !== 'FEEDBACK'"
          for="report-target"
        >对象编号<input
          id="report-target"
          v-model="targetId"
          :disabled="busy"
          required
          maxlength="64"
          inputmode="numeric"
        ></label><label
          class="field-wide"
          for="report-reason"
        >具体说明<textarea
          id="report-reason"
          ref="reasonInput"
          v-model="reason"
          :disabled="busy"
          required
          rows="5"
          :aria-invalid="invalidReason || undefined"
          :aria-describedby="invalidReason ? 'report-reason-help report-action-error' : 'report-reason-help'"
          placeholder="请描述发生的问题，不要填写他人的联系方式或敏感信息。"
          @input="invalidReason = false; actionError = ''"
        /><small id="report-reason-help">{{ reasonLength }} / 1000 字（去除首尾空白）</small></label>
      </div><p class="privacy-note">
        仅收集处理问题所必需的内容。处理人员的内部备注不会公开。
      </p><button
        type="submit"
        class="button primary"
        :disabled="busy"
      >
        {{ busy ? '正在提交…' : '提交' }}
      </button>
    </form>
    <template v-else>
      <div
        class="tabs"
        aria-label="案件筛选"
      >
        <button
          v-for="(label, value) in { '': '全部案件', ...states }"
          :key="value"
          :class="{ active: filter === value }"
          :aria-pressed="filter === value"
          @click="filter = String(value)"
        >
          {{ label }}
        </button>
      </div>
      <button
        class="text-button"
        :disabled="loading || detailLoading"
        @click="refresh"
      >
        {{ loading || detailLoading ? '正在刷新…' : '刷新案件进度' }}
      </button>
      <div class="report-grid">
        <div class="surface">
          <h2>我的案件</h2>
          <p
            v-if="loading && items.length"
            class="muted"
          >
            正在更新案件列表…
          </p>
          <p
            v-if="error && items.length"
            class="form-error"
            role="alert"
          >
            {{ error }}，可刷新重试。
          </p>
          <FeedbackState
            v-if="!items.length"
            :loading="loading"
            :error="error"
            title="暂无举报或反馈"
            description="你提交的案件将在这里显示处理进度。"
            @retry="load()"
          />
          <button
            v-for="item in items"
            :key="item.reportId"
            class="report-item"
            :aria-pressed="selectedId === item.reportId"
            @click="chooseReport(item.reportId)"
          >
            <span><b>{{ kinds[item.targetKind] || '举报' }} · #{{ item.reportId }}</b><span class="badge">{{ states[item.status] || item.status }}</span></span><small>提交于 {{ dateLabel(item.createdAt) }} · 查看进度 →</small>
          </button><button
            v-if="nextCursor"
            class="text-button"
            :disabled="loading"
            @click="load(true)"
          >
            加载更多案件
          </button>
        </div><aside class="surface">
          <FeedbackState
            v-if="detailLoading && !selected || detailError"
            :loading="detailLoading"
            :error="detailError"
            @retry="loadDetail"
          />
          <template v-if="selected">
            <h2>案件 #{{ selected.reportId }}</h2><div class="case-step done">
              <i /><div><b>已提交</b><small>{{ dateLabel(selected.createdAt) }}</small></div>
            </div><div
              class="case-step"
              :class="{ done: selected.status !== 'PENDING' }"
            >
              <i /><div><b>受理与处理</b><small>{{ selected.status === 'PENDING' ? '等待工作人员受理' : '工作人员已受理此案件' }}</small></div>
            </div><div
              class="case-step"
              :class="{ done: selected.status === 'CLOSED' }"
            >
              <i /><div><b>公开处理结果</b><small>{{ selected.publicResult || (selected.status === 'CLOSED' ? '此案件已结案，暂未提供公开说明。' : '处理完成后将在这里更新。') }}</small></div>
            </div><p class="privacy-note">
              为保护隐私，仅展示此案件可公开的处理进度和结果。
            </p>
          </template><p
            v-else-if="!detailLoading && !detailError"
            class="muted"
          >
            选择一个案件查看公开进度。
          </p>
        </aside>
      </div>
    </template>
  </section>
</template>
