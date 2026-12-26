<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { apiClient } from '../api/client'
import { apiError, useCollection } from '../composables/useCollection'
import { useSessionStore } from '../stores/session'
import FeedbackState from '../components/FeedbackState.vue'

interface Item { userId?: string; nickname?: string; emailVerified?: boolean; tripId?: string; ownerId?: string; status: string; paused?: boolean; capacity?: number; confirmedCount?: number; remainingSeats?: number; originText?: string; destinationText?: string }
const route = useRoute(), session = useSessionStore()
const users = computed(() => route.path === '/admin/users')
const title = computed(() => users.value ? '用户管理' : '行程管理')
const allowed = computed(() => session.profile?.permissions?.includes(users.value ? 'USER_MANAGE' : 'TRIP_MANAGE') ?? false)
const numberFilter = ref(''), ownerFilter = ref(''), statusFilter = ref(''), filters = ref('')
const selected = ref<Item | null>(null), reason = ref(''), confirmed = ref(false)
const busy = ref(false), error = ref(''), notice = ref(''), reasonInvalid = ref(false)
const reasonInput = ref<HTMLTextAreaElement | null>(null), heading = ref<HTMLHeadingElement | null>(null)
const labels: Record<string, string> = { ACTIVE: '正常', DISABLED: '已停用', CANCELLED: '已取消', EXPIRED: '已过期' }
let actionKey = '', actionSnapshot = '', generation = 0
const list = useCollection<Item>(() => allowed.value ? `/admin/${users.value ? 'users' : 'trips'}?limit=20&${filters.value}` : '')
function clear() { generation++; selected.value = null; reason.value = ''; confirmed.value = false; reasonInvalid.value = false; error.value = ''; notice.value = '' }
watch(() => `${route.path}:${session.profile?.userId}:${allowed.value}`, () => { clear(); numberFilter.value = ''; ownerFilter.value = ''; statusFilter.value = ''; filters.value = '' })
async function refresh() {
  clear()
  try { await session.refresh(); await list.load() } catch (failure) { error.value = apiError(failure) }
}
function filter() {
  const params = new URLSearchParams()
  if (numberFilter.value) params.set(users.value ? 'userId' : 'tripId', numberFilter.value)
  if (!users.value && ownerFilter.value) params.set('ownerId', ownerFilter.value)
  if (statusFilter.value) params.set('status', statusFilter.value)
  clear(); filters.value = params.toString()
  void list.load()
}
async function choose(item: Item) {
  clear(); selected.value = item
  await nextTick(); heading.value?.focus(); heading.value?.scrollIntoView({ block: 'start' })
}
async function save() {
  if (busy.value || !selected.value) return
  const text = reason.value.trim()
  if (!text || Array.from(text).length > 1000) {
    error.value = '请填写 1–1000 字的操作理由。'; reasonInvalid.value = true; reasonInput.value?.focus(); return
  }
  if (!users.value && !confirmed.value) return
  const account = users.value, item = selected.value, current = generation
  const id = account ? item.userId : item.tripId
  const payload = account ? { status: item.status === 'ACTIVE' ? 'DISABLED' : 'ACTIVE', reason: text } : { confirmed: true, reason: text }
  const snapshot = JSON.stringify({ account, id, payload })
  if (snapshot !== actionSnapshot || !actionKey) { actionSnapshot = snapshot; actionKey = crypto.randomUUID() }
  busy.value = true; error.value = ''; notice.value = ''
  try {
    const config = { headers: { 'Idempotency-Key': actionKey } }
    if (account) await apiClient.put(`/admin/users/${id}/status`, payload, config)
    else await apiClient.post(`/admin/trips/${id}/cancel`, payload, config)
    actionKey = ''
    if (current === generation) { clear(); notice.value = `${account ? '用户' : '行程'} #${id} 已更新。`; await list.load() }
  } catch (failure) {
    if (current === generation) error.value = apiError(failure)
    await session.refresh().catch(() => {})
  } finally { busy.value = false }
}
</script>

