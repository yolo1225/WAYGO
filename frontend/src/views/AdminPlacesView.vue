<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue'
import { apiClient } from '../api/client'
import { apiError, useCollection } from '../composables/useCollection'
import { useSessionStore } from '../stores/session'
import FeedbackState from '../components/FeedbackState.vue'

interface Place { placeId: string; name: string; enabled: boolean }
const session = useSessionStore()
const allowed = computed(() => session.profile?.permissions?.includes('PLACE_MANAGE') ?? false)
const query = ref(''), enabledFilter = ref(''), filters = ref('')
const selected = ref<Place | null>(null), name = ref(''), enabled = ref(true), editing = ref(false)
const busy = ref(false), error = ref(''), notice = ref(''), invalid = ref(false)
const nameInput = ref<HTMLInputElement | null>(null)
const list = useCollection<Place>(() => allowed.value ? `/admin/places?limit=20&${filters.value}` : '')
let generation = 0, actionSnapshot = '', actionKey = ''
function clear() { generation++; selected.value = null; name.value = ''; enabled.value = true; editing.value = false; invalid.value = false; error.value = ''; notice.value = '' }
watch(() => `${session.profile?.userId}:${allowed.value}`, clear)
async function refresh() { clear(); try { await session.refresh(); await list.load() } catch (failure) { error.value = apiError(failure) } }
function filter() { const params = new URLSearchParams(); if (query.value.trim()) params.set('q', query.value.trim()); if (enabledFilter.value) params.set('enabled', enabledFilter.value); clear(); filters.value = params.toString(); void list.load() }
async function edit(place: Place | null) { clear(); selected.value = place; name.value = place?.name ?? ''; enabled.value = place?.enabled ?? true; editing.value = true; await nextTick(); nameInput.value?.focus(); nameInput.value?.scrollIntoView({ block: 'center' }) }
async function save() {
  if (busy.value) return
  const normalized = name.value.replace(/[\s\p{Z}]+/gu, ' ').trim()
  if (!normalized || Array.from(normalized).length > 120) { invalid.value = true; error.value = '请填写 1–120 字的地点名称。'; nameInput.value?.focus(); return }
  const id = selected.value?.placeId, current = generation
  const payload = id ? { name: normalized, enabled: enabled.value } : { name: normalized }
  const snapshot = JSON.stringify({ id, payload })
  if (snapshot !== actionSnapshot || !actionKey) { actionSnapshot = snapshot; actionKey = crypto.randomUUID() }
  busy.value = true; error.value = ''; notice.value = ''
  try {
    const config = { headers: { 'Idempotency-Key': actionKey } }
    if (id) await apiClient.patch(`/admin/places/${id}`, payload, config)
    else await apiClient.post('/admin/places', payload, config)
    actionKey = ''
    if (current === generation) { clear(); notice.value = '地点已保存。已发布行程保持原地点快照。'; await list.load() }
  } catch (failure) { if (current === generation) error.value = apiError(failure); await session.refresh().catch(() => {}) }
  finally { busy.value = false }
}
</script>

