<script setup>
import { watch, ref } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import { apiClient } from '../api/client'
import { useSessionStore } from '../stores/session'
import AvatarUpload from '../components/AvatarUpload.vue'
import FeedbackState from '../components/FeedbackState.vue'

const route = useRoute()
const router = useRouter()
const session = useSessionStore()
const email = ref('')
const password = ref('')
const newPassword = ref('')
const nickname = ref('')
const school = ref('')
const college = ref('')
const gender = ref('')
const status = ref('')
const error = ref('')
const busy = ref(false)
const avatarBusy = ref(false)
const profileLoading = ref(false)
const profileError = ref('')
const path = () => route.path
const pageTitle = () => ({ '/login': '登录', '/register': '注册', '/verify-email': '验证邮箱', '/reset-password': '重设密码', '/forgot-password': '找回密码', '/profile/setup': '设置你的资料', '/profile': '个人资料', '/profile/edit': '编辑个人资料' }[path()] ?? 'WAYGO')

function redirectTarget() {
  const value = typeof route.query.redirect === 'string' ? route.query.redirect : '/trips'
  return value.startsWith('/') && !value.startsWith('//') ? value : '/trips'
}

function message(reason) {
  const response = reason?.response
  return response?.data?.message ?? '请求失败，请稍后重试。'
}

async function submit() {
  if (busy.value || avatarBusy.value) return
  busy.value = true
  error.value = ''
  status.value = ''
  try {
    if (path() === '/register') {
      await apiClient.post('/auth/register', { email: email.value, password: password.value })
      status.value = '账号已创建，请使用邮箱和密码登录。'
    } else if (path() === '/login') {
      const current = await session.login(email.value, password.value)
      await router.replace(!current.profileComplete ? { path: '/profile/setup', query: route.query } : redirectTarget())
    } else if (path() === '/verify-email') {
      const token = typeof route.query.token === 'string' ? route.query.token : ''
      if (!token) throw new Error('链接中缺少验证令牌。')
      await apiClient.post('/auth/verify', { token })
      status.value = '邮箱验证成功。请登录并设置昵称。'
      await session.load()
      if (session.account) await router.replace({ path: '/profile/setup', query: route.query })
    } else if (path() === '/forgot-password') {
      await apiClient.post('/auth/password/reset-request', { email: email.value })
      status.value = '如果该邮箱已注册，重设密码邮件已发送。'
    } else if (path() === '/reset-password') {
      const token = typeof route.query.token === 'string' ? route.query.token : ''
      if (!token) throw new Error('链接中缺少重设密码令牌。')
      await apiClient.post('/auth/password/reset', { token, newPassword: newPassword.value })
      await session.load()
      status.value = '密码已更新，请使用新密码登录。'
      if (!session.account) await router.replace('/login')
    } else {
      const payload = { nickname: nickname.value.trim(), school: school.value.trim() || null, college: college.value.trim() || null, gender: gender.value || null }
      await session.saveProfile(payload)
      status.value = '资料已保存。'
      await router.replace(path() === '/profile/edit' ? '/profile' : redirectTarget())
    }
  } catch (reason) {
    error.value = reason instanceof Error && !('response' in reason) ? reason.message : message(reason)
  } finally {
    busy.value = false
  }
}

async function logout() {
  try {
    await session.logout()
    await router.replace('/login')
  } catch (reason) {
    error.value = message(reason)
  }
}

async function loadProfileForm() {
  profileLoading.value = true
  profileError.value = ''
  try {
    const profile = session.profile ?? await session.refresh()
    if (session.account?.userId !== profile.userId) return
    nickname.value = profile.nickname ?? ''
    school.value = profile.school ?? ''
    college.value = profile.college ?? ''
    gender.value = profile.gender ?? ''
  } catch (reason) {
    profileError.value = message(reason)
  } finally {
    profileLoading.value = false
  }
}

watch(() => route.path, () => {
  status.value = ''; error.value = ''; password.value = ''; newPassword.value = ''
  if (path().startsWith('/profile')) void loadProfileForm()
}, { immediate: true })
</script>

