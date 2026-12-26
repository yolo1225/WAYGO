<script setup lang="ts">
import { ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { apiClient } from '../api/client'
import type { PublicProfile } from '../api/types'
import { apiError } from '../composables/useCollection'
import BlockActions from '../components/BlockActions.vue'
import FeedbackState from '../components/FeedbackState.vue'
const route = useRoute()
const profile = ref<PublicProfile | null>(null), loading = ref(false), error = ref('')
const genders: Record<string, string> = { MALE: '男', FEMALE: '女', NON_BINARY: '非二元', OTHER: '其他' }
let generation = 0
async function load() {
  const current = ++generation
  profile.value = null; loading.value = true; error.value = ''
  try { const result = await apiClient.get<PublicProfile>(`/users/${encodeURIComponent(String(route.params.userId))}/profile`); if (current === generation) profile.value = result.data }
  catch (reason) { if (current === generation) error.value = (reason as { response?: { status?: number } }).response?.status === 404 ? '这份资料当前不可见。' : apiError(reason) }
  finally { if (current === generation) loading.value = false }
}
watch(() => route.params.userId, load, { immediate: true })
</script>
<template>
  <section class="page">
    <RouterLink
      class="back"
      to="/trips"
    >
      ← 返回行程大厅
    </RouterLink><header class="content-head">
      <div>
        <p class="eyebrow">
          PUBLIC PROFILE
        </p><h1>公开资料</h1>
      </div><BlockActions
        v-if="profile"
        :user-id="profile.userId"
        @changed="load"
      /><RouterLink
        v-if="profile"
        class="button outline"
        :to="{ path: '/my-reports', query: { targetKind: 'USER', targetId: profile.userId } }"
      >
        举报用户
      </RouterLink>
    </header>
    <FeedbackState
      v-if="!profile"
      :loading="loading"
      :error="error"
      @retry="load"
    />
    <article
      v-else
      class="surface profile-block"
    >
      <div class="profile-hero">
        <img
          v-if="profile.avatarUrl"
          class="avatar profile-avatar"
          :src="profile.avatarUrl"
          alt="用户头像"
        ><span
          v-else
          class="avatar profile-avatar"
        >{{ profile.nickname?.slice(0, 1) }}</span><div><h2>{{ profile.nickname }}</h2><p>公开同行资料</p></div>
      </div><dl><div><dt>学校</dt><dd>{{ profile.school || '未填写' }}{{ profile.school ? ' · 未核验' : '' }}</dd></div><div><dt>学院</dt><dd>{{ profile.college || '未填写' }}{{ profile.college ? ' · 未核验' : '' }}</dd></div><div><dt>性别</dt><dd>{{ genders[profile.gender || ''] || '未公开' }}</dd></div></dl><p class="privacy-note">
        学校和学院为用户自行填写，尚未核验。此页面不会展示登录邮箱或私密联系方式。
      </p>
    </article>
  </section>
</template>
