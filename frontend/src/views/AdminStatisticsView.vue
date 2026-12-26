<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { apiClient } from '../api/client'
import { apiError } from '../composables/useCollection'
import { useSessionStore } from '../stores/session'
import FeedbackState from '../components/FeedbackState.vue'

interface Statistics { published: number; withApplications: number; everConfirmed: number; cancelled: number; expired: number; medianFirstConfirmationSeconds: number | null; repeatUserRate: number | null; reportedTripRate: number | null }
const session = useSessionStore(), allowed = computed(() => session.profile?.roles?.includes('operator') ?? false)
const today = new Intl.DateTimeFormat('en-CA', { timeZone: 'Asia/Shanghai', year: 'numeric', month: '2-digit', day: '2-digit' }).format(new Date())
const from = ref(today), to = ref(today), result = ref<Statistics | null>(null)
const loading = ref(false), error = ref(''), invalid = ref(false), asOf = ref(''), coverage = ref(''), queriedRange = ref('')
const fromInput = ref<HTMLInputElement | null>(null)
let generation = 0
const metrics = computed(() => result.value ? [
  ['发布行程', result.value.published, '窗口内发布，不含草稿'],
  ['有过申请', result.value.withApplications, '撤回、拒绝和终止后仍计入'],
  ['曾确认同行', result.value.everConfirmed, '曾有获批加入者的行程'],
  ['已取消', result.value.cancelled, '截至查询时已取消'],
  ['自然过期', result.value.expired, '不含已取消行程'],
  ['首次确认中位耗时', result.value.medianFirstConfirmationSeconds === null ? '无样本' : `${new Intl.NumberFormat('zh-CN', { maximumFractionDigits: 3 }).format(result.value.medianFirstConfirmationSeconds)} 秒`, '首次获批加入减发布时间'],
  ['重复用户率', percent(result.value.repeatUserRate), '发布或曾确认参与至少两趟 / 全部参与用户'],
  ['行程被举报率', percent(result.value.reportedTripRate), '曾被直接举报的行程 / 发布行程，不代表已认定违规'],
] : [])
function percent(value: number | null) { return value === null ? '无样本' : new Intl.NumberFormat('zh-CN', { style: 'percent', maximumFractionDigits: 2 }).format(value) }
function clear() { generation++; result.value = null; asOf.value = ''; coverage.value = ''; queriedRange.value = ''; error.value = ''; loading.value = false }
watch(() => `${session.profile?.userId}:${allowed.value}`, clear)
async function refresh() { clear(); try { await session.refresh() } catch (failure) { error.value = apiError(failure) } }
async function query() {
  if (loading.value) return
  if (!from.value || !to.value || from.value > to.value) { invalid.value = true; error.value = '请选择有效日期，开始日期不能晚于结束日期。'; fromInput.value?.focus(); return }
  const first = from.value, last = to.value, current = ++generation
  loading.value = true; invalid.value = false; error.value = ''
  try {
    const response = await apiClient.get<Statistics>('/admin/statistics', { params: { fromDate: first, toDate: last } })
    if (current !== generation) return
    result.value = response.data; asOf.value = response.headers['x-statistics-as-of'] ?? ''; coverage.value = response.headers['x-report-fact-coverage-start'] ?? 'unknown'; queriedRange.value = `${first} 至 ${last}`
  } catch (failure) {
    if (current === generation) { result.value = null; error.value = apiError(failure) }
    await session.refresh().catch(() => {})
  } finally { if (current === generation) loading.value = false }
}
</script>

