<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { apiClient } from '../api/client'
import { apiError, useCollection } from '../composables/useCollection'
import { timeLabel } from '../api/types'
import { useSessionStore } from '../stores/session'
import { useNotificationStore } from '../stores/notifications'
import BlockActions from '../components/BlockActions.vue'
import FeedbackState from '../components/FeedbackState.vue'
import TripContacts from '../components/TripContacts.vue'
interface Conversation { conversationId: string; kind: string; peerUserId?: string; unreadCount: number; lastVisibleMessage: { text?: string } | null; canSend: boolean; remainingDirectMessages: number | null; tripId?: string; readOnlyReason?: string }
interface Message { messageId: string; seq: string; kind: string; senderId: string; text?: string; createdAt: string; systemCode?: string }
const route = useRoute(), router = useRouter(), session = useSessionStore(), notifications = useNotificationStore()
const { items: conversations, loading, error, load, nextCursor } = useCollection<Conversation>(() => '/conversations')
const id = computed(() => String(route.params.conversationId || ''))
const current = computed(() => conversations.value.find(item => item.conversationId === id.value))
const following = ref(false), relationshipLoading = ref(false), followBusy = ref(false)
watch(() => current.value?.peerUserId, async peer => {
  following.value = false
  relationshipLoading.value = false
  if (!peer) return
  relationshipLoading.value = true
  try {
    const response = await apiClient.get<{ following: boolean }>(`/users/${peer}/relationship`)
    if (current.value?.peerUserId === peer) following.value = response.data.following
  } catch (reason) { if (current.value?.peerUserId === peer && (reason as { response?: { status?: number } }).response?.status !== 404) actionError.value = apiError(reason) }
  finally { if (current.value?.peerUserId === peer) relationshipLoading.value = false }
}, { immediate: true })
async function toggleFollow() {
  const peer = current.value?.peerUserId
  if (!peer || followBusy.value) return
  followBusy.value = true
  try {
    if (following.value) await apiClient.delete(`/me/follows/${peer}`)
    else await apiClient.put(`/me/follows/${peer}`)
    if (current.value?.peerUserId === peer) following.value = !following.value
    await load()
  } catch (reason) { actionError.value = apiError(reason) }
  finally { followBusy.value = false }
}
const messages = ref<Message[]>([]), messageLoading = ref(false), messageError = ref(''), actionError = ref(''), text = ref(''), ready = ref(false), sending = ref(false), connection = ref('尚未连接实时消息服务'), connecting = ref(false)
const chatBody = ref<HTMLElement | null>(null)
const cursor = ref<string | null>(null)
let socket: WebSocket | null = null, generation = 0, connectionGeneration = 0, disposed = false, pendingId = '', pendingText = '', pendingRequest = '', timer: ReturnType<typeof setTimeout> | undefined
async function scrollToBottom() {
  await nextTick()
  if (chatBody.value) chatBody.value.scrollTop = chatBody.value.scrollHeight
}
async function loadMessages(more = false) {
  if (!id.value) return
  const activeId = id.value, request = ++generation
  messageLoading.value = true; messageError.value = ''
  if (!more) messages.value = []
  try {
    const response = await apiClient.get<{ items: Message[]; nextCursor: string | null }>(`/conversations/${encodeURIComponent(activeId)}/messages`, { params: more ? { cursor: cursor.value, beforeSeq: messages.value[0]?.seq } : undefined })
    if (request !== generation || id.value !== activeId) return
    messages.value = Array.from(new Map((more ? [...response.data.items, ...messages.value] : response.data.items).map(message => [message.seq, message])).values())
    cursor.value = response.data.nextCursor
    if (!more) void scrollToBottom()
    const latest = messages.value.at(-1)
    if (latest) void apiClient.put(`/conversations/${encodeURIComponent(activeId)}/read`, { readSeq: latest.seq }).catch(() => {})
  } catch (reason) { if (request === generation) { messages.value = []; messageError.value = apiError(reason, true) } }
  finally { if (request === generation) messageLoading.value = false }
}
async function syncMessages(clear = false) {
  if (clear) messages.value = []
  await load()
  if (!id.value) return
  if (!current.value) { messages.value = []; cursor.value = null; messageError.value = '此会话不存在或你已无权访问。'; return }
  const afterSeq = messages.value.at(-1)?.seq
  if (!afterSeq) { await loadMessages(); return }
  const activeId = id.value, request = ++generation
  let next: string | null = null
  try {
    do {
      const response: { data: { items: Message[]; nextCursor: string | null } } = await apiClient.get(`/conversations/${encodeURIComponent(activeId)}/messages`, { params: { afterSeq, ...(next ? { cursor: next } : {}) } })
      if (request !== generation || id.value !== activeId) return
      messages.value = Array.from(new Map([...messages.value, ...response.data.items].map(message => [message.seq, message])).values())
      next = response.data.nextCursor
    } while (next)
    const latest = messages.value.at(-1)
    if (latest) await apiClient.put(`/conversations/${encodeURIComponent(activeId)}/read`, { readSeq: latest.seq })
    await scrollToBottom()
  } catch (reason) { if (request === generation) { messages.value = []; messageError.value = apiError(reason) } }
}
async function connect() {
  const attempt = ++connectionGeneration
  socket?.close(); ready.value = false; connecting.value = true; connection.value = '正在连接实时消息服务…'
  try {
    const csrf = await apiClient.get<{ token: string }>('/auth/csrf')
    if (disposed || attempt !== connectionGeneration) return
    const ws = new WebSocket(`${location.protocol === 'https:' ? 'wss:' : 'ws:'}//${location.host}/ws/v1`)
    socket = ws
    ws.onopen = () => ws.send(JSON.stringify({ type: 'session.init', csrfToken: csrf.data.token }))
    ws.onmessage = event => {
      if (socket !== ws) return
      let data: Record<string, string>
      try { data = JSON.parse(event.data) } catch { return }
      if (data.type === 'session.ready') { ready.value = true; connecting.value = false; connection.value = '实时服务已连接'; void syncMessages() }
      if (data.type === 'notifications.changed') { void notifications.refresh() }
      if (data.type === 'message.ack' && data.clientMessageId === pendingId && data.conversationId === id.value) { clearTimeout(timer); sending.value = false; if (text.value.trim() === pendingText) text.value = ''; pendingId = ''; void loadMessages(); void load() }
      if (data.type === 'error' && data.requestId === pendingRequest) { clearTimeout(timer); sending.value = false; actionError.value = data.message || '消息发送失败，请重试。' }
      if (data.type === 'conversation.changed') { void syncMessages(!data.conversationId) }
    }
    ws.onclose = () => { if (socket === ws) { ready.value = false; connecting.value = false; sending.value = false; connection.value = '实时消息服务暂不可用，可重试连接。' } }
    ws.onerror = () => { if (socket === ws) { ready.value = false; connecting.value = false; connection.value = '实时消息服务暂不可用，可重试连接。' } }
  } catch (reason) { if (!disposed && attempt === connectionGeneration) { connecting.value = false; connection.value = apiError(reason, true) } }
}
function send() {
  if (!ready.value || socket?.readyState !== WebSocket.OPEN || !current.value?.canSend || sending.value || !text.value.trim()) return
  const body = text.value.trim()
  if (body !== pendingText || !pendingId) { pendingText = body; pendingId = crypto.randomUUID() }
  pendingRequest = crypto.randomUUID(); sending.value = true; actionError.value = ''
  socket?.send(JSON.stringify({ type: 'message.send', requestId: pendingRequest, conversationId: id.value, clientMessageId: pendingId, text: body }))
  timer = setTimeout(() => { sending.value = false; actionError.value = '尚未收到服务端确认。内容已保留，重试会复用同一消息编号。' }, 12000)
}
watch(id, () => { generation++; messages.value = []; cursor.value = null; text.value = ''; pendingId = ''; pendingText = ''; sending.value = false; clearTimeout(timer); void loadMessages() }, { immediate: true })
void connect()
onBeforeUnmount(() => { disposed = true; connectionGeneration++; generation++; socket?.close(); socket = null; clearTimeout(timer) })
</script>