<template>
  <section class="page places-admin">
    <header class="content-head">
      <h1>地点维护</h1><button
        class="button outline"
        :disabled="busy"
        @click="refresh"
      >
        刷新权限与地点
      </button>
    </header>
    <p
      v-if="error && !invalid"
      role="alert"
      class="form-error"
    >
      {{ error }}
    </p>
    <p
      v-if="notice"
      role="status"
      class="success"
    >
      {{ notice }}
    </p>
    <FeedbackState
      v-if="!allowed"
      title="没有地点管理权限"
      description="当前账号无法维护可选地点。"
    />
    <template v-else>
      <search>
        <form
          class="surface place-filters"
          aria-label="地点筛选"
          @submit.prevent="filter"
        >
          <label for="place-query">地点名称<input
            id="place-query"
            v-model="query"
            name="q"
            type="search"
          ></label>
          <div class="select-field">
            <label for="place-enabled-filter">启用状态</label><select
              id="place-enabled-filter"
              v-model="enabledFilter"
              name="enabled"
            >
              <option value="">
                全部地点
              </option><option value="true">
                启用
              </option><option value="false">
                停用
              </option>
            </select>
          </div>
          <button
            class="button primary"
            type="submit"
            :disabled="busy"
          >
            筛选
          </button><button
            class="button outline"
            type="button"
            :disabled="busy"
            @click="edit(null)"
          >
            新建地点
          </button>
        </form>
      </search>
      <div
        class="places-grid"
        :class="{ editing }"
      >
        <section
          aria-label="地点列表"
          :aria-busy="list.loading.value"
        >
          <p
            v-if="list.loading.value"
            role="status"
          >
            {{ list.items.value.length ? '正在更新地点…' : '正在读取地点…' }}
          </p>
          <p
            v-if="list.error.value"
            role="alert"
          >
            {{ list.error.value }} <button
              class="button outline"
              @click="list.load()"
            >
              重试读取
            </button>
          </p>
          <p v-if="list.initialized.value && !list.loading.value && !list.error.value && !list.items.value.length">
            没有符合条件的地点。
          </p>
          <ul class="places-list">
            <li
              v-for="place in list.items.value"
              :key="place.placeId"
              class="surface place-row"
              :class="{ selected: selected?.placeId === place.placeId }"
            >
              <div><strong>{{ place.name }}</strong><p>#{{ place.placeId }} · {{ place.enabled ? '启用' : '停用' }}</p></div><button
                class="button outline"
                :disabled="busy"
                @click="edit(place)"
              >
                编辑地点 #{{ place.placeId }}
              </button>
            </li>
          </ul>
          <button
            v-if="list.nextCursor.value"
            class="button outline"
            :disabled="list.loading.value || busy"
            @click="list.load(true)"
          >
            加载更多
          </button>
        </section>
        <section
          v-if="editing"
          class="surface place-editor"
        >
          <h2>{{ selected ? `编辑地点 #${selected.placeId}` : '新建地点' }}</h2>
          <form
            aria-label="保存地点"
            @submit.prevent="save"
          >
            <label for="place-name">地点名称（必填）<input
              id="place-name"
              ref="nameInput"
              v-model="name"
              name="name"
              required
              :disabled="busy"
              :aria-invalid="invalid || undefined"
              :aria-describedby="invalid ? 'place-help place-name-error' : 'place-help'"
              @input="invalid = false; error = ''"
            ></label>
            <p
              v-if="invalid"
              id="place-name-error"
              role="alert"
              class="form-error"
            >
              {{ error }}
            </p><small id="place-help">1–120 字；停用地点的名称仍保留，不可重复创建。</small>
            <div
              v-if="selected"
              class="place-checkbox"
            >
              <input
                id="place-enabled"
                v-model="enabled"
                name="enabled"
                type="checkbox"
                :disabled="busy"
              ><label for="place-enabled">允许在新行程中选择</label>
            </div>
            <p>改名不改写已发布行程。停用后，未发布草稿需要重新选择地点。</p>
            <div class="action-row">
              <button
                class="button primary"
                :disabled="busy"
              >
                {{ busy ? '正在保存…' : '保存地点' }}
              </button><button
                class="button outline"
                type="button"
                :disabled="busy"
                @click="clear"
              >
                放弃编辑
              </button>
            </div>
          </form>
        </section>
      </div>
    </template>
  </section>
</template>

<style scoped>
.select-field { display: grid; gap: 8px; flex: 1 1 140px; min-width: 0; }
.place-filters { display: flex; flex-wrap: wrap; gap: 16px; align-items: end; }
.place-filters label { flex: 1 1 180px; }
.places-grid { display: grid; gap: 20px; margin-block-start: 20px; align-items: start; }
.places-grid.editing { grid-template-columns: minmax(0, 1fr) minmax(0, 1fr); }
.places-list { list-style: none; padding: 0; margin: 0; display: grid; gap: 12px; }
.place-row { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 16px; overflow-wrap: anywhere; }
.place-row > div { min-width: 0; flex: 1 1 180px; }
.place-row p { margin-block: 8px 0; }
.place-row.selected { border-color: var(--waygo-primary); box-shadow: inset 3px 0 var(--waygo-primary); }
.place-editor { min-width: 0; overflow-wrap: anywhere; }
.place-editor form { display: grid; gap: 16px; }
.place-checkbox { display: flex; gap: 12px; align-items: center; }
.place-checkbox input { width: 20px; min-height: 24px; flex: 0 0 20px; }
input[aria-invalid="true"] { border-color: var(--waygo-error); }
@media(max-width: 767px) { .places-grid.editing { grid-template-columns: minmax(0, 1fr); } }
@media(max-width: 599px) { .place-row { flex-direction: column; align-items: stretch; } .place-row > div { flex-basis: auto; } .place-row > .button { align-self: flex-start; } }
</style>
