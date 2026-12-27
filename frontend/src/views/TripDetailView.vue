<script setup lang="ts">
import { useToast } from '../composables/useToast'
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { apiClient } from '../api/client'
import { dateLabel, timeLabel, travelModes, tripStatus } from '../api/types'
import type { Trip } from '../api/types'
import { useSessionStore } from '../stores/session'
import { apiError } from '../composables/useCollection'
import FeedbackState from '../components/FeedbackState.vue'
import ConfirmDialog from '../components/ConfirmDialog.vue'
import TripContacts from '../components/TripContacts.vue'
import SlidePanel from '../components/SlidePanel.vue'
import TripLoading from '../components/TripLoading.vue'
const route = useRoute()
const router = useRouter()
const backToTrips = (() => {
  try { return { path: '/trips', query: JSON.parse(localStorage.getItem('waygo.trips.query') || '{}') } } catch { return { path: '/trips' } }
})()
const session = useSessionStore()
const trip = ref<Trip | null>(null)
const loading = ref(true)
const error = ref('')
const unavailable = ref(false)
const actionError = ref('')
const status = ref('')
const busy = ref(false)
const action = ref('')
const moreOpen = ref(false)
const note = ref('')
let generation = 0
let operationKey = ''
const owner = computed(() => trip.value?.owner?.userId === session.account?.userId)
const active = computed(() => trip.value && (!trip.value.status || trip.value.status === 'ACTIVE'))
const applicationLabels: Record<string, string> = { PENDING: '待审核', ACCEPTED: '已加入', REJECTED: '已拒绝', TERMINATED: '已终止' }
const applicationLabel = computed(() => applicationLabels[trip.value?.viewerApplicationStatus || ''] || '申请加入')
const canApply = computed(() => {
  const current = trip.value
  return !!current && !!active.value && !current.paused && current.remainingSeats > 0 && (!current.viewerApplicationStatus || current.viewerApplicationStatus === 'WITHDRAWN')
})
const applyButtonLabel = computed(() => {
  const current = trip.value
  if (!current) return '申请加入'
  if (current.viewerApplicationStatus && current.viewerApplicationStatus !== 'WITHDRAWN') return applicationLabel.value
  if (status.value) return '申请已提交'
  if (!active.value) return tripStatus(current)
  if (current.paused) return '已暂停招募'
  if (current.remainingSeats < 1) return '当前已满员'
  return '申请加入'
})
const applyDisabledHint = computed(() => {
  const current = trip.value
  if (!current || canApply.value) return '待审核申请不占名额，最终结果以发布者确认为准。'
  if (current.viewerApplicationStatus === 'PENDING') return '你已提交申请，正在等待发布者审核，可在「我的申请」查看进展。'
  if (current.viewerApplicationStatus === 'ACCEPTED') return '你已加入本次同行。'
  if (current.viewerApplicationStatus === 'REJECTED') return '本次申请未被接受，暂不可重复申请。'
  if (current.viewerApplicationStatus === 'TERMINATED') return '你的申请或同行安排已终止，暂不可再次申请。'
  if (current.paused) return '发布者当前已暂停招募，暂不接收新申请。'
  if (current.remainingSeats < 1) return '当前同行名额已满。'
  return '当前行程已结束或已取消，暂不可申请。'
})
async function load() {
  const current = ++generation
  if (trip.value?.tripId !== String(route.params.id)) trip.value = null
  loading.value = true; error.value = ''; unavailable.value = false; status.value = ''; action.value = ''
  try { const response = await apiClient.get<Trip>(`/trips/${encodeURIComponent(String(route.params.id))}`); if (current === generation) trip.value = response.data }
  catch (reason) {
    if (current === generation) {
      const code = (reason as {response?: {status?: number}}).response?.status
      if (code && [401, 403, 404].includes(code)) trip.value = null
      if (code === 403 || code === 404) unavailable.value = true
      else error.value = apiError(reason)
    }
  }
  finally { if (current === generation) loading.value = false }
}
watch(() => route.params.id, () => {
  if (/^\/trips\/\d+$/.test(route.path)) void load()
  else generation++
}, { immediate: true })
onBeforeUnmount(() => { generation++ })
function confirm(kind: string) { actionError.value = ''; operationKey = globalThis.crypto.randomUUID(); action.value = kind }
async function execute() {
  if (!trip.value || busy.value) return
  status.value = ''; busy.value = true; actionError.value = ''
  try {
    const id = trip.value.tripId
    if (action.value === 'apply') {
      await apiClient.post(`/trips/${id}/applications`, { note: note.value }, { headers: { 'Idempotency-Key': operationKey } })
      trip.value.viewerApplicationStatus = 'PENDING'
      status.value = '申请已提交，可前往「我的申请」查看审核状态。'
    } else {
      await apiClient.post(`/trips/${id}/${action.value}`, action.value === 'cancel' ? { confirmed: true } : undefined, { headers: { 'Idempotency-Key': operationKey } })
      await load()
      status.value = '行程状态已更新。'
    }
    action.value = ''
  } catch (reason) { actionError.value = apiError(reason, true) }
  finally { busy.value = false }
}
async function consult() {
  if (!trip.value || busy.value) return
  status.value = ''; busy.value = true; actionError.value = ''
  try { const response = await apiClient.post(`/trips/${trip.value.tripId}/consultation`); await router.push(`/messages/${response.data.conversationId}`) }
  catch (reason) { actionError.value = apiError(reason, true) }
  finally { busy.value = false }
}
const toast = useToast()
watch(status, value => { if (value) toast.success(value) })
</script>

