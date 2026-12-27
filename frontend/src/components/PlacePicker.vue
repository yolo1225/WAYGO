<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onDeactivated, onMounted, ref, useId, watch } from 'vue'
import { apiClient } from '../api/client'
import { apiError } from '../composables/useCollection'
import { amapEnabled, initializePlaces, searchAMap, type PlaceSuggestion } from '../services/places'
import PlaceMapDialog from './PlaceMapDialog.vue'
interface Place { placeId: string; name: string }
const props = defineProps<{ label: string; field: string; disabled?: boolean; compact?: boolean; optional?: boolean; placeholder?: string; maxlength?: number; mapPreview?: boolean }>()
const text = defineModel<string>({ required: true })
const placeId = defineModel<string>('placeId', { default: '' })
const id = `place-${useId()}`
const input = ref<HTMLInputElement>()
const container = ref<HTMLElement>()
const popupStyle = ref<{ top?: string; bottom?: string; maxHeight?: string }>({})
const localItems = ref<PlaceSuggestion[]>([]), externalItems = ref<PlaceSuggestion[]>([])
const items = computed(() => [...localItems.value, ...externalItems.value])
const selected = ref<PlaceSuggestion>(), mapOpen = ref(false), providerError = ref('')
const error = ref(''), loading = ref(false), next = ref<string | null>(null), searched = ref(false), expanded = ref(false), active = ref(-1)
const activeId = computed(() => expanded.value && active.value >= 0 && items.value[active.value] ? `${id}-${items.value[active.value]!.key}` : undefined)
let generation = 0, searchTerm = '', timer: ReturnType<typeof setTimeout> | undefined
function reset() { generation++; clearTimeout(timer); localItems.value = []; externalItems.value = []; next.value = null; active.value = -1; searched.value = false; loading.value = false; error.value = ''; providerError.value = '' }
watch(text, value => {
  reset()
  // Parent v-model props may arrive after choose() has recorded the selection.
  // Preserve that selection only while the displayed text still matches it.
  if (value !== selected.value?.name) { selected.value = undefined; mapOpen.value = false }
  if (!value.trim()) expanded.value = false
}, { flush: 'sync' })
watch(() => props.disabled, disabled => { if (disabled) { reset(); expanded.value = false; mapOpen.value = false } })
function schedule() {
  if (props.disabled || !text.value.trim()) { reset(); expanded.value = false; return }
  clearTimeout(timer); expanded.value = true
  updatePopup()
  timer = setTimeout(() => { void search() }, 250)
}
function updatePopup() {
  if (!expanded.value || !input.value || !container.value) return
  const field = input.value.getBoundingClientRect(), parent = container.value.getBoundingClientRect()
  const viewport = window.visualViewport
  const top = viewport?.offsetTop || 0, bottom = top + (viewport?.height || window.innerHeight)
  const below = bottom - field.bottom - 12, above = field.top - top - 12
  const flip = below < 180 && above > below
  popupStyle.value = {
    top: flip ? 'auto' : `${field.bottom - parent.top + 4}px`,
    bottom: flip ? `${parent.bottom - field.top + 4}px` : 'auto',
    maxHeight: `${Math.max(60, Math.min(320, flip ? above : below))}px`,
  }
}
function typed(event?: Event) {
  placeId.value = ''; selected.value = undefined; mapOpen.value = false
  if (!(event instanceof InputEvent) || !event.isComposing) schedule()
}
async function search(more = false) {
  if (props.disabled || !text.value.trim() || more && (loading.value || !next.value)) return
  const current = ++generation
  if (!more) searchTerm = text.value.trim()
  loading.value = true; error.value = ''
  const local = (async () => { try {
    const response = await apiClient.get<{ items: Place[]; nextCursor: string | null }>('/places', { params: { q: searchTerm || undefined, limit: 20, cursor: more ? next.value : undefined } })
    if (current !== generation) return
    const values: PlaceSuggestion[] = response.data.items.map(item => ({ ...item, key: `local-${item.placeId}`, source: 'local' }))
    localItems.value = more ? [...localItems.value, ...values] : values
    next.value = response.data.nextCursor; searched.value = true
  } catch (failure) { if (current === generation) error.value = apiError(failure) } })()
  const external = !more ? (async () => {
    try {
      await initializePlaces()
      if (current !== generation || !amapEnabled.value) return
      const values = await searchAMap(searchTerm)
      if (current === generation) externalItems.value = values
    } catch { if (current === generation) providerError.value = '高德地点联想暂不可用，仍可手动输入。' }
  })() : Promise.resolve()
  await Promise.allSettled([local, external])
  if (current === generation) { loading.value = false; searched.value = true }
}
function closeSuggestions() { reset(); expanded.value = false }
function choose(item: PlaceSuggestion) {
  text.value = item.name; placeId.value = item.placeId || ''
  selected.value = item.source === 'amap' ? item : undefined
  closeSuggestions(); input.value?.focus(); clearTimeout(timer); expanded.value = false
}
function useText() { placeId.value = ''; selected.value = undefined; closeSuggestions(); input.value?.focus(); clearTimeout(timer); expanded.value = false }
async function reselect() {
  mapOpen.value = false
  await nextTick()
  input.value?.focus(); schedule()
}
function keyboard(event: KeyboardEvent) {
  if (event.isComposing) return
  if (event.key === 'Escape') { if (expanded.value) event.preventDefault(); closeSuggestions(); return }
  if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
    event.preventDefault(); expanded.value = true
    if (!items.value.length) { schedule(); return }
    active.value = active.value < 0 ? (event.key === 'ArrowDown' ? 0 : items.value.length - 1) : (active.value + (event.key === 'ArrowDown' ? 1 : -1) + items.value.length) % items.value.length
    document.getElementById(activeId.value || '')?.scrollIntoView({ block: 'nearest' })
  }
  if (event.key === 'Enter' && expanded.value && items.value[active.value]) { event.preventDefault(); choose(items.value[active.value]!) }
}
function focusOut(event: FocusEvent) {
  if (!(event.currentTarget as HTMLElement).contains(event.relatedTarget as Node | null)) closeSuggestions()
}
onDeactivated(() => { closeSuggestions(); selected.value = undefined; mapOpen.value = false })
onMounted(() => {
  void initializePlaces().catch(() => {})
  window.addEventListener('resize', updatePopup)
  window.addEventListener('scroll', updatePopup, true)
  window.visualViewport?.addEventListener('resize', updatePopup)
  window.visualViewport?.addEventListener('scroll', updatePopup)
})
onBeforeUnmount(() => {
  generation++; clearTimeout(timer)
  window.removeEventListener('resize', updatePopup)
  window.removeEventListener('scroll', updatePopup, true)
  window.visualViewport?.removeEventListener('resize', updatePopup)
  window.visualViewport?.removeEventListener('scroll', updatePopup)
})
</script>

