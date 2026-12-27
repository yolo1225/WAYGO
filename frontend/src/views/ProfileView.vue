<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useSessionStore } from '../stores/session'
import { apiError } from '../composables/useCollection'
import ConfirmDialog from '../components/ConfirmDialog.vue'
import FeedbackState from '../components/FeedbackState.vue'
const session = useSessionStore()
const router = useRouter()
const route = useRoute()
const confirm = ref(false), busy = ref(false), error = ref('')
const profileLoading = ref(!session.profile)
const profileError = ref('')
const genders: Record<string, string> = { MALE: '男', FEMALE: '女', NON_BINARY: '非二元', OTHER: '其他' }
const shortcuts = [
  { to: '/my-trips', label: '我的行程', icon: 'guide-o' },
  { to: '/my-trips?tab=drafts', label: '我的草稿', icon: 'edit' },
  { to: '/my-applications', label: '我的申请', icon: 'todo-list-o' },
  { to: '/messages', label: '消息', icon: 'chat-o' },
  { to: '/notifications', label: '通知', icon: 'bell' },
  { to: '/profile/blocks', label: '黑名单', icon: 'closed-eye' },
  { to: '/my-reports', label: '举报与反馈', icon: 'shield-o' },
]
async function logout() {
  busy.value = true; error.value = ''
  try { await session.logout(); confirm.value = false; await router.replace('/login') }
  catch (reason) { error.value = apiError(reason) }
  finally { busy.value = false }
}

async function loadProfile() {
  if (session.profile) return
  profileLoading.value = true
  profileError.value = ''
  try { await session.refresh() }
  catch (reason) { profileError.value = apiError(reason) }
  finally { profileLoading.value = false }
}

onMounted(loadProfile)
</script>