<template>
  <section class="page statistics-admin">
    <header class="content-head">
      <h1>试点统计</h1><button
        class="button outline"
        :disabled="loading"
        @click="refresh"
      >
        刷新运营权限
      </button>
    </header>
    <p
      v-if="error"
      id="statistics-error"
      class="form-error"
      role="alert"
    >
      {{ error }}
    </p>
    <FeedbackState
      v-if="!allowed"
      title="没有运营统计权限"
      description="仅正常运营角色可读取试点汇总。"
    />
    <template v-else>
      <search>
        <form
          class="surface statistics-filters"
          aria-label="统计日期"
          @submit.prevent="query"
        >
          <label for="statistics-from">开始日期（北京时间）<input
            id="statistics-from"
            ref="fromInput"
            v-model="from"
            name="fromDate"
            type="date"
            required
            :disabled="loading"
            :aria-invalid="invalid || undefined"
            :aria-describedby="invalid ? 'statistics-error' : undefined"
            @input="invalid = false; error = ''"
          ></label>
          <label for="statistics-to">结束日期（含当日）<input
            id="statistics-to"
            v-model="to"
            name="toDate"
            type="date"
            required
            :disabled="loading"
            @input="invalid = false; error = ''"
          ></label>
          <button
            class="button primary"
            :disabled="loading"
          >
            {{ loading ? '正在统计…' : '查询统计' }}
          </button>
        </form>
      </search>
      <p
        v-if="loading"
        role="status"
      >
        {{ result ? '正在更新统计，以下仍为上次查询结果。' : '正在读取统计…' }}
      </p>
      <template v-if="result">
        <div class="statistics-caption">
          <h2>{{ queriedRange }}</h2><p v-if="asOf">
            数据截至 <time :datetime="asOf">{{ new Date(asOf).toLocaleString('zh-CN', { timeZone: 'Asia/Shanghai', hour12: false }) }}（北京时间）</time>
          </p><p
            v-if="result.published === 0"
            role="status"
          >
            此日期范围内没有发布行程；计数为 0，无样本指标显示“无样本”。
          </p>
        </div>
        <dl class="statistics-grid">
          <div
            v-for="metric in metrics"
            :key="metric[0]"
            class="surface statistic"
          >
            <dt>{{ metric[0] }}</dt><dd>{{ metric[1] }}</dd><dd class="metric-help">
              {{ metric[2] }}
            </dd>
          </div>
        </dl>
        <aside class="privacy-note">
          <p>各状态按查询时计算，可与“曾确认同行”重叠；过期不代表实际完成同行。统计仅展示聚合数据。</p><p>直接行程举报完整事实覆盖起点：{{ coverage === 'unknown' ? '未知' : new Date(coverage).toLocaleString('zh-CN', { timeZone: 'Asia/Shanghai', hour12: false }) + '（北京时间）' }}。更早数据仅回填仍存记录，可能不完整；案件清理不会减少已登记的行程举报事实。</p>
        </aside>
      </template>
      <p
        v-else-if="!loading && !error"
        class="privacy-note"
      >
        选择日期后查询，开始和结束日期均包含在统计区间内。
      </p>
    </template>
  </section>
</template>

<style scoped>
.statistics-filters { display: flex; flex-wrap: wrap; align-items: end; gap: 16px; }
.statistics-filters label { flex: 1 1 210px; }
.statistics-caption { margin-block: 24px 16px; }
.statistics-caption h2 { font-size: 20px; }
.statistics-caption p { color: var(--waygo-muted); }
.statistics-grid { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 16px; margin: 0; }
.statistic { min-width: 0; overflow-wrap: anywhere; }
.statistic dt { font-size: 14px; color: var(--waygo-muted); }
.statistic dd { margin: 12px 0; font-size: 28px; font-weight: 700; font-variant-numeric: tabular-nums; }
.statistic .metric-help { font-weight: 400; font-size: 13px; margin: 0; }
.privacy-note p:last-child { margin-bottom: 0; }
input[aria-invalid="true"] { border-color: var(--waygo-error); }
@media(max-width: 1023px) { .statistics-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); } }
@media(max-width: 399px) { .statistics-grid { grid-template-columns: minmax(0, 1fr); } }
@media(max-width: 399px) { .statistic { padding: 16px; } .statistic dd { margin-block: 8px; } .statistics-grid { gap: 10px; } }
</style>