<template>
  <div
    ref="container"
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
      v-if="selected"
      class="selected-place"
    >
      <small>{{ [selected.district, selected.address].filter(Boolean).join(' · ') }} · 高德地图</small>
      <button
        v-if="mapPreview && selected.position"
        type="button"
        class="text-button"
        :aria-label="`查看地图：${label}`"
        @click="mapOpen = true"
      >
        查看地图
      </button>
    </div>
    <div
      v-show="expanded && (loading || searched || error || items.length)"
      class="place-suggestions"
      :style="popupStyle"
    >
      <ul
        :id="`${id}-list`"
        role="listbox"
        :aria-label="`${label}建议`"
        :aria-busy="loading"
      >
        <li
          v-for="(place, index) in items"
          :id="`${id}-${place.key}`"
          :key="place.key"
          role="option"
          :aria-selected="index === active"
          @pointerdown.prevent
          @click="choose(place)"
        >
          <b>{{ place.name }}</b>
          <small v-if="place.source === 'amap'">{{ [place.district, place.address].filter(Boolean).join(' · ') }} · 高德地图</small>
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
      <p
        v-if="providerError"
        role="status"
      >
        {{ providerError }}
      </p>
      <button
        v-if="text.trim()"
        type="button"
        class="text-button"
        @pointerdown.prevent
        @click="useText"
      >
        直接使用「{{ text.trim() }}」
      </button>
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
  <PlaceMapDialog
    :open="mapOpen"
    :place="selected"
    :label="label"
    @close="mapOpen = false"
    @reselect="reselect"
  />
</template>

<style scoped>
.place-picker { position: relative; display: grid; gap: 8px; align-content: start; min-width: 0; }
.place-picker small { color: var(--waygo-muted); overflow-wrap: anywhere; }
.place-suggestions { position: absolute; z-index: 12; inset-inline: 0; top: 100%; max-height: min(320px, 45dvh); overflow: auto; margin-top: 4px; padding: 6px; border: 1px solid var(--waygo-outline); border-radius: 10px; background: var(--waygo-surface); box-shadow: 0 8px 24px #20252b18; }
.place-suggestions ul { margin: 0; padding: 0; list-style: none; }
.place-suggestions li { min-height: 44px; padding: 10px 12px; border-radius: 6px; cursor: pointer; overflow-wrap: anywhere; font-size: 15px; font-weight: 500; }
.place-suggestions li:hover, .place-suggestions li[aria-selected=true] { background: var(--waygo-primary-container); color: var(--waygo-primary-deep); }
.place-suggestions li small { display: block; margin-top: 4px; font-size: 12px; }
.place-suggestions li b { font-weight: 500; }
.selected-place { display: flex; align-items: center; flex-wrap: wrap; gap: 4px 12px; }
.selected-place small { font-size: 12px; }
.place-suggestions p { margin: 4px 8px; color: var(--waygo-muted); font-size: 13px; font-weight: 400; }
.place-picker-compact { display: block; }
</style>
