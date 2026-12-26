<script setup lang="ts">
import { ref, watch, onMounted, onBeforeUnmount } from 'vue'
import { apiClient } from '../api/client'
import { apiError, useCollection } from '../composables/useCollection'
import { useSessionStore } from '../stores/session'
import ConfirmDialog from './ConfirmDialog.vue'
import FeedbackState from './FeedbackState.vue'
const props=defineProps<{tripId:string}>()
const session=useSessionStore()
interface Member {userId:string;nickname?:string;role:string}
interface Request {requestId:string;requesterId:string;recipientId:string;status:string;requesterDecision:string;recipientDecision:string;cards:{cardId:string;senderId:string;valid?:boolean}[]}
const members=useCollection<Member>(()=>`/trips/${encodeURIComponent(props.tripId)}/members`)
const requests=useCollection<Request>(()=>`/me/contact-requests?tripId=${encodeURIComponent(props.tripId)}`)
const action=ref<{url:string;body?:object;title:string}|null>(null),busy=ref(false),error=ref(''),status=ref(''),cardKind=ref('WECHAT'),cardValue=ref(''),shareId=ref(''),revealed=ref<{kind:string;value:string}|null>(null)
let key='', revealGeneration=0
watch(()=>props.tripId,()=>{revealGeneration++;revealed.value=null;cardValue.value='';shareId.value='';action.value=null})
function confirm(url:string,title:string,body?:object){key=crypto.randomUUID();error.value='';action.value={url,title,body}}
function share(){if(!cardValue.value.trim())return;confirm(`/contact-requests/${shareId.value}/cards`,'确认分享自己的联系方式？',{kind:cardKind.value,value:cardValue.value.trim(),confirmed:true})}
async function execute(){if(!action.value||busy.value)return;busy.value=true;error.value='';try{const a=action.value;if(a.url.startsWith('/contact-cards/'))await apiClient.delete(a.url);else await apiClient.post(a.url,a.body,{headers:{'Idempotency-Key':key}});action.value=null;cardValue.value='';shareId.value='';revealed.value=null;status.value='操作已由服务端确认。';await requests.load()}catch(reason){error.value=apiError(reason,true)}finally{busy.value=false}}
async function reveal(id:string){const request=++revealGeneration;revealed.value=null;error.value='';try{const response=await apiClient.get(`/contact-cards/${id}`,{headers:{'Cache-Control':'no-store'}});if(request===revealGeneration)revealed.value=response.data}catch(reason){if(request===revealGeneration)error.value=apiError(reason,true)}}
let privacySocket: WebSocket | null=null, disposed=false, privacyConnecting=false
function clearPrivate(){revealGeneration++;revealed.value=null;cardValue.value='';shareId.value='';action.value=null}
function refreshPrivacy(){clearPrivate();void members.load();void requests.load()}
async function connectPrivacy(){
  if(disposed||privacyConnecting||privacySocket)return
  privacyConnecting=true
  try {
    const csrf=await apiClient.get<{token:string}>('/auth/csrf')
    if(disposed)return
    const ws=new WebSocket(`${location.protocol==='https:'?'wss:':'ws:'}//${location.host}/ws/v1`)
    privacySocket=ws
    ws.onopen=()=>ws.send(JSON.stringify({type:'session.init',csrfToken:csrf.data.token}))
    ws.onmessage=event=>{
      if(disposed)return
      try {const frame=JSON.parse(event.data);if((frame.type==='conversation.changed'&&!frame.conversationId)||frame.type==='notifications.changed')refreshPrivacy()}catch { clearPrivate() }
    }
    ws.onclose=()=>{privacySocket=null;clearPrivate()}
  } catch { clearPrivate() }
  finally { privacyConnecting=false }
}
function resumePrivacy(){refreshPrivacy();if(!privacySocket)void connectPrivacy()}
function visibilityChanged(){if(document.visibilityState==='hidden')clearPrivate();else resumePrivacy()}
onMounted(()=>{void connectPrivacy();window.addEventListener('focus',resumePrivacy);document.addEventListener('visibilitychange',visibilityChanged)})
onBeforeUnmount(()=>{disposed=true;clearPrivate();privacySocket?.close();window.removeEventListener('focus',resumePrivacy);document.removeEventListener('visibilitychange',visibilityChanged)})
const states:Record<string,string>={PENDING:'待同意',ACCEPTED:'已同意',REJECTED:'已拒绝',COMPLETED:'已完成',CLOSED:'已结束',INVALID:'已失效',INVALIDATED:'已失效'}
function myDecision(item:Request){return item.requesterId===session.account?.userId?item.requesterDecision:item.recipientDecision}
</script>
<template>
  <details class="surface">
    <summary>同行成员与联系方式</summary><p class="privacy-note">
      仅双方同意后，可主动分享自己的微信或电话。退出、过期、拉黑或撤回后授权失效。
    </p><p
      v-if="status"
      class="success"
      role="status"
    >
      {{ status }}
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
      <b>{{ member.nickname || `成员 #${member.userId}` }}</b><span class="badge">{{ member.role==='OWNER'?'发布者':'同行者' }}</span><button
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
      <b>请求 #{{ item.requestId }} · {{ states[item.status] || item.status }}</b><div class="action-row">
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
