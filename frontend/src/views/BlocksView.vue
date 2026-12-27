<script setup lang="ts">
import { useToast } from '../composables/useToast'
import { ref, watch } from 'vue'
import { apiClient } from '../api/client'
import { apiError, useCollection } from '../composables/useCollection'
import { timeLabel } from '../api/types'
import FeedbackState from '../components/FeedbackState.vue'
import ConfirmDialog from '../components/ConfirmDialog.vue'
import { useBlockStore } from '../stores/blocks'
const blocks = useBlockStore()
interface Block { userId: string; nickname?: string | null; blockedAt: string }
const { items, loading, error, nextCursor, load } = useCollection<Block>(() => '/me/blocks')
const selected = ref<Block | null>(null), busy = ref(false), actionError = ref(''), status = ref('')
async function unblock() {
  if (!selected.value || busy.value) return
  busy.value = true; actionError.value = ''
  try {
    await apiClient.delete(`/me/blocks/${selected.value.userId}`)
    blocks.setBlocked(selected.value.userId, false)
    selected.value = null; status.value = '已解除拉黑。旧关注和联系方式授权不会恢复。'
    await load()
  } catch (reason) { actionError.value = apiError(reason) }
  finally { busy.value = false }
}
const toast = useToast()
watch(status, value => { if (value) toast.success(value) })
</script>
<template>
  <section class="page">
    <RouterLink
      class="back"
      to="/profile"
    >
      ← 返回个人资料
    </RouterLink>
    <header class="content-head">
      <div>
        <p class="eyebrow">
          PRIVACY
        </p><h1>黑名单</h1><p class="muted">
          仅展示你主动拉黑的账号，不展开对方公开资料。
        </p>
      </div>
    </header>
    <FeedbackState
      v-if="error || !items.length"
      :loading="loading"
      :error="error"
      title="黑名单为空"
      description="你尚未拉黑任何账号。"
      @retry="load()"
    />
    <p
      v-else-if="loading"
      role="status"
    >
      正在更新黑名单…
    </p>
    <article
      v-for="item in items"
      :key="item.userId"
      class="surface applicant"
    >
      <div>
        <h2>{{ item.nickname?.trim() || '昵称暂不可用' }}</h2><p class="muted">
          拉黑于 {{ timeLabel(item.blockedAt) }}
        </p>
      </div>
      <button
        class="button outline"
        type="button"
        @click="selected = item; actionError = ''"
      >
        解除拉黑
      </button>
    </article>
    <button
      v-if="nextCursor"
      class="text-button"
      :disabled="loading"
      @click="load(true)"
    >
      加载更多
    </button>
    <ConfirmDialog
      :open="!!selected"
      title="解除拉黑"
      :busy="busy"
      @close="selected = null"
      @confirm="unblock"
    >
      <p>旧关注、申请和联系方式授权不会恢复。对方仍拉黑你时，双方限制继续生效。</p>
      <p
        v-if="actionError"
        class="form-error"
        role="alert"
      >
        {{ actionError }}
      </p>
    </ConfirmDialog>
  </section>
</template>