<template>
  <section class="page moderation-page">
    <div class="content-head">
      <h1>{{ title }}</h1><button
        class="button outline"
        :disabled="busy"
        @click="refresh"
      >
        刷新权限与列表
      </button>
    </div>
    <p
      v-if="error"
      id="moderation-error"
      role="alert"
      class="form-error"
    >
      {{ error }}
    </p>
    <p
      v-if="notice"
      role="status"
    >
      {{ notice }}
    </p>
    <FeedbackState
      v-if="!allowed"
      title="没有管理权限"
      description="当前账号无法访问此管理页面。"
    />
    <template v-else>
      <search>
        <form
          class="moderation-filters surface"
          aria-label="管理列表筛选"
          @submit.prevent="filter"
        >
          <label for="moderation-id">{{ users ? '用户编号' : '行程编号' }}<input
            id="moderation-id"
            v-model="numberFilter"
            name="id"
            inputmode="numeric"
            pattern="[1-9][0-9]*"
            autocomplete="off"
          ></label>
          <label
            v-if="!users"
            for="moderation-owner"
          >发布者编号<input
            id="moderation-owner"
            v-model="ownerFilter"
            name="ownerId"
            inputmode="numeric"
            pattern="[1-9][0-9]*"
            autocomplete="off"
          ></label>
          <div class="select-field">
            <label for="moderation-status">状态</label><select
              id="moderation-status"
              v-model="statusFilter"
              name="status"
            >
              <option value="">
                全部状态
              </option><option value="ACTIVE">
                {{ users ? '正常' : '有效' }}
              </option><option
                v-if="users"
                value="DISABLED"
              >
                已停用
              </option><template v-else>
                <option value="CANCELLED">
                  已取消
                </option><option value="EXPIRED">
                  已过期
                </option>
              </template>
            </select>
          </div>
          <button
            class="button primary"
            type="submit"
            :disabled="busy"
          >
            筛选
          </button>
        </form>
      </search>
      <div
        class="moderation-grid"
        :class="{ 'has-selection': selected }"
      >
        <section
          aria-label="管理结果"
          :aria-busy="list.loading.value"
        >
          <p
            v-if="list.loading.value"
            role="status"
          >
            {{ list.items.value.length ? '正在更新列表…' : '正在读取列表…' }}
          </p>
          <p
            v-if="list.error.value"
            role="alert"
          >
            {{ list.error.value }} <button
              class="button outline"
              @click="list.load()"
            >
              重试读取
            </button>
          </p>
          <p v-if="list.initialized.value && !list.loading.value && !list.error.value && !list.items.value.length">
            没有符合条件的{{ users ? '用户' : '行程' }}。
          </p>
          <ul class="moderation-list">
            <li
              v-for="item in list.items.value"
              :key="item.userId || item.tripId"
              class="surface moderation-item"
              :class="{ selected: selected && (selected.userId || selected.tripId) === (item.userId || item.tripId) }"
            >
              <div><strong>{{ users ? item.nickname || '未设置昵称' : `${item.originText} → ${item.destinationText}` }}</strong><p>#{{ users ? item.userId : item.tripId }} · {{ !users && item.status === 'ACTIVE' ? '有效' : labels[item.status] }}{{ item.paused ? ' · 暂停招募' : '' }}</p><small v-if="users">邮箱{{ item.emailVerified ? '已验证' : '未验证' }}</small><small v-else>发布者 #{{ item.ownerId }} · 已确认 {{ item.confirmedCount }} / {{ item.capacity }} · 余位 {{ item.remainingSeats }}</small></div>
              <button
                v-if="users || item.status === 'ACTIVE'"
                class="button outline"
                :disabled="busy || users && item.userId === session.profile?.userId && item.status === 'ACTIVE'"
                @click="choose(item)"
              >
                {{ users ? item.status === 'ACTIVE' ? '停用用户' : '恢复用户' : '管理取消' }} #{{ users ? item.userId : item.tripId }}
              </button>
            </li>
          </ul>
          <button
            v-if="list.nextCursor.value"
            class="button outline"
            :disabled="list.loading.value || busy"
            @click="list.load(true)"
          >
            加载更多
          </button>
        </section>
        <section
          v-if="selected"
          class="surface moderation-workspace"
        >
          <h2
            ref="heading"
            tabindex="-1"
          >
            {{ users ? selected.status === 'ACTIVE' ? '停用用户' : '恢复用户' : '取消行程' }} #{{ users ? selected.userId : selected.tripId }}
          </h2>
          <p>{{ users ? selected.status === 'ACTIVE' ? '停用将使现有登录和联系方式授权失效，但保留已确认同行。' : '恢复后需要重新登录，原联系方式授权不会恢复。' : '取消将终止待审申请和同行资格，并通知相关用户。' }}</p>
          <form
            aria-label="确认管理操作"
            @submit.prevent="save"
          >
            <label for="moderation-reason">操作理由（必填）<textarea
              id="moderation-reason"
              ref="reasonInput"
              v-model="reason"
              name="reason"
              rows="4"
              required
              :disabled="busy"
              :aria-invalid="reasonInvalid || undefined"
              :aria-describedby="reasonInvalid ? 'moderation-help moderation-reason-error' : 'moderation-help'"
              @input="reasonInvalid = false; error = ''"
            /></label>
            <p
              v-if="reasonInvalid"
              id="moderation-reason-error"
              class="form-error"
            >
              请填写 1–1000 字的操作理由。
            </p>
            <small id="moderation-help">1–1000 字，仅用于内部审计。</small>
            <div
              v-if="!users"
              class="moderation-confirm"
            >
              <input
                id="moderation-confirm"
                v-model="confirmed"
                type="checkbox"
                name="confirmed"
                required
                :disabled="busy"
              ><label for="moderation-confirm">我确认取消此行程</label>
            </div>
            <div class="action-row">
              <button
                class="button primary"
                type="submit"
                :disabled="busy"
              >
                {{ busy ? '正在保存…' : users ? '确认更新用户状态' : '确认取消行程' }}
              </button><button
                class="button outline"
                type="button"
                :disabled="busy"
                @click="clear"
              >
                放弃操作
              </button>
            </div>
          </form>
        </section>
      </div>
    </template>
  </section>
