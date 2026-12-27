<script setup lang="ts">
import { useToast } from '../composables/useToast'
import { computed, onBeforeUnmount, reactive, ref, watch } from 'vue'
import { onBeforeRouteLeave, useRoute, useRouter } from 'vue-router'
import { apiClient } from '../api/client'
import { apiError } from '../composables/useCollection'
import { useSessionStore } from '../stores/session'
import ConfirmDialog from '../components/ConfirmDialog.vue'
import FeedbackState from '../components/FeedbackState.vue'
import SlidePanel from '../components/SlidePanel.vue'
import PlacePicker from '../components/PlacePicker.vue'
const route = useRoute(), router = useRouter()
const session = useSessionStore()
const form = reactive({ origin: '', destination: '', timeMode: 'WINDOW', departureStart: '', departureEnd: '', arrivalDeadline: '', travelMode: 'TAXI', desiredCompanions: 2, passengerSeats: 2, notes: '', costNotes: '' })
const placeIds = reactive({ origin: '', destination: '' })
const editing = computed(() => !!route.params.id)
const loading = ref(false), busy = ref(false), error = ref(''), status = ref(''), confirming = ref(false), locked = ref(false), loadFailed = ref(false)
const draftId = ref(''), version = ref('')
const savedForm = ref('')
const previewOpen = ref(false)
const leavePrompt = ref(false)
const leaveTarget = ref('')
let resolveLeave: ((allow: boolean) => void) | undefined
const isDirty = computed(() => savedForm.value !== '' && JSON.stringify(fields()) !== savedForm.value)
let key = '', snapshot = '', generation = 0, savedDraftFields = '', allowLeave = false
function fields() { return { origin: placeIds.origin ? { placeId: placeIds.origin } : { text: form.origin.trim() }, destination: placeIds.destination ? { placeId: placeIds.destination } : { text: form.destination.trim() }, timeMode: form.timeMode, departureStart: form.departureStart ? form.departureStart + ':00+08:00' : null, departureEnd: (form.timeMode === 'EXACT' ? form.departureStart : form.departureEnd) ? (form.timeMode === 'EXACT' ? form.departureStart : form.departureEnd) + ':00+08:00' : null, arrivalDeadline: form.timeMode === 'ARRIVE_BY' && form.arrivalDeadline ? form.arrivalDeadline + ':00+08:00' : null, travelMode: form.travelMode, desiredCompanions: form.desiredCompanions, passengerSeats: form.travelMode === 'HAS_CAR' ? form.passengerSeats : null, notes: form.notes, costNotes: form.costNotes } }
function local(value: unknown) { return typeof value === 'string' ? new Date(new Date(value).getTime() + 8 * 3600000).toISOString().slice(0, 16) : '' }
async function initialize() {
  const current = ++generation
  loading.value = true; error.value = ''; status.value = ''; loadFailed.value = false; locked.value = false; draftId.value = String(route.query.draftId || ''); version.value = ''
  placeIds.origin = ''; placeIds.destination = ''
  Object.assign(form, { origin: '', destination: '', timeMode: 'WINDOW', departureStart: '', departureEnd: '', arrivalDeadline: '', travelMode: 'TAXI', desiredCompanions: 2, passengerSeats: 2, notes: '', costNotes: '' })
  try {
    if (editing.value || draftId.value) {
      const { data } = await apiClient.get(editing.value ? `/trips/${encodeURIComponent(String(route.params.id))}` : `/trip-drafts/${encodeURIComponent(draftId.value)}`)
      if (current !== generation) return
      const values = editing.value ? data : data.fields
      version.value = data.version; locked.value = editing.value && data.confirmedCount > 0
      placeIds.origin = values.origin?.placeId || ''; placeIds.destination = values.destination?.placeId || ''
      Object.assign(form, { ...values, origin: values.origin?.text || (placeIds.origin ? `地点 #${placeIds.origin}` : ''), destination: values.destination?.text || (placeIds.destination ? `地点 #${placeIds.destination}` : ''), departureStart: local(values.departureStart), departureEnd: local(values.departureEnd), arrivalDeadline: local(values.arrivalDeadline), notes: values.notes || '', costNotes: values.costNotes || '' })
      savedDraftFields = JSON.stringify(fields())
    }
  } catch (reason) { if (current === generation) { error.value = apiError(reason, true); loadFailed.value = true } }
  finally { if (current === generation) { savedForm.value = JSON.stringify(fields()); loading.value = false } }
}
watch(() => route.fullPath, initialize, { immediate: true })
function beforeUnload(event: BeforeUnloadEvent) {
  if (isDirty.value && !allowLeave) { event.preventDefault(); event.returnValue = '' }
}
window.addEventListener('beforeunload', beforeUnload)
onBeforeUnmount(() => { window.removeEventListener('beforeunload', beforeUnload); resolveLeave?.(false) })
onBeforeRouteLeave(async to => {
  if (!isDirty.value || allowLeave || (!session.account && to.path === '/login')) return true
  leaveTarget.value = to.fullPath
  leavePrompt.value = true
  const allowed = await new Promise<boolean>(resolve => { resolveLeave = resolve })
  leavePrompt.value = false
  resolveLeave = undefined
  if (!allowed) return false
  return to.fullPath
})
async function saveAndLeave() {
  if (!resolveLeave) return
  if (!editing.value) {
    await saveDraft()
    if (error.value) return
  }
  allowLeave = true
  resolveLeave(true)
}
function discardAndLeave() { allowLeave = true; resolveLeave?.(true) }
function stayOnForm() { resolveLeave?.(false) }

