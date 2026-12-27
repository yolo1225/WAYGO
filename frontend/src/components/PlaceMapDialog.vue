<script setup lang="ts">
import { nextTick, onBeforeUnmount, ref, useId, watch } from 'vue'
import { mountPlaceMap, type PlaceSuggestion } from '../services/places'
const props = defineProps<{ open: boolean; place?: PlaceSuggestion; label: string }>()
const emit = defineEmits<{ close: []; reselect: [] }>()
const dialog = ref<HTMLDialogElement>(), canvas = ref<HTMLElement>()
const titleId = useId(), loading = ref(false), failed = ref(false)
let controller: AbortController | undefined, previousFocus: HTMLElement | null = null
async function render() {
  controller?.abort()
  const current = new AbortController()
  controller = current
  loading.value = true; failed.value = false
  await nextTick()
  if (!props.open || !props.place?.position || !canvas.value) { loading.value = false; return }
  try { await mountPlaceMap(canvas.value, props.place.position, current.signal) }
  catch { if (!current.signal.aborted) failed.value = true }
  finally { if (!current.signal.aborted) loading.value = false }
}
watch(() => props.open, open => {
  if (open) {
    previousFocus = document.activeElement as HTMLElement
    dialog.value?.showModal()
    void render()
  } else {
    controller?.abort(); dialog.value?.close(); previousFocus?.focus()
  }
}, { flush: 'post' })
watch(() => props.place, () => { if (props.open) void render() })
onBeforeUnmount(() => { controller?.abort(); dialog.value?.close() })
</script>

<template>
  <Teleport to="body">
    <dialog
      ref="dialog"
      class="place-map-dialog"
      :aria-labelledby="titleId"
      @cancel.prevent="emit('close')"
    >
      <header>
        <h2 :id="titleId">
          确认{{ label }}位置
        </h2>
        <button
          type="button"
          class="icon-button"
          aria-label="关闭地图"
          autofocus
          @click="emit('close')"
        >
          ×
        </button>
      </header>
      <div class="place-map-content">
        <b>{{ place?.name }}</b>
        <p>{{ [place?.district, place?.address].filter(Boolean).join(' · ') }}</p>
        <div
          ref="canvas"
          class="place-map-canvas"
          :aria-busy="loading"
        />
        <p v-if="loading">
          正在加载地图…
        </p>
        <p
          v-if="failed"
          role="status"
        >
          地图暂不可用，已选地点仍保留。<button
            type="button"
            class="text-button"
            @click="render"
          >
            重试
          </button>
        </p>
        <small>地图由高德地图提供，具体集合位置请核对行程备注。</small>
      </div>
      <footer class="action-row">
        <button
          type="button"
          class="button outline"
          @click="emit('reselect')"
        >
          重新选择
        </button>
        <button
          type="button"
          class="button primary"
          @click="emit('close')"
        >
          看好了
        </button>
      </footer>
    </dialog>
  </Teleport>
</template>

<style scoped>
.place-map-dialog { width: min(640px, calc(100vw - 32px)); max-width: none; max-height: 90dvh; padding: 0; border: 1px solid var(--waygo-outline); border-radius: 14px; color: var(--waygo-ink); background: var(--waygo-surface); }
.place-map-dialog::backdrop { background: #20252b7a; }
header { display: flex; align-items: center; justify-content: space-between; gap: 12px; padding: 16px 20px; border-bottom: 1px solid var(--waygo-outline); }
h2 { margin: 0; font-size: 20px; }
.place-map-content { padding: 20px; overflow-wrap: anywhere; }
.place-map-content p, small { color: var(--waygo-muted); }
.place-map-canvas { height: min(360px, 42dvh); width: 100%; margin-block: 12px; background: var(--waygo-surface-soft); }
footer { justify-content: flex-end; margin: 0; padding: 16px 20px calc(16px + env(safe-area-inset-bottom)); border-top: 1px solid var(--waygo-outline); }
@media (width < 640px) { .place-map-dialog { position: fixed; inset: auto 0 0; width: 100%; margin: 0; border-radius: 16px 16px 0 0; } }
</style>
