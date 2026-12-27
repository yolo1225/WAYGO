<script setup lang="ts">
import { useLoadingAnnouncement } from '../composables/useLoadingAnnouncement'
import { usePageScroll } from '../composables/usePageScroll'
import { useToast } from '../composables/useToast'
import { computed, onDeactivated, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { apiClient } from '../api/client'
import { apiError, useCollection } from '../composables/useCollection'
import { dateLabel, timeLabel } from '../api/types'
import CollectionLoading from '../components/CollectionLoading.vue'
import FeedbackState from '../components/FeedbackState.vue'
import ConfirmDialog from '../components/ConfirmDialog.vue'
interface Item { tripId: string; participationId?: string; role?: string; status?: string; originText?: string; destinationText?: string; departureStart?: string; endReason?: string; canLeave?: boolean; groupConversationId?: string; draftId?: string; version?: string; paused?: boolean; remainingSeats?: number; fields?: { origin?: {text:string}; destination?: {text:string} } }
interface Application { applicationId:string; userId:string; note?:string; applicant?:{nickname?:string} }
usePageScroll()
const route = useRoute()
const router = useRouter()
const tab = ref(String(route.query.tab || 'owner'))
watch(() => route.query.tab, value => { if (route.path !== '/my-trips') return; tab.value = ['owner','member','history','drafts'].includes(String(value)) ? String(value) : 'owner' })
const tabs:Record<string,string> = { owner:'我发布的', member:'已加入', history:'历史行程', drafts:'草稿箱' }
const url = computed(() => tab.value === 'drafts' ? '/trip-drafts' : `/me/trips?${tab.value === 'history' ? 'scope=HISTORY' : `scope=CURRENT&role=${tab.value === 'owner' ? 'OWNER' : 'MEMBER'}`}`)
const {items,loading,refreshing,initialized,error,nextCursor,load} = useCollection<Item>(()=>url.value)
const loadingAnnouncement = useLoadingAnnouncement(() => loading.value && !initialized.value ? '正在加载列表' : refreshing.value ? '正在更新列表' : '')
const selected = ref(''), remaining = ref<number | null>(null)
watch(() => route.query.review, value => {
  if (route.path === '/my-trips' && typeof value === 'string' && value) { tab.value = 'owner'; void review(value) }
}, { immediate: true })
const applications = useCollection<Application>(() => selected.value ? `/trips/${encodeURIComponent(selected.value)}/applications?status=PENDING` : '')
const action = ref<{url:string;title:string;body?:object}|null>(null), busy=ref(false), actionError=ref(''), status=ref('')
let key=''
function confirm(url:string,title:string,body?:object) { key=crypto.randomUUID(); actionError.value=''; action.value={url,title,body} }
function selectTab(value: string) {
  selected.value = ''
  void router.replace({ path: '/my-trips', query: { tab: value } })
}
async function review(id: string) {
  selected.value = id
  remaining.value = null
  try {
    const response = await apiClient.get(`/trips/${encodeURIComponent(id)}`)
    if (selected.value === id) remaining.value = response.data.remainingSeats
  } catch (reason) {
    if (selected.value === id) actionError.value = apiError(reason, true)
  }
}
async function execute() {
  if (!action.value || busy.value) return
  status.value = ''; busy.value = true
  actionError.value = ''
  try {
    const operation = action.value
    if (operation.url.startsWith('/trip-drafts/')) {
      await apiClient.delete(operation.url)
    } else {
      await apiClient.post(operation.url, operation.body, { headers: { 'Idempotency-Key': key } })
    }
    action.value = null
    status.value = '操作已完成，列表已刷新。'
    await load()
    if (selected.value) {
      await applications.load()
      await review(selected.value)
    }
  } catch (reason) {
    actionError.value = apiError(reason, true)
    if (selected.value) await review(selected.value)
  } finally {
    busy.value = false
  }
}
onDeactivated(() => { action.value = null; selected.value = ''; actionError.value = '' })
const toast = useToast()
watch(status, value => { if (value) toast.success(value) })
</script>
<template>
  <section class="page">
    <header class="content-head">
      <div>
        <p class="eyebrow">
          YOUR JOURNEYS
        </p><h1>我的行程</h1><p class="muted">
          管理发布、同行安排和草稿
        </p>
      </div><div
        class="action-row"
        style="margin-top:0"
      >
        <RouterLink
          class="button outline"
          to="/my-applications"
        >
          我的申请
        </RouterLink><RouterLink
          class="button primary"
          to="/trips/new"
        >
          ＋ 发布行程
        </RouterLink>
      </div>
    </header>
    <div class="tabs">
      <button
        v-for="(label,value) in tabs"
        :key="value"
        :class="{active:tab===value}"
        :aria-pressed="tab===value"
        @click="selectTab(String(value))"
      >
        {{ label }}
      </button>
    </div>
    <p
      v-if="actionError && !action"
      class="form-error"
      role="alert"
    >
      {{ actionError }}
    </p>
    <p
      class="loading-status"
      role="status"
    >
      {{ loadingAnnouncement }}
    </p>
    <CollectionLoading v-if="loading && !initialized" />
    <FeedbackState
      v-else-if="!items.length"
      :loading="loading && !initialized"
      :error="error"
      :title="tab === 'drafts' ? '暂无草稿' : '暂无行程'"
      :description="tab === 'drafts' ? '保存的草稿将在这里显示。' : '发布行程或加入同行后，在这里查看安排。'"
      @retry="load()"
    />
    <p
      v-else-if="error"
      class="form-error"
      role="alert"
    >
      {{ error }} <button
        class="text-button"
        @click="load()"
      >
        重试
      </button>
    </p>
    <div
      v-if="items.length"
      class="mytrip-grid"
    >
      <div class="form-stack">
        <article
          v-for="item in items"
          :key="item.draftId || item.participationId || item.tripId"
          class="surface"
        >
          <div class="card-top">
            <b>{{ item.draftId ? '未发布草稿' : tab === 'member' ? '同行安排' : item.role === 'OWNER' ? '我发布的' : '同行安排' }}</b><span
              class="badge"
              :class="item.draftId || item.paused ? 'paused' : item.status === 'ACTIVE' ? 'open' : 'cancelled'"
            >{{ item.draftId?'草稿':item.paused?'已暂停':item.status==='ACTIVE'?'招募中':item.status==='CANCELLED'?'已取消':'已结束' }}</span>
          </div><div class="application-route">
            <b>{{ item.originText || item.fields?.origin?.text || '待填写出发地' }} → {{ item.destinationText || item.fields?.destination?.text || '待填写目的地' }}</b><small v-if="!item.draftId">{{ dateLabel(item.departureStart) }} · {{ timeLabel(item.departureStart) }}</small>
          </div><p
            v-if="item.endReason"
            class="muted"
          >
            结束原因 {{ item.endReason }}
          </p><div class="action-row">
            <template v-if="item.draftId">
              <RouterLink
                class="button primary"
                :to="{path:'/trips/new',query:{draftId:item.draftId}}"
              >
                继续填写
              </RouterLink><button
                class="button outline"
                @click="confirm(`/trip-drafts/${item.draftId}`,'删除这份草稿？')"
              >
                删除草稿
              </button>
            </template><template v-else>
              <RouterLink
                class="button outline"
                :to="`/trips/${item.tripId}`"
              >
                行程详情
              </RouterLink><button
                v-if="item.role==='OWNER' && tab==='owner'"
                class="button primary"
                @click="review(item.tripId)"
              >
                处理申请
              </button><RouterLink
                v-if="item.groupConversationId"
                class="button outline"
                :to="`/messages/${item.groupConversationId}`"
              >
                进入群聊
              </RouterLink><button
                v-if="item.role==='OWNER' && tab==='owner' && item.status==='ACTIVE'"
                class="button outline"
                @click="confirm(`/trips/${item.tripId}/${item.paused ? 'resume' : 'pause'}`, item.paused ? '恢复招募？' : '暂停招募？')"
              >
                {{ item.paused ? '恢复招募' : '暂停招募' }}
              </button><RouterLink
                v-if="item.role==='OWNER' && tab==='owner' && item.status==='ACTIVE' && !item.paused"
                class="button outline"
                :to="`/trips/${item.tripId}/edit`"
              >
                编辑
              </RouterLink><button
                v-if="item.role==='OWNER' && tab==='owner' && item.status==='ACTIVE'"
                class="button danger"
                @click="confirm(`/trips/${item.tripId}/cancel`,'确认取消行程？',{confirmed:true})"
              >
                取消行程
              </button><button
                v-if="item.canLeave"
                class="button outline"
                @click="confirm(`/participations/${item.participationId}/leave`,'确认退出行程？',{confirmed:true})"
              >
                退出行程
              </button>
            </template>
          </div>
        </article><button
          v-if="nextCursor"
          class="button outline"
          :disabled="loading"
          @click="load(true)"
        >
          加载更多
        </button>
      </div>
      <aside
        v-if="selected && tab==='owner'"
        class="surface review-box"
      >
        <h2>待审核申请</h2><p class="muted">
          {{ remaining===null?'正在核对余位':`当前剩余 ${remaining} 个名额` }}，最终结果以服务端校验为准。
        </p><FeedbackState
          v-if="applications.loading.value || applications.error.value || !applications.items.value.length"
          :loading="applications.loading.value"
          :error="applications.error.value"
          title="暂无待审核申请"
          @retry="applications.load()"
        /><article
          v-for="item in applications.items.value"
          :key="item.applicationId"
          class="applicant"
        >
          <RouterLink :to="{ path: `/users/${item.userId}/profile`, query: { returnTo: route.fullPath } }">
            {{ item.applicant?.nickname || `申请者 #${item.userId}` }}
          </RouterLink><p>{{ item.note || '未填写申请说明' }}</p><div class="action-row">
            <button
              class="button primary"
              :disabled="remaining===null || remaining<1"
              @click="confirm(`/applications/${item.applicationId}/accept`,`接受申请？当前余位 ${remaining}`)"
            >
              接受
            </button><button
              class="button outline"
              @click="confirm(`/applications/${item.applicationId}/reject`,'确认拒绝这次申请？')"
            >
              拒绝
            </button>
          </div>
        </article><button
          v-if="applications.nextCursor.value"
          class="text-button"
          @click="applications.load(true)"
        >
          更多申请
        </button>
      </aside><aside
        v-else
        class="surface"
      >
        <h2>同行提醒</h2><p class="muted">
          出发前再次核对集合地点。申请状态可在“我的申请”中查看，已加入行程的退出资格由服务端确认。
        </p>
      </aside>
    </div>
    <ConfirmDialog
      :open="!!action"
      :title="action?.title || ''"
      :tone="action && (action.url.startsWith('/trip-drafts/') || /\/(cancel|leave|reject)$/.test(action.url)) ? 'danger' : 'primary'"
      :busy="busy"
      @close="action=null"
      @confirm="execute"
    >
      <p>{{ action?.url.includes('/leave') ? '退出后将失去对应群聊和联系方式的访问资格。' : action?.url.startsWith('/trip-drafts/') ? '删除后无法恢复这份草稿。' : '处理结果以服务端校验为准，接受申请会占用一个名额。' }}</p><p
        v-if="actionError"
        class="form-error"
        role="alert"
      >
        {{ actionError }}
      </p>
    </ConfirmDialog>
  </section>
</template>

