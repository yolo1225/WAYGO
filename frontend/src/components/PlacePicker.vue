<script setup lang="ts">
import { ref, watch } from 'vue'
import { apiClient } from '../api/client'
import { apiError } from '../composables/useCollection'
interface Place { placeId: string; name: string }
const props = defineProps<{ label: string; field: string; disabled?: boolean }>()
const text = defineModel<string>({ required: true })
const placeId = defineModel<string>('placeId', { default: '' })
const items = ref<Place[]>([]), error = ref(''), loading = ref(false), next = ref<string | null>(null), searched = ref(false)
let generation = 0, searchTerm = ''
watch(text, () => { generation++; items.value = []; next.value = null; searched.value = false; loading.value = false; error.value = '' })
function typed() { placeId.value = '' }
async function search(more = false) {
  const current = ++generation
  if (!more) searchTerm = text.value
  loading.value = true; error.value = ''
  try {
    const response = await apiClient.get<{ items: Place[]; nextCursor: string | null }>('/places', { params: { q: searchTerm || undefined, limit: 20, cursor: more ? next.value : undefined } })
    if (current !== generation) return
    items.value = more ? [...items.value, ...response.data.items] : response.data.items; next.value = response.data.nextCursor; searched.value = true
  } catch (failure) { if (current === generation) error.value = apiError(failure) }
  finally { if (current === generation) loading.value = false }
}
function choose(event: Event) {
  const id = (event.target as HTMLSelectElement).value
  const item = items.value.find(item => item.placeId === id)
  if (!id) placeId.value = ''
  if (item) { text.value = item.name; placeId.value = item.placeId }
}
</script>

<template>
  <div class="place-picker">
    <label :for="`${props.field}-text`">{{ label }}<input
      :id="`${props.field}-text`"
      v-model="text"
      :name="props.field"
      required
      maxlength="240"
      :disabled="disabled"
      :aria-describedby="`${props.field}-help`"
      @input="typed"
    ></label>
    <small :id="`${props.field}-help`">{{ placeId ? `已选地点 #${placeId}；修改文字可改用自定义地点。` : '可直接输入自定义地点，或查找地点库。' }}</small>
    <button
      class="button outline"
      type="button"
      :disabled="loading || disabled"
      @click="search()"
    >
      {{ loading ? '正在查找…' : `查找${label}地点库` }}
    </button>
    <p
      v-if="error"
      role="alert"
      class="form-error"
    >
      {{ error }}
    </p>
    <div
      v-if="items.length"
      class="select-field"
    >
      <label
        :for="`${props.field}-choice`"
      >选择{{ label }}</label><select
        :id="`${props.field}-choice`"
        :value="placeId"
        :disabled="disabled"
        @change="choose"
      >
        <option value="">
          请选择地点
        </option><option
          v-for="place in items"
          :key="place.placeId"
          :value="place.placeId"
        >
          {{ place.name }}
        </option>
      </select>
    </div>
    <p
      v-if="searched && !items.length"
      role="status"
    >
      无匹配地点，可以继续使用自定义文字。
    </p>
    <button
      v-if="next"
      class="button outline"
      type="button"
      :disabled="loading || disabled"
      @click="search(true)"
    >
      加载更多{{ label }}地点
    </button>
  </div>
</template>

<style scoped>
.select-field { display: grid; gap: 8px; flex: 1 1 140px; min-width: 0; }
.place-picker { display: grid; gap: 8px; align-content: start; min-width: 0; }
.place-picker small { color: var(--waygo-muted); overflow-wrap: anywhere; }
.place-picker .button { justify-self: start; }
.place-picker p { margin: 0; }
</style>
