<script setup lang="ts">
import { ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { useSessionStore } from './stores/session'
const session = useSessionStore()
const route = useRoute()
const menu = ref<HTMLDetailsElement>()
function closeMenu() { if (menu.value) menu.value.open = false }
watch(() => route.fullPath, closeMenu)
function escapeMenu(event: KeyboardEvent) {
  if (event.key === 'Escape' && menu.value?.open) { closeMenu(); menu.value.querySelector('summary')?.focus() }
}
</script>

<template>
  <a
    class="skip-link"
    href="#main-content"
  >跳到主要内容</a>
  <header class="waybar">
    <div class="waybar-inner">
      <RouterLink
        class="wordmark"
        to="/trips"
      >
        <b aria-hidden="true">↗</b><span>WAYGO</span>
      </RouterLink>
      <nav
        class="main-links"
        aria-label="主导航"
      >
        <RouterLink
          to="/trips"
          :class="{ selected: route.path.startsWith('/trips') }"
          :aria-current="route.path.startsWith('/trips') ? 'page' : undefined"
        >
          发现
        </RouterLink>
        <RouterLink
          to="/my-trips"
          :class="{ selected: ['/my-trips', '/my-applications'].includes(route.path) }"
          :aria-current="['/my-trips', '/my-applications'].includes(route.path) ? 'page' : undefined"
        >
          行程
        </RouterLink>
        <RouterLink
          to="/profile"
          :class="{ selected: route.path.startsWith('/profile') }"
          :aria-current="route.path.startsWith('/profile') ? 'page' : undefined"
        >
          我的
        </RouterLink>
        <RouterLink
          class="message-link"
          to="/messages"
          :class="{ selected: route.path.startsWith('/messages') }"
          :aria-current="route.path.startsWith('/messages') ? 'page' : undefined"
          aria-label="消息"
        >
          消息
        </RouterLink>
      </nav>
      <RouterLink
        class="user-link"
        to="/profile"
        aria-label="个人资料"
      >
        <img
          v-if="session.profile?.avatarUrl"
          class="user-dot"
          :src="session.profile.avatarUrl"
          alt=""
        ><span
          v-else
          class="user-dot"
        >{{ session.profile?.nickname?.slice(0, 1) || '我' }}</span>
      </RouterLink>
      <details
        ref="menu"
        class="page-menu"
        @focusout="event => { if (!menu?.contains(event.relatedTarget as Node)) closeMenu() }"
        @keydown="escapeMenu"
      >
        <summary
          aria-label="更多导航"
          title="更多导航"
        >
          ☰
        </summary>
        <nav
          class="toc"
          aria-label="更多导航"
          @click="closeMenu"
        >
          <RouterLink to="/trips">
            行程大厅
          </RouterLink><RouterLink to="/trips/new">
            发布行程
          </RouterLink>
          <RouterLink to="/my-trips">
            我的行程
          </RouterLink><RouterLink to="/my-applications">
            我的申请
          </RouterLink>
          <RouterLink to="/messages">
            消息
          </RouterLink><RouterLink to="/notifications">
            通知
          </RouterLink>
          <RouterLink to="/my-reports">
            举报与反馈
          </RouterLink><RouterLink to="/profile">
            个人资料
          </RouterLink>
        </nav>
      </details>
    </div>
  </header>
  <main
    id="main-content"
    tabindex="-1"
  >
    <RouterView v-slot="{ Component, route: viewRoute }">
      <Transition
        name="page"
        mode="out-in"
      >
        <component
          :is="Component"
          :key="viewRoute.fullPath"
        />
      </Transition>
    </RouterView>
  </main>
</template>