<template>
  <section
    v-if="session.account"
    class="page"
  >
    <header class="content-head">
      <div>
        <p class="eyebrow">
          MY WAYGO
        </p><h1>个人资料</h1>
      </div><RouterLink
        class="button outline"
        to="/profile/edit"
      >
        编辑资料
      </RouterLink>
    </header><FeedbackState
      v-if="!session.profile"
      :loading="profileLoading"
      :error="profileError"
      @retry="loadProfile"
    /><article
      v-else
      class="surface"
    >
      <div class="profile-hero">
        <img
          v-if="session.profile.avatarUrl"
          class="avatar profile-avatar"
          :src="session.profile.avatarUrl"
          alt="我的头像"
        ><span
          v-else
          class="avatar profile-avatar"
        >{{ session.profile.nickname?.slice(0, 1) }}</span><div>
          <h2>{{ session.profile.nickname }}</h2><p>
            <span
              class="badge"
              :class="session.profile.emailVerified ? 'open' : 'paused'"
            >{{ session.profile.emailVerified ? '邮箱已验证' : '邮箱未验证' }}</span> <small>同行资料由你自主填写</small>
          </p>
        </div>
      </div><div class="profile-grid">
        <div class="profile-block">
          <h2>公开资料</h2><dl><div><dt>学校</dt><dd>{{ session.profile.school || '未填写' }}{{ session.profile.school ? ' · 未核验' : '' }}</dd></div><div><dt>学院</dt><dd>{{ session.profile.college || '未填写' }}{{ session.profile.college ? ' · 未核验' : '' }}</dd></div><div><dt>性别</dt><dd>{{ genders[session.profile.gender || ''] || '未公开' }}</dd></div></dl><RouterLink
            class="text-button"
            :to="{ path: `/users/${session.profile.userId}/profile`, query: { returnTo: route.fullPath } }"
          >
            查看公开资料 →
          </RouterLink>
        </div><div class="profile-block">
          <h2>账号与隐私</h2><dl><div><dt>登录邮箱</dt><dd>{{ session.profile.email }}</dd></div><div><dt>邮箱状态</dt><dd>{{ session.profile.emailVerified ? '已验证' : '未验证' }}</dd></div></dl><p class="privacy-note">
            登录邮箱仅本人可见。联系方式需双方在有效同行关系下自主确认，不会随公开资料展示。
          </p>
        </div>
      </div>
    </article>
    <nav
      class="profile-links"
      aria-label="个人功能"
    >
      <RouterLink
        v-if="session.profile?.permissions?.some(permission => ['REPORT_QUEUE_READ', 'REPORT_ASSIGN', 'REPORT_HANDLE'].includes(permission))"
        class="profile-shortcut"
        to="/admin/reports"
      >
        举报案件管理 →
      </RouterLink>
      <RouterLink
        v-if="session.profile?.permissions?.includes('USER_MANAGE')"
        class="profile-shortcut"
        to="/admin/users"
      >
        用户管理 →
      </RouterLink>
      <RouterLink
        v-if="session.profile?.permissions?.includes('TRIP_MANAGE')"
        class="profile-shortcut"
        to="/admin/trips"
      >
        行程管理 →
      </RouterLink>
      <RouterLink
        v-if="session.profile?.permissions?.includes('PLACE_MANAGE')"
        class="profile-shortcut"
        to="/admin/places"
      >
        地点维护 →
      </RouterLink>
      <RouterLink
        v-if="session.profile?.roles?.includes('operator')"
        class="profile-shortcut"
        to="/admin/statistics"
      >
        试点统计 →
      </RouterLink>
      <RouterLink
        v-for="shortcut in shortcuts"
        :key="shortcut.to"
        class="profile-shortcut"
        :to="shortcut.to"
      >
        <van-icon
          :name="shortcut.icon"
          class="shortcut-icon"
          aria-hidden="true"
        />
        <span>{{ shortcut.label }}</span>
        <van-icon
          name="arrow"
          class="shortcut-arrow"
          aria-hidden="true"
        />
      </RouterLink>
    </nav>
    <div class="profile-session-actions">
      <button
        class="text-button logout-button"
        type="button"
        @click="confirm = true"
      >
        退出登录
      </button>
    </div>
    <ConfirmDialog
      :open="confirm"
      title="退出登录"
      tone="danger"
      :busy="busy"
      confirm-label="退出登录"
      @close="confirm = false"
      @confirm="logout"
    >
      <p>退出后，需要重新登录才能查看行程和消息。</p><p
        v-if="error"
        class="form-error"
        role="alert"
      >
        {{ error }}
      </p>
    </ConfirmDialog>
  </section>
</template>

<style scoped>
.profile-links {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(220px, 1fr));
  gap: 8px;
  margin-block-start: 14px;
}

.profile-shortcut {
  display: grid;
  grid-template-columns: auto minmax(0, 1fr) auto;
  align-items: center;
  gap: 8px;
  min-block-size: 56px;
  padding: 8px;
  border: 1px solid var(--waygo-outline);
  border-radius: 10px;
  background: var(--waygo-surface);
  color: var(--waygo-ink);
  font-size: 0.875rem;
  font-weight: 600;
}

.profile-shortcut:hover {
  border-color: var(--waygo-outline-strong);
  background: var(--waygo-surface-soft);
  color: var(--waygo-primary-deep);
  text-decoration: none;
}

.shortcut-icon {
  display: grid;
  place-items: center;
  inline-size: 28px;
  block-size: 28px;
  border-radius: 6px;
  background: var(--waygo-primary-container);
  color: var(--waygo-primary-deep);
  font-size: 1rem;
}

.shortcut-arrow {
  color: var(--waygo-muted);
  font-size: 0.75rem;
}

.profile-session-actions {
  display: flex;
  justify-content: flex-end;
  margin-block-start: 8px;
}

.logout-button {
  border-radius: 8px;
  color: var(--waygo-muted);
}

.logout-button:hover {
  background: var(--waygo-error-soft);
  color: var(--waygo-error);
}

.profile-shortcut:focus-visible,
.logout-button:focus-visible {
  outline: 3px solid var(--waygo-primary);
  outline-offset: 2px;
}

@media (max-width: 599px) {
  .profile-links {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
</style>
