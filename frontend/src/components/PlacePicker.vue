<script setup lang="ts">
import { computed, onBeforeUnmount, ref, useId, watch } from 'vue'
import { apiClient } from '../api/client'
import { apiError } from '../composables/useCollection'
interface Place { placeId: string; name: string }
const props = defineProps<{ label: string; field: string; disabled?: boolean; compact?: boolean; optional?: boolean; placeholder?: string; maxlength?: number }>()
const text = defineModel<string>({ required: true })
const placeId = defineModel<string>('placeId', { default: '' })
const id = `place-${useId()}`
const input = ref<HTMLInputElement>()
const items = ref<Place[]>([]), error = ref(''), loading = ref(false), next = ref<string | null>(null), searched = ref(false), expanded = ref(false), active = ref(-1)
const activeId = computed(() => expanded.value && active.value >= 0 && items.value[active.value] ? `${id}-${items.value[active.value]!.placeId}` : undefined)
let generation = 0, searchTerm = '', timer: ReturnType<typeof setTimeout> | undefined
function reset() { generation++; clearTimeout(timer); items.value = []; next.value = null; active.value = -1; searched.value = false; loading.value = false; error.value = '' }
watch(text, reset, { flush: 'sync' })
watch(() => props.disabled, disabled => { if (disabled) { reset(); expanded.value = false } })
function schedule() {
  if (props.disabled) return
  clearTimeout(timer); expanded.value = true
  timer = setTimeout(() => { void search() }, 250)
}
function typed(event?: Event) { placeId.value = ''; if (!(event instanceof InputEvent) || !event.isComposing) schedule() }
async function search(more = false) {
  if (props.disabled || more && (loading.value || !next.value)) return
  const current = ++generation
  if (!more) searchTerm = text.value.trim()
  loading.value = true; error.value = ''
  try {
    const response = await apiClient.get<{ items: Place[]; nextCursor: string | null }>('/places', { params: { q: searchTerm || undefined, limit: 20, cursor: more ? next.value : undefined } })
    if (current !== generation) return
    items.value = more ? [...items.value, ...response.data.items] : response.data.items
    next.value = response.data.nextCursor; searched.value = true
  } catch (failure) { if (current === generation) error.value = apiError(failure) }
  finally { if (current === generation) loading.value = false }
}
function choose(item: Place) {
  text.value = item.name; placeId.value = item.placeId
  expanded.value = false; active.value = -1; clearTimeout(timer); input.value?.focus()
}
function keyboard(event: KeyboardEvent) {
  if (event.isComposing) return
  if (event.key === 'Escape') { if (expanded.value) event.preventDefault(); expanded.value = false; clearTimeout(timer); return }
  if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
    event.preventDefault(); expanded.value = true
    if (!items.value.length) { schedule(); return }
    active.value = active.value < 0 ? (event.key === 'ArrowDown' ? 0 : items.value.length - 1) : (active.value + (event.key === 'ArrowDown' ? 1 : -1) + items.value.length) % items.value.length
    document.getElementById(activeId.value || '')?.scrollIntoView({ block: 'nearest' })
  }
  if (event.key === 'Enter' && expanded.value && items.value[active.value]) { event.preventDefault(); choose(items.value[active.value]!) }
}
function focusOut(event: FocusEvent) {
  if (!(event.currentTarget as HTMLElement).contains(event.relatedTarget as Node | null)) { expanded.value = false; active.value = -1; clearTimeout(timer) }
}
onBeforeUnmount(() => { generation++; clearTimeout(timer) })
</script>

<template>
  <div
    class="place-picker"
    :class="{ 'place-picker-compact': compact }"
    @focusout="focusOut"
  >
    <label
      v-if="!compact"
      :for="id"
    >{{ label }}</label>
    <input
      :id="id"
      ref="input"
      v-model="text"
      :name="field"
      :required="!optional"
      :maxlength="maxlength || 240"
      :disabled="disabled"
      :placeholder="placeholder"
      :aria-label="label"
      :aria-describedby="compact ? undefined : `${id}-help`"
      role="combobox"
      autocomplete="off"
      aria-autocomplete="list"
      :aria-expanded="expanded"
      :aria-controls="`${id}-list`"
      :aria-activedescendant="activeId"
      @input="typed"
      @focus="schedule"
      @keydown="keyboard"
      @compositionend="typed"
    >
    <small
      v-if="!compact"
      :id="`${id}-help`"
    >{{ placeId ? '已选地点；修改文字可使用自定义地点。' : '输入即联想，也可以直接填写自定义地点。' }}</small>
    <div
      v-show="expanded && (loading || searched || error || items.length)"
      class="place-suggestions"
    >
      <ul
        :id="`${id}-list`"
        role="listbox"
        :aria-label="`${label}建议`"
        :aria-busy="loading"
      >
        <li
          v-for="(place, index) in items"
          :id="`${id}-${place.placeId}`"
          :key="place.placeId"
          role="option"
          :aria-selected="index === active"
          @pointerdown.prevent
          @click="choose(place)"
        >
          {{ place.name }}
        </li>
      </ul>
      <p v-if="loading">
        正在查找地点…
      </p>
      <p
        v-else-if="error"
        role="alert"
      >
        {{ error }} <button
          type="button"
          class="text-button"
          @click="search()"
        >
          重试
        </button>
      </p>
      <p v-else-if="searched && !items.length">
        无匹配地点，可使用当前文字。
      </p>
      <button
        v-if="next"
        type="button"
        class="text-button"
        :disabled="loading"
        @click="search(true)"
      >
        加载更多{{ label }}地点
      </button>
    </div>
  </div>
</template>

<style scoped>
.place-picker { position: relative; display: grid; gap: 8px; align-content: start; min-width: 0; }
.place-picker small { color: var(--waygo-muted); overflow-wrap: anywhere; }
.place-suggestions { position: absolute; z-index: 12; inset-inline: 0; top: 100%; max-height: min(320px, 45dvh); overflow: auto; margin-top: 4px; padding: 6px; border: 1px solid var(--waygo-outline); border-radius: 10px; background: var(--waygo-surface); box-shadow: 0 8px 24px #20252b18; }
.place-suggestions ul { margin: 0; padding: 0; list-style: none; }
.place-suggestions li { min-height: 44px; padding: 10px 12px; border-radius: 6px; cursor: pointer; overflow-wrap: anywhere; font-size: 15px; font-weight: 500; }
.place-suggestions li:hover, .place-suggestions li[aria-selected=true] { background: var(--waygo-primary-container); color: var(--waygo-primary-deep); }
.place-suggestions p { margin: 4px 8px; color: var(--waygo-muted); font-size: 13px; font-weight: 400; }
.place-picker-compact { display: block; }
</style>
