<script setup lang="ts">
import { useLoadingAnnouncement } from '../composables/useLoadingAnnouncement'
import { computed, onBeforeUnmount, ref } from 'vue'
import { useRouter } from 'vue-router'
import { apiClient } from '../api/client'
import { apiError, useCollection } from '../composables/useCollection'
import { invalidateCollection, markCachedNoticesRead, restoreCachedNotice } from '../composables/collectionCache'
import { useToast } from '../composables/useToast'
import { useSessionStore } from '../stores/session'
import { dateLabel, timeLabel } from '../api/types'
import FeedbackState from '../components/FeedbackState.vue'
import CollectionLoading from '../components/CollectionLoading.vue'
import { useNotificationStore } from '../stores/notifications'
interface Notice { notificationId: string; kind: string; tripId?: string | null; applicationId?: string | null; reportId?: string | null; createdAt: string; readAt: string | null }
const unreadOnly = ref(false)
const { items, loading, refreshing, initialized, error, nextCursor, load, replaceItems } = useCollection<Notice>(() => `/notifications?unreadOnly=${unreadOnly.value}`)
const loadingAnnouncement = useLoadingAnnouncement(() => loading.value && !initialized.value ? '正在加载通知' : refreshing.value ? '正在更新通知' : '')
const notifications = useNotificationStore(), session = useSessionStore(), router = useRouter(), toast = useToast()
const busy = ref(false), actionError = ref('')
const pending = new Set<string>()
const labels: Record<string, string> = { APPLICATION_NEW: '收到新的同行申请', APPLICATION_ACCEPTED: '你的同行申请已被接受', APPLICATION_REJECTED: '你的同行申请未被接受', APPLICATION_WITHDRAWN: '一条同行申请已撤回', MEMBER_JOINED: '有新成员加入行程', MEMBER_LEFT: '有成员退出行程', TRIP_UPDATED: '行程安排已更新', TRIP_CANCELLED: '行程已取消', TRIP_EXPIRED: '行程已过期', REPORT_UPDATED: '举报处理进度已更新' }
function appearance(kind: string) {
  if (kind === 'REPORT_UPDATED') return { icon: 'shield-o', tone: 'report', label: '举报进展' }
  if (kind === 'APPLICATION_ACCEPTED') return { icon: 'passed', tone: 'positive', label: '申请通过' }
  if (['APPLICATION_REJECTED', 'TRIP_CANCELLED'].includes(kind)) return { icon: 'warning-o', tone: 'negative', label: '状态提醒' }
  if (['TRIP_EXPIRED', 'APPLICATION_WITHDRAWN', 'MEMBER_LEFT'].includes(kind)) return { icon: 'clock-o', tone: 'neutral', label: '状态更新' }
  if (['APPLICATION_NEW', 'MEMBER_JOINED'].includes(kind)) return { icon: 'friends-o', tone: 'info', label: '同行动态' }
  return { icon: 'calendar-o', tone: 'info', label: '行程更新' }
}
function dayKey(value: string) {
  return new Intl.DateTimeFormat('en-CA', { timeZone: 'Asia/Shanghai', year: 'numeric', month: '2-digit', day: '2-digit' }).format(new Date(value))
}
const clock = ref(Date.now())
const dateTimer = setInterval(() => { clock.value = Date.now() }, 60000)
onBeforeUnmount(() => clearInterval(dateTimer))
const groups = computed(() => {
  const today = dayKey(new Date(clock.value).toISOString()), yesterday = dayKey(new Date(clock.value - 86400000).toISOString())
  const result: { title: string; notices: Notice[] }[] = []
  for (const title of ['今天', '昨天', '更早']) {
    const notices = items.value.filter(item => { const day = dayKey(item.createdAt); return (day === today ? '今天' : day === yesterday ? '昨天' : '更早') === title })
    if (notices.length) result.push({ title, notices })
  }
  return result
})
function destination(item: Notice) {
  if (item.reportId) return { path: '/my-reports', query: { reportId: item.reportId } }
  if (item.applicationId) return { path: '/my-applications' }
  if (item.tripId) return { path: `/trips/${encodeURIComponent(item.tripId)}` }
}
function applyRead(ids: Set<string>, throughId?: string) {
  const readAt = new Date().toISOString()
  markCachedNoticesRead(ids, readAt, throughId)
  replaceItems(items.value.map(item => ids.has(item.notificationId) ? { ...item, readAt } : item).filter(item => !unreadOnly.value || !item.readAt))
}
function open(item: Notice) {
  const target = destination(item)
  if (!item.readAt && !pending.has(item.notificationId)) {
    const owner = session.account?.userId
    const wasUnreadOnly = unreadOnly.value, originalIndex = items.value.findIndex(value => value.notificationId === item.notificationId)
    pending.add(item.notificationId)
    applyRead(new Set([item.notificationId])); notifications.optimisticRead(1)
    void apiClient.put(`/notifications/${encodeURIComponent(item.notificationId)}/read`).catch(reason => {
      if (owner !== session.account?.userId) return
      restoreCachedNotice(item)
      if (wasUnreadOnly === unreadOnly.value) {
        const remaining = items.value.filter(value => value.notificationId !== item.notificationId)
        remaining.splice(Math.min(originalIndex, remaining.length), 0, item)
        replaceItems(remaining)
      }
      invalidateCollection('/notifications')
      toast.error(`标记已读失败：${apiError(reason, true)}`)
    }).finally(() => { pending.delete(item.notificationId); if (owner === session.account?.userId) void notifications.refresh(true) })
  }
  if (target) void router.push(target)
}
async function readAll() {
  if (busy.value || !notifications.unreadCount) return
  const owner = session.account?.userId
  busy.value = true; actionError.value = ''
  try {
    // The boundary includes only notifications already visible to this operation.
    let throughId = items.value[0]?.notificationId
    if (!throughId) throughId = (await apiClient.get<{ items: Notice[] }>('/notifications', { params: { unreadOnly: false, limit: 1 } })).data.items[0]?.notificationId
    if (!throughId || owner !== session.account?.userId) return
    await apiClient.put('/notifications/read', { throughId })
    if (owner !== session.account?.userId) return
    applyRead(new Set(items.value.filter(item => BigInt(item.notificationId) <= BigInt(throughId!)).map(item => item.notificationId)), throughId)
    invalidateCollection('/notifications', false)
    await notifications.refresh(true)
  } catch (reason) { if (owner === session.account?.userId) actionError.value = apiError(reason, true) }
  finally { busy.value = false }
}
</script>

