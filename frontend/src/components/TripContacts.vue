<script setup lang="ts">
import { useToast } from '../composables/useToast'
import { ref, watch, onMounted, onBeforeUnmount, onActivated, onDeactivated } from 'vue'
import { apiClient } from '../api/client'
import { apiError, useCollection } from '../composables/useCollection'
import { useSessionStore } from '../stores/session'
import { useRealtimeStore } from '../stores/realtime'
import ConfirmDialog from './ConfirmDialog.vue'
import FeedbackState from './FeedbackState.vue'
let active = true
const props=defineProps<{tripId:string}>()
const session=useSessionStore(), realtime=useRealtimeStore()
interface Member {userId:string;nickname?:string;role:string}
interface Request {requestId:string;requesterId:string;recipientId:string;status:string;requesterDecision:string;recipientDecision:string;cards:{cardId:string;senderId:string;valid?:boolean}[]}
const members=useCollection<Member>(()=>`/trips/${encodeURIComponent(props.tripId)}/members`)
const requests=useCollection<Request>(()=>`/me/contact-requests?tripId=${encodeURIComponent(props.tripId)}`)
const action=ref<{url:string;body?:object;title:string}|null>(null),busy=ref(false),error=ref(''),status=ref(''),cardKind=ref('WECHAT'),cardValue=ref(''),shareId=ref(''),revealed=ref<{kind:string;value:string}|null>(null)
let key='', revealGeneration=0
watch(()=>props.tripId,()=>{revealGeneration++;revealed.value=null;cardValue.value='';shareId.value='';action.value=null})
function confirm(url:string,title:string,body?:object){key=crypto.randomUUID();error.value='';action.value={url,title,body}}
function share(){if(!cardValue.value.trim())return;confirm(`/contact-requests/${shareId.value}/cards`,'确认分享自己的联系方式？',{kind:cardKind.value,value:cardValue.value.trim(),confirmed:true})}
async function execute(){if(!action.value||busy.value)return;status.value='';busy.value=true;error.value='';try{const a=action.value;if(a.url.startsWith('/contact-cards/'))await apiClient.delete(a.url);else await apiClient.post(a.url,a.body,{headers:{'Idempotency-Key':key}});action.value=null;cardValue.value='';shareId.value='';revealed.value=null;status.value='操作已由服务端确认。';await requests.load()}catch(reason){error.value=apiError(reason,true)}finally{busy.value=false}}
async function reveal(id:string){if(!realtime.ready){error.value='实时连接恢复后可重新查看卡片。';return;}const request=++revealGeneration;revealed.value=null;error.value='';try{const response=await apiClient.get(`/contact-cards/${id}`,{headers:{'Cache-Control':'no-store'}});if(request===revealGeneration)revealed.value=response.data}catch(reason){if(request===revealGeneration)error.value=apiError(reason,true)}}
function clearPrivate(){revealGeneration++;revealed.value=null;cardValue.value='';shareId.value='';action.value=null}
function refreshPrivacy(){clearPrivate();members.items.value=[];requests.items.value=[];void members.load();void requests.load()}
const unsubscribeRealtime = realtime.subscribe(frame => {
  if (!active) return
  if (['connection.lost', 'connection.invalid'].includes(frame.type || '')) clearPrivate()
  if (['session.ready', 'session.refresh', 'notifications.changed'].includes(frame.type || '') || frame.type === 'conversation.changed' && !frame.conversationId) refreshPrivacy()
})
onDeactivated(() => { active = false; clearPrivate() })
onActivated(() => { active = true })
function visibilityChanged(){if(document.visibilityState==='hidden')clearPrivate()}
onMounted(()=>document.addEventListener('visibilitychange',visibilityChanged))
onBeforeUnmount(()=>{unsubscribeRealtime();clearPrivate();document.removeEventListener('visibilitychange',visibilityChanged)})
const states:Record<string,string>={PENDING:'待同意',ACCEPTED:'已同意',REJECTED:'已拒绝',COMPLETED:'已完成',CLOSED:'已结束',INVALID:'已失效',INVALIDATED:'已失效'}
function myDecision(item:Request){return item.requesterId===session.account?.userId?item.requesterDecision:item.recipientDecision}
function requestPeer(item: Request) { const id = item.requesterId === session.account?.userId ? item.recipientId : item.requesterId; return members.items.value.find(member => member.userId === id)?.nickname || '同行者' }
const toast = useToast()
watch(status, value => { if (value) toast.success(value) })
</script>
<template>
  <details class="surface">
    <summary>同行成员与联系方式</summary><p class="privacy-note">
      仅双方同意后，可主动分享自己的微信或电话。退出、过期、拉黑或撤回后授权失效。
    </p><p
      v-if="error && !action"
      class="form-error"
      role="alert"
    >
      {{ error }}
    </p><FeedbackState
      v-if="members.error.value || members.loading.value"
      :loading="members.loading.value"
      :error="members.error.value"
      @retry="members.load()"
    /><div
      v-for="member in members.items.value"
      :key="member.userId"
      class="applicant"
    >
      <b>{{ member.nickname || '同行者（资料不可见）' }}</b><span class="badge">{{ member.role==='OWNER'?'发布者':'同行者' }}</span><button
        v-if="member.userId!==session.account?.userId && member.nickname != null"
        class="text-button"
        @click="confirm(`/trips/${tripId}/contact-requests`,'向这位同行者申请交换联系方式？',{recipientId:member.userId})"
      >
        申请交换联系方式
      </button>
    </div><button
      v-if="members.nextCursor.value"
      class="text-button"
      @click="members.load(true)"
    >
      更多成员
    </button><h2>交换记录</h2><FeedbackState
      v-if="requests.error.value || requests.loading.value"
      :loading="requests.loading.value"
      :error="requests.error.value"
      @retry="requests.load()"
    /><p
      v-if="!requests.loading.value && !requests.items.value.length"
      class="muted"
    >
      暂无交换记录
    </p><article
      v-for="item in requests.items.value"
      :key="item.requestId"
      class="applicant"
    >
      <b>与{{ requestPeer(item) }}交换联系方式 · {{ states[item.status] || item.status }}</b><div class="action-row">
        <template v-if="item.status==='PENDING' && item.recipientId===session.account?.userId">
          <button
            class="button primary"
            @click="confirm(`/contact-requests/${item.requestId}/accept`,'同意交换请求？')"
          >
            同意
          </button><button
            class="button outline"
            @click="confirm(`/contact-requests/${item.requestId}/reject`,'拒绝交换请求？')"
          >
            拒绝
          </button>
        </template><button
          v-if="item.status==='ACCEPTED' && myDecision(item)==='UNDECIDED'"
          class="button outline"
          @click="shareId=item.requestId"
        >
          分享我的联系方式
        </button><template
          v-for="card in item.cards"
          :key="card.cardId"
        >
          <button
            v-if="card.senderId===session.account?.userId"
            class="text-button"
            @click="confirm(`/contact-cards/${card.cardId}`,'撤回这张联系方式卡片？')"
          >
            撤回我的卡片
          </button><button
            v-else-if="['ACCEPTED','COMPLETED','CLOSED'].includes(item.status) && card.valid!==false"
            class="text-button"
            @click="reveal(card.cardId)"
          >
            查看对方卡片
          </button>
        </template>
        <button
          v-if="item.status==='ACCEPTED' && myDecision(item)==='UNDECIDED'"
          class="text-button"
          @click="confirm(`/contact-requests/${item.requestId}/skip-card`,'确认本次不分享联系方式？')"
        >
          本次不分享
        </button><button
          v-if="item.status==='ACCEPTED'"
          class="text-button"
          @click="confirm(`/contact-requests/${item.requestId}/close`,'结束本次联系方式交换？已发送的卡片仍按自身有效期处理。')"
        >
          结束交换
        </button>
      </div>
    </article><button
      v-if="requests.nextCursor.value"
      class="text-button"
      @click="requests.load(true)"
    >
      更多记录
    </button><form
      v-if="shareId"
      class="form-stack"
      @submit.prevent="share"
    >
      <label>联系方式类型<select v-model="cardKind"><option value="WECHAT">微信</option><option value="PHONE">电话</option></select></label><label>我的联系方式<input
        v-model="cardValue"
        required
        maxlength="64"
        autocomplete="off"
      ></label><div class="action-row">
        <button class="button primary">
          确认分享
        </button><button
          type="button"
          class="button outline"
          @click="shareId='';cardValue=''"
        >
          取消
        </button>
      </div>
    </form><div
      v-if="revealed"
      class="privacy-note"
    >
      <b>{{ revealed.kind==='PHONE'?'电话':'微信' }}</b><p>{{ revealed.value }}</p><button
        class="text-button"
        @click="revealed=null"
      >
        隐藏号码
      </button>
    </div><ConfirmDialog
      :open="!!action"
      :title="action?.title || ''"
      :tone="action && (action.url.startsWith('/contact-cards/') || /\/(reject|close)$/.test(action.url)) ? 'danger' : 'primary'"
      :busy="busy"
      @close="action=null"
      @confirm="execute"
    >
      <p>只会提交本次确认的操作，结果以服务端权限和当前同行状态校验为准。</p><p
        v-if="error"
        class="form-error"
        role="alert"
      >
        {{ error }}
      </p>
    </ConfirmDialog>
  </details>
</template>