<template>
  <section class="page">
    <header class="content-head">
      <div>
        <p class="eyebrow">
          STAY CONNECTED
        </p><h1>消息</h1>
      </div><RouterLink
        class="button outline"
        to="/notifications"
      >
        查看通知
      </RouterLink>
    </header><div
      class="message-frame"
      :class="{ 'has-conversation': id }"
    >
      <aside class="conversation-list">
        <h2>会话</h2><FeedbackState
          v-if="loading && !conversations.length || error || !conversations.length"
          :loading="loading"
          :error="error"
          title="还没有会话"
          description="从行程详情咨询发布者，即可开始沟通。"
          @retry="load()"
        /><TransitionGroup
          name="list"
          tag="div"
        >
          <RouterLink
            v-for="item in conversations"
            :key="item.conversationId"
            class="conversation"
            :class="{ active: id === item.conversationId }"
            :to="`/messages/${item.conversationId}`"
          >
            <span class="avatar">{{ item.kind === 'GROUP' ? '群' : '聊' }}</span><div><b>{{ item.kind === 'GROUP' ? '行程群聊' : '同行私信' }} #{{ item.conversationId }}</b><small>{{ item.lastVisibleMessage?.text || '暂无可见消息' }}</small></div><span
              v-if="item.unreadCount"
              class="count"
            >{{ item.unreadCount }}</span>
          </RouterLink>
        </TransitionGroup><button
          v-if="nextCursor"
          class="text-button"
          :disabled="loading"
          @click="load(true)"
        >
          更多会话
        </button>
      </aside><div class="chat">
        <template v-if="id">
          <header class="chat-head">
            <RouterLink
              class="icon-button mobile-back"
              to="/messages"
              aria-label="返回会话列表"
            >
              ←
            </RouterLink><div class="chat-identity">
              <h2>{{ current?.kind === 'GROUP' ? '行程群聊' : '同行私信' }}</h2><small>会话 #{{ id }}</small>
            </div>
            <button
              v-if="current?.kind === 'DIRECT' && current.peerUserId && current.readOnlyReason !== '当前无法私信'"
              type="button"
              class="button outline"
              :disabled="followBusy || relationshipLoading"
              @click="toggleFollow"
            >
              {{ following ? '取消关注' : '关注' }}
            </button>
            <BlockActions
              v-if="current?.kind === 'DIRECT' && current.peerUserId"
              :key="current.peerUserId"
              :user-id="current.peerUserId"
              @changed="syncMessages(true)"
            />
          </header><div
            v-if="current?.tripId"
            class="chat-context"
          >
            <RouterLink :to="`/trips/${current.tripId}`">
              查看关联行程 →
            </RouterLink>
          </div><div
            ref="chatBody"
            class="chat-body"
          >
            <FeedbackState
              v-if="messageLoading && !messages.length || messageError || !messages.length"
              :loading="messageLoading"
              :error="messageError"
              title="暂无可见消息"
              @retry="loadMessages()"
            /><button
              v-if="cursor"
              class="text-button"
              :disabled="messageLoading"
              @click="loadMessages(true)"
            >
              加载更早消息
            </button><TransitionGroup
              name="message"
              tag="div"
              class="message-stack"
            >
              <template
                v-for="message in messages"
                :key="message.messageId"
              >
                <p
                  v-if="message.kind === 'SYSTEM'"
                  class="system-msg"
                >
                  行程或成员状态发生变化，请查看最新行程安排。
                </p><div
                  v-else
                  class="message"
                  :class="{ outgoing: message.senderId === session.account?.userId }"
                >
                  <small>{{ message.senderId === session.account?.userId ? '我' : `成员 #${message.senderId}` }} · {{ timeLabel(message.createdAt) }}</small><p>{{ message.kind === 'CARD' ? '联系方式卡片需单独授权查看，当前页面不展开私密内容。' : message.text }}</p>
                  <button
                    v-if="message.kind === 'TEXT' && message.senderId !== session.account?.userId"
                    type="button"
                    class="text-button message-report"
                    @click="router.push({ path: '/my-reports', query: { targetKind: 'MESSAGE', targetId: message.messageId } })"
                  >
                    举报这条消息
                  </button>
                </div>
              </template>
            </TransitionGroup>
          </div><div class="quota">
            <p>{{ current?.kind === 'DIRECT' ? current.remainingDirectMessages === null ? '互相关注期间可继续聊天' : `你还可发送 ${current?.remainingDirectMessages ?? 0} 条私信，额度不会因更换行程重置。` : '群聊发言资格以服务端实时校验为准。' }}</p><span
              class="connection-pill"
              :class="ready ? 'is-ready' : connecting ? 'is-connecting' : 'is-error'"
              role="status"
            ><i aria-hidden="true" />{{ connection }}</span><button
              v-if="!ready && !connecting"
              class="text-button"
              @click="connect"
            >
              重新连接
            </button><p v-if="current && !current.canSend">
              {{ current.readOnlyReason || '当前会话仅可阅读。' }}
            </p><p
              v-if="actionError"
              class="form-error"
              role="alert"
            >
              {{ actionError }}
            </p>
          </div><form
            class="compose"
            @submit.prevent="send"
          >
            <input
              v-model="text"
              aria-label="消息内容"
              maxlength="2000"
              placeholder="输入消息…"
              :disabled="sending || !current?.canSend"
            ><button
              class="button primary"
              :disabled="sending || !ready || !current?.canSend || !text.trim()"
            >
              {{ sending ? '等待确认…' : '发送' }}
            </button>
          </form>
        </template><FeedbackState
          v-else
          title="选择一个会话"
          description="在左侧选择私信或行程群聊，查看沟通内容。"
        />
      </div>
    </div>
    <TripContacts
      v-if="current?.kind === 'GROUP' && current?.tripId"
      :key="id"
      :trip-id="current?.tripId"
    />
  </section>
</template>

<style scoped>
.message-report { min-height: 44px; margin-top: 4px; padding-inline: 4px; font-size: 12px; }
</style>




<style scoped>
.chat-head { flex-wrap: wrap; }
.chat-identity { flex: 1; min-inline-size: 90px; }
</style>
