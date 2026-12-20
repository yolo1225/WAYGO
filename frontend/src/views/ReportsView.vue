<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { apiClient } from '../api/client'
import { apiError, useCollection } from '../composables/useCollection'
import { dateLabel } from '../api/types'
import FeedbackState from '../components/FeedbackState.vue'
interface Report { reportId: string; targetKind: string; status: string; createdAt: string; publicResult: string | null }
const route = useRoute()
const filter = ref('')
const { items, loading, error, load, nextCursor } = useCollection<Report>(() => `/me/reports?status=${filter.value}`)
const selectedId = ref('')
const selected = computed(() => items.value.find(item => item.reportId === selectedId.value))
const creating = ref(false)
const targetKind = ref('FEEDBACK')
const targetId = ref('')
const reason = ref('')
const busy = ref(false)
const actionError = ref('')
const status = ref('')
let key = '', payloadSnapshot = ''
const states: Record<string, string> = { PENDING: '待受理', PROCESSING: '处理中', CLOSED: '已结案' }
const kinds: Record<string, string> = { USER: '用户', TRIP: '行程', MESSAGE: '消息', FEEDBACK: '产品反馈' }
watch(() => route.query, query => {
  if (typeof query.reportId === 'string') selectedId.value = query.reportId
  if (typeof query.targetKind === 'string' && kinds[query.targetKind]) { creating.value = true; targetKind.value = query.targetKind; targetId.value = String(query.targetId || '') }
}, { immediate: true })
watch(items, value => { if (!selectedId.value && value[0]) selectedId.value = value[0].reportId })
async function submit() {
  if (busy.value) return
  if (!reason.value.trim() || targetKind.value !== 'FEEDBACK' && !targetId.value.trim()) { actionError.value = '请补全举报对象和具体说明。'; return }
  const payload = { targetKind: targetKind.value, ...(targetKind.value === 'FEEDBACK' ? {} : { targetId: targetId.value.trim() }), reason: reason.value.trim() }
  const snapshot = JSON.stringify(payload)
  if (snapshot !== payloadSnapshot || !key) { key = crypto.randomUUID(); payloadSnapshot = snapshot }
  busy.value = true; actionError.value = ''; status.value = ''
  try {
    const response = await apiClient.post<Report>('/reports', payload, { headers: { 'Idempotency-Key': key } })
    selectedId.value = response.data.reportId; creating.value = false; reason.value = ''; key = ''; status.value = '已提交，可在案件进度中查看公开处理结果。'; await load()
  } catch (failure) { actionError.value = apiError(failure, true) }
  finally { busy.value = false }
}
</script>

<template>
  <section class="page">
    <header class="content-head">
      <div>
        <p class="eyebrow">
          SAFETY & FEEDBACK
        </p><h1>举报与反馈</h1><p class="muted">
          仅展示你本人提交的案件与公开进度
        </p>
      </div><button
        class="button primary"
        @click="creating = !creating"
      >
        {{ creating ? '查看案件' : '提交举报 / 反馈' }}
      </button>
    </header>
    <p
      v-if="status"
      class="success"
      role="status"
    >
      {{ status }}
    </p>
    <p
      v-if="actionError"
      class="form-error"
      role="alert"
    >
      {{ actionError }}
    </p>
    <form
      v-if="creating"
      class="surface form-stack"
      @submit.prevent="submit"
    >
      <h2>提交举报或产品反馈</h2><div class="fields">
        <label>对象类型<select
          v-model="targetKind"
          :disabled="busy"
        ><option
          v-for="(label, kind) in kinds"
          :key="kind"
          :value="kind"
        >{{ label }}</option></select></label><label v-if="targetKind !== 'FEEDBACK'">对象编号<input
          v-model="targetId"
          :disabled="busy"
          required
          maxlength="64"
        ></label><label class="field-wide">具体说明<textarea
          v-model="reason"
          :disabled="busy"
          required
          rows="5"
          maxlength="1000"
          placeholder="请描述发生的问题，不要填写他人的联系方式或敏感信息。"
        /><small>{{ reason.length }} / 1000</small></label>
      </div><p class="privacy-note">
        仅收集处理问题所必需的内容。处理人员的内部备注不会公开。
      </p><button
        class="button primary"
        :disabled="busy"
      >
        {{ busy ? '正在提交…' : '提交' }}
      </button>
    </form>
    <template v-else>
      <div
        class="tabs"
        aria-label="案件筛选"
      >
        <button
          v-for="(label, value) in { '': '全部案件', ...states }"
          :key="value"
          :class="{ active: filter === value }"
          :aria-pressed="filter === value"
          @click="filter = String(value)"
        >
          {{ label }}
        </button>
      </div>
      <FeedbackState
        v-if="loading && !items.length || error || !items.length"
        :loading="loading"
        :error="error"
        title="暂无举报或反馈"
        description="你提交的案件将在这里显示受理和处理进度。"
        @retry="load()"
      />
      <div
        v-else
        class="report-grid"
      >
        <div class="surface">
          <h2>我的案件</h2><button
            v-for="item in items"
            :key="item.reportId"
            class="report-item"
            :aria-pressed="selectedId === item.reportId"
            @click="selectedId = item.reportId"
          >
            <span><b>{{ kinds[item.targetKind] || '举报' }} · #{{ item.reportId }}</b><span class="badge">{{ states[item.status] || item.status }}</span></span><small>提交于 {{ dateLabel(item.createdAt) }} · 查看进度 →</small>
          </button><button
            v-if="nextCursor"
            class="text-button"
            :disabled="loading"
            @click="load(true)"
          >
            加载更多案件
          </button>
        </div><aside class="surface">
          <template v-if="selected">
            <h2>案件 #{{ selected.reportId }}</h2><div class="case-step done">
              <i /><div><b>已提交</b><small>{{ dateLabel(selected.createdAt) }}</small></div>
            </div><div
              class="case-step"
              :class="{ done: selected.status !== 'PENDING' }"
            >
              <i /><div><b>受理与处理</b><small>{{ selected.status === 'PENDING' ? '等待工作人员受理' : '工作人员已受理此案件' }}</small></div>
            </div><div
              class="case-step"
              :class="{ done: selected.status === 'CLOSED' }"
            >
              <i /><div><b>公开处理结果</b><small>{{ selected.publicResult || (selected.status === 'CLOSED' ? '此案件已结案，暂未提供公开说明。' : '处理完成后将在这里更新。') }}</small></div>
            </div><p class="privacy-note">
              为保护隐私，仅展示此案件可公开的处理进度和结果。
            </p>
          </template><p
            v-else
            class="muted"
          >
            选择一个案件查看公开进度。若通知中的案件未显示，请切换到全部案件并加载更多。
          </p>
        </aside>
      </div>
    </template>
  </section>
</template>
