<script setup lang="ts">
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { apiClient } from '../api/client'
import { apiError, useCollection } from '../composables/useCollection'
import { dateLabel, timeLabel } from '../api/types'
import FeedbackState from '../components/FeedbackState.vue'
interface Notice { notificationId: string; kind: string; tripId?: string; applicationId?: string; reportId?: string; createdAt: string; readAt: string | null }
const unreadOnly = ref(false)
const router = useRouter()
const { items, loading, error, nextCursor, load } = useCollection<Notice>(() => `/notifications?unreadOnly=${unreadOnly.value}`)
const busy = ref(false)
const actionError = ref('')
const labels: Record<string, string> = { APPLICATION_NEW: '收到新的同行申请', APPLICATION_ACCEPTED: '你的同行申请已被接受', APPLICATION_REJECTED: '你的同行申请未被接受', APPLICATION_WITHDRAWN: '一条同行申请已撤回', MEMBER_JOINED: '有新成员加入行程', MEMBER_LEFT: '有成员退出行程', TRIP_UPDATED: '行程安排已更新', TRIP_CANCELLED: '行程已取消', REPORT_UPDATED: '举报处理进度已更新' }
async function open(item: Notice) {
  if (busy.value) return
  busy.value = true; actionError.value = ''
  try {
    if (!item.readAt) await apiClient.put(`/notifications/${encodeURIComponent(item.notificationId)}/read`)
    const path = item.reportId ? { path: '/my-reports', query: { reportId: item.reportId } } : item.kind === 'APPLICATION_NEW' ? { path: '/my-trips', query: { review: item.tripId } } : item.tripId ? { path: `/trips/${item.tripId}` } : { path: '/my-applications' }
    await router.push(path)
  } catch (reason) { actionError.value = apiError(reason, true) }
  finally { busy.value = false }
}
async function readAll() {
  if (!items.value[0] || busy.value) return
  busy.value = true; actionError.value = ''
  try { await apiClient.put('/notifications/read', { throughId: items.value[0].notificationId }); await load() }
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
      <button
        v-for="item in items"
        :key="item.notificationId"
        class="notification"
        :class="{ 'unread-row': !item.readAt }"
        :disabled="busy"
        @click="open(item)"
      >
        <span
          class="symbol"
          aria-hidden="true"
        >↗</span><div><p><b>{{ labels[item.kind] || '你有一条新的业务通知' }}</b><time>{{ dateLabel(item.createdAt) }} {{ timeLabel(item.createdAt) }}</time></p><small>{{ item.reportId ? '查看公开处理进度' : '查看相关行程和申请状态' }} →</small></div><span
          v-if="!item.readAt"
          class="unread"
          aria-label="未读"
        />
      </button>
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