<template>
  <section class="page">
    <header class="content-head">
      <div>
        <p class="eyebrow">
          UPDATES
        </p><h1>通知</h1><p class="muted">
          及时了解行程与申请的最新变化
        </p>
      </div>
      <button
        class="button outline"
        :disabled="busy || !notifications.unreadCount"
        @click="readAll"
      >
        全部标为已读
      </button>
    </header>
    <p
      class="muted notification-count"
      aria-live="polite"
    >
      未读 {{ notifications.unreadCount ?? '—' }} 条
    </p>
    <div
      class="tabs"
      aria-label="通知筛选"
    >
      <button
        :class="{ active: !unreadOnly }"
        :aria-pressed="!unreadOnly"
        @click="unreadOnly = false"
      >
        全部通知
      </button>
      <button
        :class="{ active: unreadOnly }"
        :aria-pressed="unreadOnly"
        @click="unreadOnly = true"
      >
        仅看未读
      </button>
    </div>
    <p
      class="loading-status"
      role="status"
    >
      {{ loadingAnnouncement }}
    </p>
    <p
      v-if="actionError"
      class="form-error"
      role="alert"
    >
      {{ actionError }}
    </p>
    <CollectionLoading
      v-if="loading && !initialized"
      notification
    />
    <FeedbackState
      v-else-if="!items.length"
      :error="error"
      title="暂时没有通知"
      description="行程和申请发生变化后，会在这里提醒你。"
      @retry="load()"
    />
    <template v-else>
      <p
        v-if="error"
        class="form-error"
        role="alert"
      >
        {{ error }} <button
          class="text-button"
          @click="load()"
        >
          重试
        </button>
      </p>
      <section
        v-for="group in groups"
        :key="group.title"
        class="notification-group"
      >
        <h2>{{ group.title }}</h2>
        <div class="surface">
          <button
            v-for="item in group.notices"
            :key="item.notificationId"
            class="notification"
            :class="{ 'unread-row': !item.readAt }"
            @click="open(item)"
          >
            <span
              class="symbol"
              :class="`notice-${appearance(item.kind).tone}`"
              aria-hidden="true"
            ><van-icon :name="appearance(item.kind).icon" /></span>
            <span class="notice-content"><span class="notice-heading"><b>{{ labels[item.kind] || '你有一条新的业务通知' }}</b><time :datetime="item.createdAt">{{ dateLabel(item.createdAt) }} {{ timeLabel(item.createdAt) }}</time></span><small>{{ appearance(item.kind).label }}{{ destination(item) ? ' · 查看详情 →' : '' }}</small></span>
            <span
              v-if="!item.readAt"
              class="unread"
              aria-label="未读"
            />
          </button>
        </div>
      </section>
    </template>
    <button
      v-if="nextCursor"
      class="text-button"
      :disabled="loading"
      @click="load(true)"
    >
      加载更多通知
    </button>
  </section>
</template>
