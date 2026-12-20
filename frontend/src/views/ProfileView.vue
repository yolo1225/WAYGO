<script setup lang="ts">
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { useSessionStore } from '../stores/session'
import { apiClient } from '../api/client'
import { apiError } from '../composables/useCollection'
import ConfirmDialog from '../components/ConfirmDialog.vue'
const session = useSessionStore()
const router = useRouter()
const confirm = ref(false), busy = ref(false), error = ref('')
const genders: Record<string, string> = { MALE: '男', FEMALE: '女', NON_BINARY: '非二元', OTHER: '其他' }
async function logout() {
  busy.value = true; error.value = ''
  try { await apiClient.post('/auth/logout'); session.clear(); confirm.value = false; await router.replace('/login') }
  catch (reason) { error.value = apiError(reason) }
  finally { busy.value = false }
}
</script>

<template>
  <section
    v-if="session.profile"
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
    </header><article class="surface">
      <div class="profile-hero">
        <img
          v-if="session.profile.avatarUrl"
          class="avatar profile-avatar"
          :src="session.profile.avatarUrl"
          alt="我的头像"
        ><span
          v-else
          class="avatar profile-avatar"
        >{{ session.profile.nickname?.slice(0, 1) }}</span><div><h2>{{ session.profile.nickname }}</h2><p><span class="badge open">邮箱已验证</span> <small>同行资料由你自主填写</small></p></div>
      </div><div class="profile-grid">
        <div class="profile-block">
          <h2>公开资料</h2><dl><div><dt>学校</dt><dd>{{ session.profile.school || '未填写' }}{{ session.profile.school ? ' · 未核验' : '' }}</dd></div><div><dt>学院</dt><dd>{{ session.profile.college || '未填写' }}{{ session.profile.college ? ' · 未核验' : '' }}</dd></div><div><dt>性别</dt><dd>{{ genders[session.profile.gender || ''] || '未公开' }}</dd></div></dl><RouterLink
            class="text-button"
            :to="`/users/${session.profile.userId}/profile`"
          >
            查看公开资料 →
          </RouterLink>
        </div><div class="profile-block">
          <h2>账号与隐私</h2><dl><div><dt>登录邮箱</dt><dd>{{ session.profile.email }}</dd></div><div><dt>邮箱状态</dt><dd>{{ session.profile.emailVerified ? '已验证' : '未验证' }}</dd></div></dl><p class="privacy-note">
            登录邮箱仅本人可见。联系方式需双方在有效同行关系下自主确认，不会随公开资料展示。
          </p>
        </div>
      </div>
    </article><nav
      class="profile-links"
      aria-label="个人功能"
    >
      <RouterLink to="/my-trips">
        我的行程 →
      </RouterLink><RouterLink to="/my-trips?tab=drafts">
        我的草稿 →
      </RouterLink><RouterLink to="/my-applications">
        我的申请 →
      </RouterLink><RouterLink to="/messages">
        消息 →
      </RouterLink><RouterLink to="/notifications">
        通知 →
      </RouterLink><RouterLink to="/my-reports">
        举报与反馈 →
      </RouterLink><button
        class="text-button"
        @click="confirm = true"
      >
        退出登录
      </button>
    </nav><ConfirmDialog
      :open="confirm"
      title="退出登录"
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
