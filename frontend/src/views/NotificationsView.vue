<script setup lang="ts">
import { ref } from 'vue'
import { apiClient } from '../api/client'
import { apiError, useCollection } from '../composables/useCollection'
import { dateLabel, timeLabel } from '../api/types'
import FeedbackState from '../components/FeedbackState.vue'
import { useNotificationStore } from '../stores/notifications'
interface Notice { notificationId: string; kind: string; tripId?: string | null; applicationId?: string | null; reportId?: string | null; contactRequestId?: string | null; contactCardId?: string | null; createdAt: string; readAt: string | null }
const unreadOnly = ref(false)
const { items, loading, error, nextCursor, load } = useCollection<Notice>(() => `/notifications?unreadOnly=${unreadOnly.value}`)
const notifications = useNotificationStore()
const busy = ref(false)
const actionError = ref('')
const labels: Record<string, string> = { APPLICATION_NEW: '收到新的同行申请', APPLICATION_ACCEPTED: '你的同行申请已被接受', APPLICATION_REJECTED: '你的同行申请未被接受', APPLICATION_WITHDRAWN: '一条同行申请已撤回', MEMBER_JOINED: '有新成员加入行程', MEMBER_LEFT: '有成员退出行程', TRIP_UPDATED: '行程安排已更新', TRIP_CANCELLED: '行程已取消', TRIP_EXPIRED: '行程已过期', REPORT_UPDATED: '举报处理进度已更新' }
async function open(item: Notice) {
  if (busy.value) return
  busy.value = true; actionError.value = ''
  try {
    if (!item.readAt) {
      await apiClient.put(`/notifications/${encodeURIComponent(item.notificationId)}/read`)
      await Promise.all([load(), notifications.refresh()])
    }
  } catch (reason) { actionError.value = apiError(reason, true) }
  finally { busy.value = false }
}
async function readAll() {
  if (!items.value[0] || busy.value) return
  busy.value = true; actionError.value = ''
  try { await apiClient.put('/notifications/read', { throughId: items.value[0].notificationId }); await Promise.all([load(), notifications.refresh()]) }
  catch (reason) { actionError.value = apiError(reason, true) }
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
      </div><button
        class="button outline"
        :disabled="busy || !items.length"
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
      </button><button
        :class="{ active: unreadOnly }"
        :aria-pressed="unreadOnly"
        @click="unreadOnly = true"
      >
        仅看未读
      </button>
    </div>
    <p
      v-if="actionError"
      class="form-error"
      role="alert"
    >
      {{ actionError }}
    </p>
    <FeedbackState
      v-if="loading && !items.length || error || !items.length"
      :loading="loading"
      :error="error"
      title="暂时没有通知"
      description="行程和申请发生变化后，会在这里提醒你。"
      @retry="load()"
    />
    <div
      v-else
      class="surface"
    >
      <template
        v-for="item in items"
        :key="item.notificationId"
      >
        <button
          class="notification"
          :class="{ 'unread-row': !item.readAt }"
          :disabled="busy"
          @click="open(item)"
        >
          <span
            class="symbol"
            aria-hidden="true"
          >↗</span><div><p><b>{{ labels[item.kind] || '你有一条新的业务通知' }}</b><time>{{ dateLabel(item.createdAt) }} {{ timeLabel(item.createdAt) }}</time></p><small v-if="item.tripId || item.applicationId || item.reportId">{{ item.tripId ? `行程 ${item.tripId}` : '' }}{{ item.applicationId ? ` · 申请 ${item.applicationId}` : '' }}{{ item.reportId ? ` · 举报 ${item.reportId}` : '' }}</small><small v-else>查看通知详情</small></div><span
            v-if="!item.readAt"
            class="unread"
            aria-label="未读"
          />
        </button>
        <RouterLink
          v-if="item.reportId"
          class="text-button"
          :to="{ path: '/my-reports', query: { reportId: item.reportId } }"
        >
          查看案件 #{{ item.reportId }}
        </RouterLink>
      </template>
    </div>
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