</template>

<style scoped>
.select-field { display: grid; gap: 8px; flex: 1 1 140px; min-width: 0; }
.moderation-grid { display: grid; grid-template-columns: minmax(0, 1fr); gap: 20px; align-items: start; margin-block-start: 20px; }
.moderation-grid.has-selection { grid-template-columns: minmax(0, 1.15fr) minmax(0, 1fr); }
.moderation-item.selected { border-color: var(--waygo-primary); box-shadow: inset 3px 0 var(--waygo-primary); }
textarea[aria-invalid="true"] { border-color: var(--waygo-error); }
.moderation-filters { display: flex; flex-wrap: wrap; align-items: end; gap: 16px; }
.moderation-filters label { flex: 1 1 140px; }
.moderation-list { list-style: none; padding: 0; margin: 0; display: grid; gap: 12px; }
.moderation-item { display: flex; flex-wrap: wrap; gap: 16px; align-items: center; justify-content: space-between; overflow-wrap: anywhere; }
.moderation-item > div { min-width: 0; flex: 1 1 180px; }
.moderation-item p { margin-block: 8px; }
.moderation-workspace { min-width: 0; overflow-wrap: anywhere; }
.moderation-workspace h2 { scroll-margin-top: 88px; }
.moderation-workspace form { display: grid; gap: 16px; }
.moderation-confirm { display: flex; gap: 12px; align-items: center; }
.moderation-confirm input { width: 20px; min-height: 24px; flex: 0 0 20px; }
@media (max-width: 767px) { .moderation-grid.has-selection { grid-template-columns: minmax(0, 1fr); } }
@media(max-width: 599px) { .moderation-item { flex-direction: column; align-items: stretch; } .moderation-item > div { flex-basis: auto; } .moderation-item > .button { align-self: flex-start; } }
</style>
