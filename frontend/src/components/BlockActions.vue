<script setup lang="ts">
import { ref, watch } from 'vue'
import { apiClient } from '../api/client'
import { apiError } from '../composables/useCollection'
import { useSessionStore } from '../stores/session'
import ConfirmDialog from './ConfirmDialog.vue'
const props = defineProps<{ userId: string }>()
const emit = defineEmits<{ changed: [] }>()
const session = useSessionStore()
const expanded = ref(false), ownBlock = ref(false), loading = ref(false), busy = ref(false), error = ref(''), confirm = ref(false)
let generation = 0
watch(() => props.userId, async userId => {
  const request = ++generation
  expanded.value = false; ownBlock.value = false; error.value = ''; loading.value = true; confirm.value = false
  try {
    let cursor: string | null = null
    do {
      const response: { data: { items: { userId: string }[]; nextCursor: string | null } } = await apiClient.get('/me/blocks', { params: { limit: 100, ...(cursor ? { cursor } : {}) } })
      if (request !== generation) return
      if (response.data.items.some(item => item.userId === userId)) { ownBlock.value = true; break }
      cursor = response.data.nextCursor
    } while (cursor)
  } catch (reason) { if (request === generation) error.value = apiError(reason) }
  finally { if (request === generation) loading.value = false }
}, { immediate: true })
async function execute() {
  if (busy.value) return
  const target = props.userId
  busy.value = true; error.value = ''
  try {
    if (ownBlock.value) await apiClient.delete(`/me/blocks/${target}`)
    else await apiClient.put(`/me/blocks/${target}`)
    if (props.userId === target) { ownBlock.value = !ownBlock.value; confirm.value = false; expanded.value = false; emit('changed') }
  } catch (reason) { if (props.userId === target) error.value = apiError(reason) }
  finally { busy.value = false }
}
</script>
<template>
  <div
    v-if="userId !== session.account?.userId"
    class="block-actions"
  >
    <button
      type="button"
      class="button outline"
      :aria-expanded="expanded"
      @click="expanded = !expanded"
    >
      更多
    </button>
    <div
      v-if="expanded"
      class="block-action-list surface"
    >
      <button
        type="button"
        class="text-button"
        :disabled="loading || busy"
        @click="confirm = true"
      >
        {{ ownBlock ? '解除拉黑' : '拉黑' }}
      </button>
      <RouterLink
        class="text-button"
        :to="{ path: '/my-reports', query: { targetKind: 'USER', targetId: userId } }"
      >
        举报用户
      </RouterLink>
    </div>
    <p
      v-if="error && !confirm"
      class="form-error"
      role="alert"
    >
      {{ error }}
    </p>
    <ConfirmDialog
      :open="confirm"
      :title="ownBlock ? '解除拉黑' : '拉黑用户'"
      :busy="busy"
      @close="confirm = false"
      @confirm="execute"
    >
      <p>{{ ownBlock ? '解除后旧关注和联系方式授权不会恢复。对方仍拉黑你时，双方限制继续生效。' : '双方将无法私信、关注或交换联系方式。已有私信历史和必要同行安排仍可查看。' }}</p>
      <p
        v-if="error"
        class="form-error"
        role="alert"
      >
        {{ error }}
      </p>
    </ConfirmDialog>
  </div>
</template>

<style scoped>
.block-actions { position: relative; flex-shrink: 0; }
.block-action-list { position: absolute; inset-inline-end: 0; inset-block-start: calc(100% + 8px); z-index: 5; display: grid; min-inline-size: 144px; max-inline-size: 80vw; padding: 8px; }
.block-action-list > * { text-align: start; }
</style>
