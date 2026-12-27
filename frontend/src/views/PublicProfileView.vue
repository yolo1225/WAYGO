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
import { useBlockStore } from '../stores/blocks'
import { useRealtimeStore } from '../stores/realtime'
const route = useRoute()
const back = computed(() => profileReturnTarget(route.query.returnTo))
const session = useSessionStore()
const blocks = useBlockStore()
const targetId = computed(() => String(route.params.userId || ''))
const ownBlock = computed(() => blocks.userIds.includes(targetId.value))
const unavailable = ref(false)
const profile = ref<PublicProfile | null>(null), loading = ref(false), error = ref('')
const following = ref(false), relationshipLoading = ref(false), relationshipReady = ref(false), followBusy = ref(false), followError = ref('')
const genders: Record<string, string> = { MALE: '男', FEMALE: '女', NON_BINARY: '非二元', OTHER: '其他' }
let generation = 0
async function load() {
  const current = ++generation
  profile.value = null; loading.value = true; error.value = ''; unavailable.value = false
  following.value = false; relationshipReady.value = false; relationshipLoading.value = false; followBusy.value = false; followError.value = ''
  const target = targetId.value
  try {
    await blocks.refresh()
    if (current !== generation) return
    if (ownBlock.value) return
    const result = await apiClient.get<PublicProfile>(`/users/${encodeURIComponent(target)}/profile`)
    if (current === generation && !ownBlock.value) profile.value = result.data
  } catch (reason) {
    if (current === generation) {
      const status = (reason as { response?: { status?: number } }).response?.status
      if (status === 403 || status === 404) unavailable.value = true
      else error.value = apiError(reason)
    }
  }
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
watch(() => route.params.userId, () => {
  if (/^\/users\/\d+\/profile$/.test(route.path)) void load()
  else generation++
}, { immediate: true })
const unsubscribeRealtime = useRealtimeStore().subscribe(frame => {
  if (/^\/users\/\d+\/profile$/.test(route.path) && (frame.type === 'conversation.changed' && !frame.conversationId || frame.type === 'session.refresh')) void load()
})
onBeforeUnmount(() => { unsubscribeRealtime(); generation++ })
</script>
<template>
  <section class="page public-profile-page">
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
        v-if="(profile || ownBlock) && targetId !== session.account?.userId"
        class="profile-actions"
      >
        <button
          v-if="profile && !ownBlock"
          type="button"
          class="button outline"
          :disabled="followBusy || relationshipLoading || !relationshipReady"
          @click="toggleFollow"
        >
          {{ relationshipLoading ? '加载中…' : followBusy ? '处理中…' : following ? '取消关注' : '关注' }}
        </button>
        <BlockActions
          :key="targetId"
          :user-id="targetId"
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
      v-if="ownBlock"
      title="你已拉黑该用户"
      description="拉黑期间双方的公开资料互相隐藏。可通过右上角“更多”解除拉黑。"
    >
      <RouterLink
        class="button outline"
        to="/profile/blocks"
      >
        管理黑名单
      </RouterLink>
    </FeedbackState>
    <FeedbackState
      v-else-if="unavailable && !loading"
      title="这份资料当前不可见"
      description="该用户的公开资料暂不可访问，你可以返回继续浏览。"
    />
    <FeedbackState
      v-else-if="!profile"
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
