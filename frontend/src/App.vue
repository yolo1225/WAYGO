<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { useSessionStore } from './stores/session'
import { useNotificationStore } from './stores/notifications'
import { useToast } from './composables/useToast'

const session = useSessionStore()
const notifications = useNotificationStore()
const toast = useToast()
const route = useRoute()
const keyboardOpen = ref(false)
const transitionName = ref<'route-tab' | 'route-forward' | 'route-back'>('route-tab')
const navigation = [
  { label: '发现', to: '/trips', icon: 'guide-o', section: 'discover' },
  { label: '行程', to: '/my-trips', icon: 'calendar-o', section: 'trips' },
  { label: '消息', to: '/messages', icon: 'chat-o', section: 'messages' },
  { label: '我的', to: '/profile', icon: 'contact', section: 'profile' },
]
const isGuest = computed(() => Boolean(route.meta.guest) || route.path === '/profile/setup')
const isConversation = computed(() => Boolean(route.params.conversationId))
const isTask = computed(() => !isGuest.value && (/^\/trips\/.+/.test(route.path) || isConversation.value || route.path === '/profile/edit' || route.path.startsWith('/users/') || route.path === '/my-reports' && Boolean(route.query.targetId || route.query.reportId)))
const section = computed(() => {
  if (route.path.startsWith('/messages') || route.path === '/notifications') return 'messages'
  if (['/my-trips', '/my-applications', '/trips/new'].includes(route.path) || route.path.endsWith('/edit') && route.path.startsWith('/trips/')) return 'trips'
  if (route.path.startsWith('/trips')) return 'discover'
  return 'profile'
})
const backTarget = computed(() => {
  if (isConversation.value) return '/messages'
  if (route.path === '/trips/new' || route.path.endsWith('/edit') && route.path.startsWith('/trips/')) return '/my-trips'
  if (route.path.startsWith('/trips/')) {
    try { return { path: '/trips', query: JSON.parse(sessionStorage.getItem('waygo.trips.query') || localStorage.getItem('waygo.trips.query') || '{}') } }
    catch { return '/trips' }
  }
  return '/profile'
})
function updateKeyboard() { keyboardOpen.value = Boolean(window.visualViewport && window.innerHeight - window.visualViewport.height > 150) }
watch(() => route.fullPath, (toPath, fromPath) => {
  if (session.profile?.profileComplete) void notifications.refresh()
  if (!fromPath) return
  const taskPattern = /^\/(trips\/.+|messages\/.+|profile\/edit|users\/)/
  const toTask = taskPattern.test(toPath)
  const fromTask = taskPattern.test(fromPath)
  if (toTask && !fromTask) transitionName.value = 'route-forward'
  else if (!toTask && fromTask) transitionName.value = 'route-back'
  else transitionName.value = 'route-tab'
})
watch(() => session.profile?.userId, userId => { notifications.clear(); if (userId) void notifications.refresh() }, { immediate: true })
onMounted(() => window.visualViewport?.addEventListener('resize', updateKeyboard))
onBeforeUnmount(() => window.visualViewport?.removeEventListener('resize', updateKeyboard))
</script>

<template>
  <div
    class="app-shell"
    :class="{ 'has-bottom-nav': !isGuest && !isTask, 'task-page': isTask, 'conversation-page': isConversation, 'keyboard-open': keyboardOpen }"
  >
    <a
      class="skip-link"
      href="#main-content"
    >跳到主要内容</a>
    <header class="waybar">
      <div class="waybar-inner">
        <RouterLink
          v-if="isTask"
          class="icon-button mobile-task-back"
          :to="backTarget"
          aria-label="返回上一页"
        >
          <van-icon
            name="arrow-left"
            aria-hidden="true"
          />
        </RouterLink>
        <RouterLink
          class="wordmark"
          :class="{ 'task-wordmark': isTask }"
          :to="session.profile ? '/trips' : '/login'"
          aria-label="WAYGO 首页"
        >
          <b aria-hidden="true"><van-icon name="arrow-up" /></b><span>WAYGO</span>
        </RouterLink>
        <span
          v-if="isTask"
          class="mobile-task-title"
        >{{ route.meta.title }}</span>
        <nav
          v-if="!isGuest"
          class="main-links"
          aria-label="主导航"
        >
          <RouterLink
            v-for="item in navigation"
            :key="item.to"
            :to="item.to"
            :class="{ selected: section === item.section }"
            :aria-current="section === item.section ? 'page' : undefined"
          >
            {{ item.label }}<span
              v-if="item.section === 'messages' && notifications.unreadCount"
              class="nav-dot"
              aria-label="有未读通知"
            />
          </RouterLink>
        </nav>
        <RouterLink
          v-if="!isGuest"
          class="icon-button notification-link"
          to="/notifications"
          aria-label="通知"
        >
          <van-icon
            name="bell"
            aria-hidden="true"
          /><span
            v-if="notifications.unreadCount"
            class="nav-count"
          >{{ notifications.unreadCount > 99 ? '99+' : notifications.unreadCount }}</span>
        </RouterLink>
        <span
          v-else
          class="brand-caption"
        >维途 · 找到同路的人</span>
      </div>
    </header>
    <main
      id="main-content"
      tabindex="-1"
    >
      <RouterView v-slot="{ Component, route: viewRoute }">
        <Transition
          :name="transitionName"
          mode="out-in"
        >
          <component
            :is="Component"
            :key="viewRoute.matched[0]?.path || viewRoute.path"
          />
        </Transition>
      </RouterView>
    </main>
    <nav
      v-if="!isGuest && !isTask"
      class="bottom-nav"
      aria-label="底部导航"
    >
      <RouterLink
        v-for="item in navigation"
        :key="item.to"
        :to="item.to"
        :class="{ selected: section === item.section }"
        :aria-current="section === item.section ? 'page' : undefined"
      >
        <span class="bottom-icon"><van-icon
          :name="item.icon"
          aria-hidden="true"
        /><span
          v-if="item.section === 'messages' && notifications.unreadCount"
          class="nav-dot"
          aria-label="有未读通知"
        /></span><span>{{ item.label }}</span>
      </RouterLink>
    </nav>
    <div
      class="toast-stack"
      aria-live="polite"
      aria-atomic="false"
    >
      <TransitionGroup name="toast">
        <div
          v-for="item in toast.items.value"
          :key="item.id"
          class="toast-item"
          :class="`tone-${item.tone}`"
          role="status"
        >
          <span>{{ item.message }}</span>
          <button
            type="button"
            class="toast-close"
            aria-label="关闭提示"
            @click="toast.dismiss(item.id)"
          >
            <van-icon
              name="cross"
              aria-hidden="true"
            />
          </button>
        </div>
      </TransitionGroup>
    </div>
  </div>
</template>