async function saveDraft() {
  if (busy.value || loadFailed.value) return
  status.value = ''; busy.value = true; error.value = ''; status.value = ''
  try {
    const response = draftId.value ? await apiClient.patch(`/trip-drafts/${encodeURIComponent(draftId.value)}`, { version: version.value, fields: fields() }) : await apiClient.post('/trip-drafts', { fields: fields() })
    draftId.value = response.data.draftId; version.value = response.data.version; savedDraftFields = JSON.stringify(fields()); savedForm.value = JSON.stringify(fields()); status.value = '草稿已保存，可在我的行程中恢复。'
  } catch (reason) { error.value = apiError(reason, true) }
  finally { busy.value = false }
}
function validate() {
  error.value = ''; status.value = ''
  if (!form.origin.trim() || !form.destination.trim() || !form.departureStart || form.timeMode !== 'EXACT' && !form.departureEnd) { error.value = '请补全起终点和出发时间。'; return }
  if (form.timeMode !== 'EXACT' && form.departureEnd <= form.departureStart) { error.value = '最晚出发时间必须晚于最早出发时间。'; return }
  if (form.timeMode === 'ARRIVE_BY' && (!form.arrivalDeadline || form.arrivalDeadline < form.departureEnd)) { error.value = '最晚到达时间不能早于最晚出发时间。'; return }
  confirming.value = true
}
async function publish() {
  if (busy.value) return
  status.value = ''; busy.value = true; error.value = ''
  const payload = editing.value ? { version: version.value, ...(locked.value ? { notes: form.notes, costNotes: form.costNotes } : fields()) } : fields()
  const body = JSON.stringify(payload)
  try {
    if (body !== snapshot || !key) {
      const bytes = crypto.getRandomValues(new Uint8Array(16))
      key = Array.from(bytes, byte => byte.toString(16).padStart(2, '0')).join('')
      snapshot = body
    }
    const options = { headers: { 'Idempotency-Key': key } }
    if (!editing.value && draftId.value && savedDraftFields !== JSON.stringify(fields())) {
      const saved = await apiClient.patch('/trip-drafts/' + encodeURIComponent(draftId.value), { version: version.value, fields: fields() })
      version.value = saved.data.version; savedDraftFields = JSON.stringify(fields())
    }
    const response = editing.value ? await apiClient.patch(`/trips/${encodeURIComponent(String(route.params.id))}`, payload, options) : draftId.value ? await apiClient.post('/trip-drafts/' + encodeURIComponent(draftId.value) + '/publish', {version: version.value}, options) : await apiClient.post('/trips', payload, options)
    confirming.value = false
    savedForm.value = JSON.stringify(fields()); allowLeave = true
    await router.push(`/trips/${response.data.tripId || route.params.id}`)
  } catch (reason) { error.value = apiError(reason, true) }
  finally { busy.value = false }
}
const toast = useToast()
watch(status, value => { if (value) toast.success(value) })
</script>
<template>
  <section class="page publish-page">
    <header class="task-heading">
      <RouterLink
        class="task-back"
        to="/my-trips"
      >
        <van-icon
          name="arrow-left"
          aria-hidden="true"
        />我的行程
      </RouterLink><span>{{ editing ? '编辑行程' : '发布行程' }}</span><button
        v-if="!editing"
        class="text-button"
        type="button"
        :disabled="busy"
        @click="saveDraft"
      >
        保存草稿
      </button>
    </header>
    <RouterLink
      class="back"
      to="/my-trips"
    >
      ← 返回我的行程
    </RouterLink><header class="content-head">
      <div>
        <p class="eyebrow">
          PLAN YOUR WAY
        </p><h1>{{ editing ? '编辑行程' : '发布行程' }}</h1><p class="muted">
          写清路线和时间，让同路的人更容易找到你
        </p>
      </div>
    </header><FeedbackState
      v-if="loading || loadFailed"
      :loading="loading"
      :error="error"
      @retry="initialize"
    /><div
      v-else
      class="publish-grid"
    >
      <form
        class="form-stack"
        novalidate
        @submit.prevent="validate"
      >
        <article class="surface">
          <div class="form-title">
            <span>01</span><div><h2>路线与时间</h2><small>时间均为北京时间</small></div>
          </div><p
            v-if="locked"
            class="notice"
          >
            已有确认成员，仅可修改补充说明和费用说明。
          </p><fieldset
            :disabled="locked || busy"
            class="fields"
          >
            <PlacePicker
              v-model="form.origin"
              v-model:place-id="placeIds.origin"
              label="出发地"
              field="origin"
              :disabled="locked || busy"
            />
            <PlacePicker
              v-model="form.destination"
              v-model:place-id="placeIds.destination"
              label="目的地"
              field="destination"
              :disabled="locked || busy"
            />
            <label class="field-wide">时间安排<select v-model="form.timeMode"><option value="EXACT">准时出发</option><option value="WINDOW">时间窗口</option><option value="ARRIVE_BY">需在指定时间前到达</option></select></label><label>最早出发<input
              v-model="form.departureStart"
              type="datetime-local"
              required
            ></label><label v-if="form.timeMode !== 'EXACT'">最晚出发<input
              v-model="form.departureEnd"
              type="datetime-local"
              required
            ></label><label
              v-if="form.timeMode === 'ARRIVE_BY'"
              class="field-wide"
            >最晚到达<input
              v-model="form.arrivalDeadline"
              type="datetime-local"
              required
            ></label>
          </fieldset>
        </article><article class="surface">
          <div class="form-title">
            <span>02</span><div><h2>同行安排</h2><small>发布者本人不计入同行名额</small></div>
          </div><fieldset
            class="fields"
            :disabled="locked || busy"
          >
            <label>出行方式<select v-model="form.travelMode"><option value="TAXI">一起打车</option><option value="HAS_CAR">已有车辆</option><option value="EITHER">方式均可</option></select></label><label>希望同行人数<input
              v-model.number="form.desiredCompanions"
              type="number"
              min="1"
              required
            ></label><label v-if="form.travelMode === 'HAS_CAR'">可用乘客座位<input
              v-model.number="form.passengerSeats"
              type="number"
              min="1"
              required
            ></label>
          </fieldset><label>费用说明（选填）<input
            v-model="form.costNotes"
            maxlength="500"
            :disabled="busy"
            placeholder="例如按实际车费平摊"
          ></label>
        </article><article class="surface">
          <div class="form-title">
            <span>03</span><div><h2>补充说明</h2><small>集合安排、行李及其他需要提前沟通的信息</small></div>
          </div><label>说明（选填）<textarea
            v-model="form.notes"
            maxlength="1000"
            rows="5"
            :disabled="busy"
          /><small>{{ form.notes.length }} / 1000</small></label>
        </article><p
          v-if="error && !confirming"
          class="form-error"
          role="alert"
        >
          {{ error }}
        </p><div class="action-row form-desktop-actions">
          <button
            v-if="!editing"
            type="button"
            class="button outline"
            :disabled="busy"
            @click="saveDraft"
          >
            保存草稿
          </button><button
            class="button primary"
            :disabled="busy"
          >
            {{ editing ? '预览并保存' : '预览并发布' }}
          </button>
        </div>
      </form><aside class="publish-aside">
        <article class="surface preview-card">
          <p class="eyebrow">
            LIVE PREVIEW
          </p><h2>行程预览</h2><div class="preview-route">
            <b>{{ form.origin || '出发地' }}</b><b>{{ form.destination || '目的地' }}</b>
          </div><div class="preview-meta">
            <span>{{ form.departureStart.replace('T', ' ') || '待选择出发时间' }}</span><span>希望同行 {{ form.desiredCompanions }} 人</span><span>{{ form.costNotes || '费用待沟通' }}</span>
          </div><p>{{ form.notes || '补充说明将在这里显示。' }}</p>
        </article><div class="notice">
          发布前核对时间与地点。请勿在公开说明中填写私密联系方式。
        </div><RouterLink
          v-if="draftId"
          to="/my-trips?tab=drafts"
        >
          查看我的草稿 →
        </RouterLink>
      </aside>
    </div>
    <div class="publish-mobile-actions">
      <button
        v-if="!editing"
        class="button outline"
        type="button"
        :disabled="busy"
        @click="saveDraft"
      >
        保存草稿
      </button><button
        class="button outline mobile-preview-action"
        type="button"
        @click="previewOpen = true"
      >
        预览
      </button><button
        class="button primary"
        type="button"
        :disabled="busy"
        @click="validate"
      >
        {{ editing ? '预览并保存' : '预览并发布' }}
      </button>
    </div>
    <SlidePanel
      :open="previewOpen"
      title="行程预览"
      @close="previewOpen = false"
    >
      <div class="preview-route">
        <b>{{ form.origin || '出发地' }}</b><b>{{ form.destination || '目的地' }}</b>
      </div><div class="preview-meta">
        <span>{{ form.departureStart.replace('T', ' ') || '待选择出发时间' }}</span><span>{{ form.timeMode === 'ARRIVE_BY' ? `最晚到达 ${form.arrivalDeadline.replace('T', ' ') || '待设置'}` : `最晚 ${form.departureEnd.replace('T', ' ') || '待设置'} 出发` }}</span><span>希望同行 {{ form.desiredCompanions }} 人</span><span>{{ form.costNotes || '费用待沟通' }}</span>
      </div><p>{{ form.notes || '补充说明将在这里显示。' }}</p>
    </SlidePanel>
    <ConfirmDialog
      :open="leavePrompt"
      title="离开前处理未保存的修改"
      confirm-label="留在此页"
      @close="stayOnForm"
      @confirm="stayOnForm"
    >
      <p>这份行程包含尚未保存的修改。你可以保存为草稿、放弃修改，或继续编辑。</p><div class="action-row">
        <button
          v-if="!editing"
          class="button primary"
          type="button"
          :disabled="busy"
          @click="saveAndLeave"
        >
          保存草稿并离开
        </button><button
          class="button danger"
          type="button"
          :disabled="busy"
          @click="discardAndLeave"
        >
          放弃修改并离开
        </button>
      </div><p
        v-if="error"
        class="form-error"
        role="alert"
      >
        {{ error }}
      </p>
    </ConfirmDialog>
    <ConfirmDialog
      :open="confirming"
      :title="editing ? '确认保存修改' : '确认发布行程'"
      :busy="busy"
      confirm-label="确认提交"
      @close="confirming = false"
      @confirm="publish"
    >
      <p>{{ form.origin }} → {{ form.destination }}</p><p>{{ form.departureStart.replace('T', ' ') }} · 希望同行 {{ form.desiredCompanions }} 人</p><p>确认后将提交至服务端校验，时间冲突或状态变化时保留表单供修改。</p><p
        v-if="error"
        class="form-error"
        role="alert"
      >
        {{ error }}
      </p>
    </ConfirmDialog>
  </section>
</template>