<template>
  <section class="page detail-page">
    <h1
      v-if="!trip"
      class="loading-status"
    >
      行程详情
    </h1>
    <RouterLink
      class="back"
      :to="backToTrips"
    >
      ← 返回行程大厅
    </RouterLink>
    <p
      class="loading-status"
      role="status"
    >
      {{ loading ? '正在载入行程详情…' : '' }}
    </p>
    <TripLoading
      v-if="!trip && loading"
      detail
    />
    <FeedbackState
      v-else-if="unavailable"
      title="这条行程当前不可见"
      description="行程可能已不存在，或你当前无权查看。已加入的同行安排可在“我的行程”中查看。"
    >
      <div class="action-row">
        <RouterLink
          class="button primary"
          :to="backToTrips"
        >
          返回行程大厅
        </RouterLink>
        <RouterLink
          class="text-button"
          to="/my-trips?tab=member"
        >
          查看同行安排
        </RouterLink>
      </div>
    </FeedbackState>
    <FeedbackState
      v-else-if="!trip"
      :loading="loading"
      :error="error"
      @retry="load"
    />
    <template v-else>
      <p
        v-if="error"
        class="form-error"
        role="alert"
      >
        {{ error }} <button
          class="text-button"
          @click="load"
        >
          重新尝试
        </button>
      </p>
      <div class="detail-title">
        <div>
          <p class="eyebrow">
            TRIP DETAIL
          </p><h1>去{{ trip.destination.text }}，刚好一起</h1>
        </div><span
          class="badge"
          :class="tripStatus(trip) === '招募中' ? 'open' : 'paused'"
        >{{ tripStatus(trip) }}</span>
      </div>

      <div class="detail-grid">
        <div class="detail-main">
          <article class="surface">
            <div class="date-line">
              <span class="date-tile">{{ new Date(trip.departureStart).toLocaleDateString('zh-CN', { timeZone: 'Asia/Shanghai', day: 'numeric' }).replace('日', '') }}</span><span><b>{{ dateLabel(trip.departureStart) }}</b><small>最晚 {{ timeLabel(trip.departureEnd) }} 出发</small></span><span class="mode">{{ travelModes[trip.travelMode] }}</span>
            </div><div class="large-route">
              <div
                class="route-dots"
                aria-hidden="true"
              >
                <i /><b />
              </div><div class="route-labels">
                <div><small>集合地点</small><b>{{ trip.origin.text }}</b></div><div><small>目的地</small><b>{{ trip.destination.text }}</b></div>
              </div>
            </div><div class="fact-grid">
              <div><small>出发安排</small><b>{{ timeLabel(trip.departureStart) }}–{{ timeLabel(trip.departureEnd) }}</b></div><div><small>费用说明</small><b>{{ trip.costNotes || '与发布者协商' }}</b></div><div><small>最晚到达</small><b>{{ trip.arrivalDeadline ? timeLabel(trip.arrivalDeadline) : '未指定' }}</b></div>
            </div>
          </article>
          <article
            v-if="trip.owner"
            class="surface"
          >
            <div class="surface-head">
              <h2>发布者</h2><RouterLink
                class="text-button"
                :to="{ path: `/users/${trip.owner.userId}/profile`, query: { returnTo: route.fullPath } }"
              >
                查看资料 →
              </RouterLink>
            </div><div class="host-row">
              <span class="avatar large">{{ trip.owner.nickname?.slice(0, 1) }}</span><div><b>{{ trip.owner.nickname }}</b><small>{{ trip.owner.school ? `${trip.owner.school} · 未核验` : '学校未填写' }}</small></div>
            </div>
          </article>
          <article class="surface">
            <h2>补充说明</h2><p>{{ trip.notes || '发布者暂未填写补充说明。' }}</p>
          </article>
        </div><aside class="detail-aside">
          <div class="surface join detail-action-panel">
            <span class="join-heading">同行名额</span><h2>还可加入 {{ trip.remainingSeats }} 人</h2><div
              class="seat-line"
              aria-hidden="true"
            >
              <i
                v-for="index in Math.min(trip.capacity || 1, 20)"
                :key="index"
                :class="{ empty: index > (trip.confirmedCount || 0) }"
              />
            </div><small>已确认 {{ trip.confirmedCount ?? 0 }} 人 · 发布者不计入名额</small>
            <template v-if="owner">
              <RouterLink
                class="button primary wide"
                :to="`/trips/${trip.tripId}/edit`"
              >
                编辑行程
              </RouterLink><RouterLink
                class="button outline wide"
                :to="{ path: '/my-trips', query: { review: trip.tripId } }"
              >
                审核申请
              </RouterLink><button
                v-if="active"
                class="button outline wide"
                :disabled="busy"
                @click="confirm(trip.paused ? 'resume' : 'pause')"
              >
                {{ trip.paused ? '恢复招募' : '暂停招募' }}
              </button><button
                v-if="active"
                class="button danger wide"
                :disabled="busy"
                @click="confirm('cancel')"
              >
                取消行程
              </button>
            </template>
            <template v-else>
              <button
                class="button primary wide"
                :disabled="busy || !canApply"
                @click="confirm('apply')"
              >
                {{ applyButtonLabel }}
              </button><button
                class="button outline wide"
                :disabled="busy || !active"
                @click="consult"
              >
                咨询行程
              </button><p>{{ applyDisabledHint }}</p>
            </template>
            <button
              class="button outline wide mobile-more-button"
              type="button"
              @click="moreOpen = true"
            >
              <van-icon
                name="ellipsis"
                aria-hidden="true"
              />更多行程操作
            </button>
            <RouterLink
              v-if="trip.groupConversationId"
              class="button outline wide"
              :to="`/messages/${trip.groupConversationId}`"
            >
              进入行程群聊
            </RouterLink>
          </div><div class="notice">
            邮箱已验证仅说明对方可使用该邮箱。请核实同行者及实际出行安排。
          </div><RouterLink
            v-if="!owner"
            class="back"
            :to="{ path: '/my-reports', query: { targetKind: 'TRIP', targetId: trip.tripId } }"
          >
            举报此行程
          </RouterLink>
          <p
            v-if="actionError && !action"
            class="form-error"
            role="alert"
          >
            {{ actionError }}
          </p>
        </aside>
      </div>
      <div
        v-if="!owner"
        class="task-actions"
      >
        <div class="task-actions-inner">
          <button
            class="button outline"
            :disabled="busy || !active"
            @click="consult"
          >
            咨询行程
          </button><button
            class="button primary"
            :disabled="busy || !canApply"
            @click="confirm('apply')"
          >
            {{ applyButtonLabel }}
          </button>
        </div>
      </div>
      <TripContacts
        v-if="trip.groupConversationId || owner"
        :trip-id="trip.tripId"
      />
    </template>
    <SlidePanel
      :open="moreOpen"
      title="行程操作"
      full-screen
      @close="moreOpen = false"
    >
      <div
        v-if="owner"
        class="mobile-actions-list"
      >
        <RouterLink
          class="button outline wide"
          :to="`/trips/${trip?.tripId}/edit`"
          @click="moreOpen = false"
        >
          编辑行程
        </RouterLink><RouterLink
          class="button outline wide"
          :to="{ path: '/my-trips', query: { review: trip?.tripId } }"
          @click="moreOpen = false"
        >
          审核申请
        </RouterLink><button
          v-if="active"
          class="button outline wide"
          @click="confirm(trip?.paused ? 'resume' : 'pause'); moreOpen = false"
        >
          {{ trip?.paused ? '恢复招募' : '暂停招募' }}
        </button><button
          v-if="active"
          class="button danger wide"
          @click="confirm('cancel'); moreOpen = false"
        >
          取消行程
        </button>
      </div><div
        v-else
        class="mobile-actions-list"
      >
        <button
          class="button outline wide"
          :disabled="busy || !active"
          @click="consult"
        >
          咨询行程
        </button><RouterLink
          v-if="trip?.groupConversationId"
          class="button outline wide"
          :to="`/messages/${trip.groupConversationId}`"
        >
          进入行程群聊
        </RouterLink><RouterLink
          v-if="!owner"
          class="button outline wide"
          :to="{ path: '/my-reports', query: { targetKind: 'TRIP', targetId: trip?.tripId } }"
        >
          举报此行程
        </RouterLink>
      </div>
    </SlidePanel>
    <ConfirmDialog
      :open="!!action"
      :title="action === 'apply' ? '申请加入这条行程' : action === 'cancel' ? '确认取消行程' : action === 'resume' ? '恢复招募' : '暂停招募'"
      :tone="action === 'cancel' ? 'danger' : 'primary'"
      :busy="busy"
      confirm-label="确认提交"
      @close="action = ''"
      @confirm="execute"
    >
      <label v-if="action === 'apply'">申请说明（选填，最多 300 字）<textarea
        v-model="note"
        rows="3"
        maxlength="300"
      /></label><p v-else>
        {{ action === 'cancel' ? '取消后将结束待审申请与同行安排，已授权的联系方式立即失效，相关用户会收到通知。' : action === 'pause' ? '暂停后不再接收新申请，已有待审申请仍可审核。' : '恢复后，符合条件的用户可以再次提交申请。' }}
      </p><p
        v-if="actionError"
        class="form-error"
        role="alert"
      >
        {{ actionError }}
      </p>
    </ConfirmDialog>
  </section>
</template>

