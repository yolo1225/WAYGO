<script setup>
import { watch, ref } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import { apiClient } from '../api/client'
import { useSessionStore } from '../stores/session'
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

async function upload(event) {
  const file = event.target.files?.[0]
  if (!file) return
  const data = new globalThis.FormData()
  data.append('file', file)
  try {
    await apiClient.put('/me/avatar', data)
    await session.refresh()
    status.value = '头像已更新。'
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
          <p class="eyebrow">
            WAYGO · 维途
          </p>
          <h1>{{ pageTitle() }}</h1>
          <p
            v-if="path() !== '/profile/edit'"
            class="lede"
          >
            让每一次出发，都有人同行。
          </p>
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
              class="profile-summary"
            >
              <h2>{{ session.profile.nickname }}</h2>
              <p>{{ session.profile.email }} · {{ session.profile.emailVerified ? '邮箱已验证' : '邮箱未验证' }}</p>
            </div>
            <form @submit.prevent="submit">
              <label>昵称<input
                v-model="nickname"
                autocomplete="nickname"
                maxlength="50"
                required
              ></label>
              <label>学校（选填）<input
                v-model="school"
                maxlength="120"
              ></label>
              <label>学院（选填）<input
                v-model="college"
                maxlength="120"
              ></label>
              <label>性别（选填）<select v-model="gender"><option value="">未公开</option><option value="MALE">男</option><option value="FEMALE">女</option><option value="NON_BINARY">非二元</option><option value="OTHER">其他</option></select></label>
              <p
                v-if="school || college"
                class="lede"
              >
                学校和学院为自行填写信息，尚未核验。
              </p>
              <button
                class="primary-btn"
                :disabled="busy"
              >
                保存资料
              </button>
            </form>
            <label class="file-picker">更新头像<input
              type="file"
              accept="image/png,image/jpeg"
              @change="upload"
            ></label>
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
  max-width: 640px;
  margin-inline: auto;
}
.profile-edit-page .auth-main {
  padding: 32px;
}
.profile-edit-page .auth-card {
  max-width: 520px;
}
@media (max-width: 599px) {
  .profile-edit-page .auth-main {
    padding: 20px 16px;
  }
}
</style>