<template>
  <section
    class="workspace-page auth-page"
    :class="{ 'profile-edit-page': path() === '/profile/edit' }"
  >
    <div
      class="auth-frame"
      :class="{ 'single-column': path() === '/profile/edit' }"
    >
      <aside
        v-if="path() !== '/profile/edit'"
        class="auth-side"
      >
        <div class="brand-light">
          <b
            class="arrow-mark"
            aria-hidden="true"
          >↗</b><div><strong>WAYGO</strong><small>维途 · 找到同路的人</small></div>
        </div><div class="auth-copy">
          <p class="eyebrow">
            FIND YOUR WAY
          </p><h2>让每一次出发，<br>都有人同行。</h2><p>清晰的路线，合适的时间，刚好同路的人。</p>
        </div><div class="wayline">
          <b />校园<i />下一站<b />
        </div>
      </aside><div class="auth-main">
        <article class="auth-card">
          <RouterLink
            v-if="path() === '/profile/edit'"
            class="back"
            to="/profile"
          >
            ← 返回个人资料
          </RouterLink>
          <p
            v-if="path() !== '/profile/edit'"
            class="eyebrow"
          >
            WAYGO · 维途
          </p>
          <h1>{{ pageTitle() }}</h1>
          <form
            v-if="['/login', '/register'].includes(path())"
            @submit.prevent="submit"
          >
            <label>邮箱<input
              v-model="email"
              autocomplete="email"
              type="email"
              required
              maxlength="254"
            ></label>
            <label>密码<input
              v-model="password"
              :autocomplete="path() === '/login' ? 'current-password' : 'new-password'"
              type="password"
              minlength="8"
              maxlength="72"
              required
            ></label>
            <button
              class="primary-btn"
              :disabled="busy"
            >
              {{ busy ? '请稍候…' : path() === '/login' ? '登录并继续' : '继续' }}
            </button>
          </form>
          <form
            v-else-if="path() === '/forgot-password'"
            @submit.prevent="submit"
          >
            <label>邮箱<input
              v-model="email"
              autocomplete="email"
              type="email"
              required
              maxlength="254"
            ></label>
            <button
              class="primary-btn"
              :disabled="busy"
            >
              发送重设邮件
            </button>
          </form>
          <form
            v-else-if="path() === '/reset-password'"
            @submit.prevent="submit"
          >
            <label>新密码<input
              v-model="newPassword"
              autocomplete="new-password"
              type="password"
              minlength="8"
              maxlength="72"
              required
            ></label>
            <button
              class="primary-btn"
              :disabled="busy"
            >
              保存新密码
            </button>
          </form>
          <form
            v-else-if="path() === '/verify-email'"
            @submit.prevent="submit"
          >
            <p class="lede">
              确认验证后即可设置昵称并继续。
            </p>
            <button
              class="primary-btn"
              :disabled="busy"
            >
              确认验证邮箱
            </button>
          </form>
          <FeedbackState
            v-else-if="profileLoading || profileError"
            :loading="profileLoading"
            :error="profileError"
            @retry="loadProfileForm"
          />
          <template v-else>
            <div
              v-if="session.profile"
              class="profile-editor-avatar"
            >
              <AvatarUpload
                :disabled="busy"
                @busy="avatarBusy = $event"
              />
              <p class="avatar-save-note">
                头像选择后立即更新，其他资料需保存。
              </p>
            </div>
            <form
              class="profile-editor-form"
              @submit.prevent="submit"
            >
              <fieldset
                :disabled="busy"
                class="profile-editor-fields"
              >
                <legend>公开资料</legend>
                <p class="section-description">
                  这些信息会展示在你的公开名片中。
                </p>
                <div class="profile-editor-grid">
                  <label class="full-width">昵称<input
                    v-model="nickname"
                    autocomplete="nickname"
                    maxlength="50"
                    required
                  ></label>
                  <label>学校（选填）<input
                    v-model="school"
                    autocomplete="organization"
                    maxlength="120"
                  ></label>
                  <label>学院（选填）<input
                    v-model="college"
                    maxlength="120"
                  ></label>
                  <label>性别（选填）<select v-model="gender"><option value="">未公开</option><option value="MALE">男</option><option value="FEMALE">女</option><option value="NON_BINARY">非二元</option><option value="OTHER">其他</option></select></label>
                </div>
                <p
                  v-if="school || college"
                  class="profile-field-note"
                >
                  学校和学院为自行填写信息，尚未核验。
                </p>
              </fieldset>
              <section
                v-if="session.profile"
                class="profile-account-info"
                aria-labelledby="profile-account-heading"
              >
                <h2 id="profile-account-heading">
                  账号信息 <small>仅你可见</small>
                </h2>
                <div class="account-email">
                  <div><span>登录邮箱</span><p>{{ session.profile.email }}</p></div><span
                    class="badge"
                    :class="session.profile.emailVerified ? 'open' : 'paused'"
                  >{{ session.profile.emailVerified ? '已验证' : '未验证' }}</span>
                </div>
              </section>
              <div class="profile-editor-actions">
                <button
                  class="primary-btn"
                  :disabled="busy || avatarBusy"
                >
                  {{ busy ? '正在保存…' : '保存资料' }}
                </button>
              </div>
            </form>
            <RouterLink
              v-if="path() === '/profile' && session.profile"
              :to="{ path: `/users/${session.profile.userId}/profile`, query: { returnTo: route.fullPath } }"
            >
              查看公开资料
            </RouterLink>
            <button
              v-if="path() === '/profile'"
              class="secondary-btn"
              @click="logout"
            >
              退出登录
            </button>
          </template>
          <p
            v-if="status"
            class="success"
            role="status"
          >
            {{ status }}
          </p>
          <p
            v-if="error"
            class="form-error"
            role="alert"
          >
            {{ error }}
          </p>
          <nav class="auth-links">
            <RouterLink
              v-if="path() === '/login'"
              :to="{ path: '/register', query: route.query }"
            >
              还没有账号？注册
            </RouterLink>
            <RouterLink
              v-if="path() === '/login'"
              to="/forgot-password"
            >
              忘记密码？
            </RouterLink>
            <RouterLink
              v-if="path() === '/register'"
              :to="{ path: '/login', query: route.query }"
            >
              已有账号？登录
            </RouterLink>
            <RouterLink
              v-if="['/verify-email', '/reset-password'].includes(path())"
              to="/login"
            >
              前往登录
            </RouterLink>
          </nav>
        </article>
      </div>
    </div>
  </section>
