<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { apiClient } from '../api/client'
import type { PublicProfile } from '../api/types'
import { apiError } from '../composables/useCollection'
import BlockActions from '../components/BlockActions.vue'
import FeedbackState from '../components/FeedbackState.vue'
import { useSessionStore } from '../stores/session'
import { profileReturnTarget } from '../router/profileReturn'
import { useRealtimeStore } from '../stores/realtime'
const route = useRoute()
const back = computed(() => profileReturnTarget(route.query.returnTo))
const session = useSessionStore()
const profile = ref<PublicProfile | null>(null), loading = ref(false), error = ref('')
const following = ref(false), relationshipLoading = ref(false), relationshipReady = ref(false), followBusy = ref(false), followError = ref('')
const genders: Record<string, string> = { MALE: '男', FEMALE: '女', NON_BINARY: '非二元', OTHER: '其他' }
let generation = 0
async function load() {
  const current = ++generation
  profile.value = null; loading.value = true; error.value = ''
  following.value = false; relationshipReady.value = false; relationshipLoading.value = false; followBusy.value = false; followError.value = ''
  try { const result = await apiClient.get<PublicProfile>(`/users/${encodeURIComponent(String(route.params.userId))}/profile`); if (current === generation) profile.value = result.data }
  catch (reason) { if (current === generation) error.value = (reason as { response?: { status?: number } }).response?.status === 404 ? '这份资料当前不可见。' : apiError(reason) }
  finally { if (current === generation) loading.value = false }
  if (current === generation && profile.value && profile.value.userId !== session.account?.userId) await loadRelationship()
}
async function loadRelationship() {
  const target = profile.value?.userId, current = generation
  if (!target || relationshipLoading.value) return
  relationshipLoading.value = true; relationshipReady.value = false; followError.value = ''
  try {
    const response = await apiClient.get<{ following: boolean }>(`/users/${encodeURIComponent(target)}/relationship`)
    if (current === generation) { following.value = response.data.following; relationshipReady.value = true }
  } catch (reason) { if (current === generation) followError.value = apiError(reason) }
  finally { if (current === generation) relationshipLoading.value = false }
}
async function toggleFollow() {
  const target = profile.value?.userId, current = generation
  if (!target || target === session.account?.userId || followBusy.value || !relationshipReady.value) return
  const nextFollowing = !following.value
  followBusy.value = true; followError.value = ''
  try {
    if (nextFollowing) await apiClient.put(`/me/follows/${encodeURIComponent(target)}`)
    else await apiClient.delete(`/me/follows/${encodeURIComponent(target)}`)
    if (current === generation) following.value = nextFollowing
  } catch (reason) { if (current === generation) followError.value = apiError(reason) }
  finally { if (current === generation) followBusy.value = false }
}
watch(() => route.params.userId, load, { immediate: true })
const unsubscribeRealtime = useRealtimeStore().subscribe(frame => {
  if (frame.type === 'conversation.changed' && !frame.conversationId || frame.type === 'session.refresh') void load()
})
onBeforeUnmount(() => { unsubscribeRealtime(); generation++ })
</script>
<template>
  <section class="page">
    <RouterLink
      class="back"
      :to="back.to"
      replace
    >
      ← {{ back.label }}
    </RouterLink><header class="content-head">
      <div>
        <p class="eyebrow">
          PUBLIC PROFILE
        </p><h1>公开资料</h1>
      </div><div
        v-if="profile && profile.userId !== session.account?.userId"
        class="profile-actions"
      >
        <button
          type="button"
          class="button outline"
          :disabled="followBusy || relationshipLoading || !relationshipReady"
          @click="toggleFollow"
        >
          {{ relationshipLoading ? '加载中…' : followBusy ? '处理中…' : following ? '取消关注' : '关注' }}
        </button>
        <BlockActions
          :key="profile.userId"
          :user-id="profile.userId"
          @changed="load"
        />
      </div>
    </header>
    <p
      v-if="followError"
      class="form-error"
      role="alert"
    >
      {{ followError }}
      <button
        v-if="!relationshipReady"
        type="button"
        class="text-button"
        @click="loadRelationship"
      >
        重试关注状态
      </button>
    </p>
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

<style scoped>
.profile-actions { display: flex; flex-wrap: wrap; justify-content: flex-end; gap: 8px; }
.profile-actions > .button { white-space: nowrap; }
</style>
