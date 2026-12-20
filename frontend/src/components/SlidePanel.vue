<script setup lang="ts">
import { onBeforeUnmount, ref, watch } from 'vue'

const props = defineProps<{ open: boolean; title: string; fullScreen?: boolean }>()
const emit = defineEmits<{ close: [] }>()
const dialog = ref<HTMLDialogElement>()
const titleId = `panel-${globalThis.crypto.randomUUID()}`
let previousFocus: HTMLElement | null = null
let previousOverflow = ''

function restore() { document.body.style.overflow = previousOverflow; previousFocus?.focus() }
watch(() => props.open, open => {
  if (open) { previousFocus = document.activeElement as HTMLElement; previousOverflow = document.body.style.overflow; document.body.style.overflow = 'hidden'; dialog.value?.showModal() }
  else if (dialog.value?.open) { dialog.value.close(); restore() }
}, { flush: 'post' })
onBeforeUnmount(() => { if (dialog.value?.open) { dialog.value.close(); restore() } })
</script>

<template>
  <Teleport to="body">
    <dialog
      ref="dialog"
      class="slide-panel"
      :class="{ 'full-screen-panel': fullScreen }"
      :aria-labelledby="titleId"
      @cancel.prevent="emit('close')"
      @click="event => { if (event.target === dialog) emit('close') }"
    >
      <header class="panel-head">
        <h2 :id="titleId">
          {{ title }}
        </h2><button
          class="icon-button"
          type="button"
          aria-label="关闭面板"
          @click="emit('close')"
        >
          <van-icon
            name="cross"
            aria-hidden="true"
          />
        </button>
      </header>
      <div class="panel-body">
        <slot />
      </div><footer
        v-if="$slots.footer"
        class="panel-footer"
      >
        <slot name="footer" />
      </footer>
    </dialog>
  </Teleport>
</template>