</template>

<style scoped>
.auth-frame.single-column {
  grid-template-columns: minmax(0, 1fr);
  min-height: 0;
  max-width: 720px;
  margin-inline: auto;
}
.profile-edit-page .auth-main {
  padding: 32px 40px;
}
.profile-edit-page .auth-card {
  max-width: 640px;
}
@media (max-width: 599px) {
  .profile-edit-page .auth-main {
    padding: 20px 16px;
  }
}
.profile-editor-avatar { padding-block:20px 28px; border-bottom:1px solid var(--waygo-outline); margin-bottom:28px; }
.avatar-save-note { margin:16px 0 0; color:var(--waygo-muted); font-size:13px; }
.profile-editor-fields { margin:0; padding:0; min-width:0; border:0; }
.profile-editor-fields legend { padding:0; margin-bottom:6px; font-size:18px; font-weight:650; }
.section-description { margin:0 0 20px; color:var(--waygo-muted); font-size:14px; }
.profile-editor-grid { display:grid; grid-template-columns:repeat(2,minmax(0,1fr)); gap:20px; }
.profile-editor-grid .full-width { grid-column:1 / -1; }
.profile-field-note { margin:16px 0 0; color:var(--waygo-muted); font-size:13px; }
.profile-account-info { margin-top:12px; padding-top:24px; border-top:1px solid var(--waygo-outline); }
.profile-account-info h2 { display:flex; align-items:baseline; gap:12px; margin:0 0 16px; font-size:18px; }
.profile-account-info h2 small { color:var(--waygo-muted); font-size:12px; font-weight:400; }
.account-email { display:flex; flex-wrap:wrap; align-items:center; justify-content:space-between; gap:12px; }
.account-email > div { min-width:0; }
.account-email > div > span { color:var(--waygo-muted); font-size:13px; }
.account-email p { margin:4px 0 0; overflow-wrap:anywhere; font-size:15px; }
.profile-editor-actions { padding-top:20px; }
.profile-editor-actions .primary-btn { width:100%; min-height:48px; }
@media(max-width:599px) {
  .profile-editor-grid { grid-template-columns:minmax(0,1fr); gap:16px; }
  .profile-editor-avatar { padding-top:0; padding-bottom:24px; margin-bottom:24px; }
}
</style>
