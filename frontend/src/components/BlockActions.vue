<script setup lang="ts">
import { computed, onBeforeUnmount, onDeactivated, onMounted, ref, watch } from 'vue'
import { apiClient } from '../api/client'
import { apiError } from '../composables/useCollection'
import { useSessionStore } from '../stores/session'
import { useBlockStore } from '../stores/blocks'
import ConfirmDialog from './ConfirmDialog.vue'
const props = defineProps<{ userId: string }>()
const emit = defineEmits<{ changed: [] }>()
const session = useSessionStore()
const blocks = useBlockStore()
const ownBlock = computed(() => blocks.userIds.includes(props.userId))
const loading = computed(() => !blocks.initialized || blocks.loading)
const root = ref<HTMLElement | null>(null)
const trigger = ref<HTMLButtonElement>()
const expanded = ref(false), busy = ref(false), error = ref(''), confirm = ref(false)
function onDocumentClick(event: MouseEvent) {
  if (expanded.value && root.value && !root.value.contains(event.target as Node)) expanded.value = false
}
function onKeydown(event: KeyboardEvent) {
  if (event.key === 'Escape' && expanded.value) { expanded.value = false; trigger.value?.focus() }
}
onMounted(() => {
  document.addEventListener('click', onDocumentClick)
  document.addEventListener('keydown', onKeydown)
})
onBeforeUnmount(() => {
  document.removeEventListener('click', onDocumentClick)
  document.removeEventListener('keydown', onKeydown)
  generation++
})
onDeactivated(() => { expanded.value = false; confirm.value = false })
let generation = 0
watch(() => props.userId, async () => {
  generation++
  expanded.value = false; error.value = ''; confirm.value = false
  await blocks.refresh()
}, { immediate: true })
async function execute() {
  if (busy.value) return
  const target = props.userId
  const nextBlocked = !ownBlock.value, actor = session.account?.userId, request = generation
  busy.value = true; error.value = ''
  try {
    if (nextBlocked) await apiClient.put(`/me/blocks/${target}`)
    else await apiClient.delete(`/me/blocks/${target}`)
    if (session.account?.userId === actor) blocks.setBlocked(target, nextBlocked)
    if (props.userId === target && request === generation) { confirm.value = false; expanded.value = false; emit('changed') }
  } catch (reason) { if (props.userId === target) error.value = apiError(reason) }
  finally { busy.value = false }
}
</script>
<template>
  <div
    v-if="userId !== session.account?.userId"
    ref="root"
    class="block-actions"
  >
    <button
      ref="trigger"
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
        @click="confirm = true; expanded = false"
      >
        {{ ownBlock ? '解除拉黑' : '拉黑' }}
      </button>
      <RouterLink
        class="text-button"
        :to="{ path: '/my-reports', query: { targetKind: 'USER', targetId: userId } }"
        @click="expanded = false"
      >
        举报用户
      </RouterLink>
    </div>
    <p
      v-if="(error || blocks.error) && !confirm"
      class="form-error"
      role="alert"
    >
      {{ error || blocks.error }}
      <button
        v-if="blocks.error"
        type="button"
        class="text-button"
        @click="blocks.refresh(true)"
      >
        重试关系状态
      </button>
    </p>
    <ConfirmDialog
      :open="confirm"
      :title="ownBlock ? '解除拉黑' : '拉黑用户'"
      :tone="ownBlock ? 'primary' : 'danger'"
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
        {{ error || blocks.error }}
      </p>
    </ConfirmDialog>
  </div>
</template>

<style scoped>
.block-actions { position: relative; flex-shrink: 0; }
.block-action-list { position: absolute; inset-inline-end: 0; inset-block-start: calc(100% + 8px); z-index: 5; display: grid; min-inline-size: 144px; max-inline-size: 80vw; padding: 8px; }
.block-action-list > * { text-align: start; }
</style>
