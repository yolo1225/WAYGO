<script setup lang="ts">
import { ref, watch, onBeforeUnmount } from 'vue'
const props = defineProps<{ open: boolean; title: string; busy?: boolean; confirmLabel?: string }>()
const emit = defineEmits<{ close: []; confirm: [] }>()
const dialog = ref<HTMLDialogElement>()
const titleId = `confirm-${globalThis.crypto.randomUUID()}`
let previousFocus: HTMLElement | null = null
watch(() => props.open, open => {
  if (open) { previousFocus = document.activeElement as HTMLElement; dialog.value?.showModal() }
  else { dialog.value?.close(); previousFocus?.focus() }
}, { flush: 'post' })
onBeforeUnmount(() => dialog.value?.close())
</script>

<template>
  <dialog
    ref="dialog"
    class="confirm-dialog"
    :aria-labelledby="titleId"
    @cancel.prevent="!busy && emit('close')"
  >
    <h2 :id="titleId">
      {{ title }}
    </h2><slot />
    <div class="action-row">
      <button
        class="button outline"
        :disabled="busy"
        @click="emit('close')"
      >
        返回
      </button><button
        class="button primary"
        :disabled="busy"
        @click="emit('confirm')"
      >
        {{ busy ? '正在提交…' : confirmLabel || '确认' }}
      </button>
    </div>
  </dialog>
</template>
