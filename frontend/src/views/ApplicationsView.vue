<script setup lang="ts">
import { useLoadingAnnouncement } from '../composables/useLoadingAnnouncement'
import { useToast } from '../composables/useToast'
import { ref, watch } from 'vue'
import { apiClient } from '../api/client'
import { applicationStates, dateLabel } from '../api/types'
import { apiError, useCollection } from '../composables/useCollection'
import CollectionLoading from '../components/CollectionLoading.vue'
import FeedbackState from '../components/FeedbackState.vue'
import ConfirmDialog from '../components/ConfirmDialog.vue'
interface Application {applicationId:string;tripId:string;status:string;closeReason?:string;endReason?:string;tripSummary?:{originText?:string;destinationText?:string;departureStart?:string;status?:string}}
const reasonLabels: Record<string, string> = { USER_WITHDRAWAL: '你已主动撤回申请', TIME_CONFLICT: '因其他出行安排时间冲突，系统已自动撤回', BLOCKED: '申请已终止', CANCELLED: '行程已取消', EXPIRED: '行程已过期', LEFT: '已退出本次同行', CANCELLED_BY_OWNER: '行程已取消', EXPIRED_TRIP: '行程已结束' }
const filter=ref(''), selected=ref<Application|null>(null),busy=ref(false),actionError=ref(''),status=ref('')
const {items,loading,refreshing,initialized,error,nextCursor,load}=useCollection<Application>(()=>`/me/applications?status=${filter.value}`)
const loadingAnnouncement = useLoadingAnnouncement(() => loading.value && !initialized.value ? '正在加载列表' : refreshing.value ? '正在更新列表' : '')
let key=''
function confirm(item:Application){selected.value=item;key=crypto.randomUUID();actionError.value=''}
async function withdraw(){if(!selected.value||busy.value)return;status.value='';busy.value=true;actionError.value='';try{await apiClient.post(`/applications/${selected.value.applicationId}/withdraw`,undefined,{headers:{'Idempotency-Key':key}});selected.value=null;status.value='申请已撤回。';await load()}catch(reason){actionError.value=apiError(reason,true)}finally{busy.value=false}}
const toast = useToast()
watch(status, value => { if (value) toast.success(value) })
</script>
<template>
  <section class="page">
    <header class="content-head">
      <div>
        <p class="eyebrow">
          APPLICATIONS
        </p><h1>我的申请</h1><p class="muted">
          查看申请进展和当次同行结果
        </p>
      </div><RouterLink
        class="button outline secondary-page-back"
        to="/my-trips"
      >
        我的行程
      </RouterLink>
    </header><div class="tabs">
      <button
        v-for="(label,value) in {'':'全部',...applicationStates}"
        :key="value"
        :class="{active:filter===value}"
        :aria-pressed="filter===value"
        @click="filter=String(value)"
      >
        {{ label }}
      </button>
    </div><p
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
      title="暂无申请"
      description="在行程详情提交申请后，可以在这里跟踪进展。"
      @retry="load()"
    /><p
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
    </p><div
      v-if="items.length"
      class="form-stack"
    >
      <article
        v-for="item in items"
        :key="item.applicationId"
        class="surface"
      >
        <div class="card-top">
          <b>申请 #{{ item.applicationId }}</b><span
            class="badge"
            :class="item.endReason === 'LEFT' ? 'withdrawn' : item.status === 'ACCEPTED' ? 'accepted' : item.status === 'PENDING' ? 'review' : item.status === 'WITHDRAWN' ? 'withdrawn' : 'cancelled'"
          >{{ item.endReason === 'LEFT' ? '已退出' : (applicationStates[item.status] || item.status) }}</span>
        </div><div class="application-route">
          <b>{{ item.tripSummary?.originText || '行程' }} → {{ item.tripSummary?.destinationText || `#${item.tripId}` }}</b><small v-if="item.tripSummary?.departureStart">{{ dateLabel(item.tripSummary.departureStart) }}</small>
        </div><p
          v-if="item.closeReason || item.endReason"
          class="muted"
        >
          {{ reasonLabels[item.endReason || item.closeReason || ''] || item.endReason || item.closeReason }}
        </p><p
          v-if="!item.tripSummary?.originText"
          class="privacy-note"
        >
          行程不可访问时仍保留申请结果和必要摘要。
        </p><div class="action-row">
          <RouterLink
            class="button outline"
            :to="`/trips/${item.tripId}`"
          >
            查看行程
          </RouterLink><button
            v-if="item.status==='PENDING'"
            class="button outline"
            @click="confirm(item)"
          >
            撤回申请
          </button><RouterLink
            v-if="item.status==='ACCEPTED' && item.endReason !== 'LEFT'"
            class="button primary"
            to="/my-trips?tab=member"
          >
            查看同行安排
          </RouterLink>
        </div>
      </article><button
        v-if="nextCursor"
        class="button outline"
        :disabled="loading"
        @click="load(true)"
      >
        加载更多
      </button>
    </div><ConfirmDialog
      :open="!!selected"
      title="确认撤回这次申请？"
      tone="danger"
      :busy="busy"
      @close="selected=null"
      @confirm="withdraw"
    >
      <p>撤回后不再等待审核，需要同行时可重新申请。</p><p
        v-if="actionError"
        class="form-error"
        role="alert"
      >
        {{ actionError }}
      </p>
    </ConfirmDialog>
  </section>
</template>
