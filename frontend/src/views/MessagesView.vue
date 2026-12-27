<script setup lang="ts">
import { usePageScroll } from '../composables/usePageScroll'
import { computed, nextTick, onActivated, onDeactivated, onBeforeUnmount, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { apiClient } from '../api/client'
import { apiError } from '../composables/useCollection'
import { timeLabel } from '../api/types'
import { useSessionStore } from '../stores/session'
import { useRealtimeStore } from '../stores/realtime'
import BlockActions from '../components/BlockActions.vue'
import FeedbackState from '../components/FeedbackState.vue'
import TripContacts from '../components/TripContacts.vue'
import { useIdentityStore } from '../stores/identities'
import { useConversationStore, type Conversation } from '../stores/conversations'
interface Message { messageId: string; seq: string; kind: string; senderId: string; text?: string; createdAt: string; systemCode?: string }
usePageScroll()
const route = useRoute(), router = useRouter(), session = useSessionStore(), realtime = useRealtimeStore()
const conversationStore = useConversationStore()
const visibleCount = ref(20)
const conversations = computed(() => conversationStore.items.slice(0, visibleCount.value)), loading = computed(() => conversationStore.loading), error = computed(() => conversationStore.error)
const hasMore = computed(() => visibleCount.value < conversationStore.items.length)
async function load(more = false) { if (more) visibleCount.value += 20; else await conversationStore.refresh(true) }
void conversationStore.refresh()
const active = ref(true)
const id = computed(() => active.value && route.path.startsWith('/messages') ? String(route.params.conversationId || '') : '')
const current = computed(() => conversationStore.items.find(item => item.conversationId === id.value))
const identities = useIdentityStore()
function conversationTitle(item?: Conversation) {
  if (!item) return '同行沟通'
  if (item.kind === 'GROUP') return identities.routes[item.tripId || ''] || '行程群聊'
  return item.readOnlyReason === '当前无法私信' ? '同行私信' : identities.profiles[item.peerUserId || '']?.nickname || '同行私信'
}
function peerAvatar(item: Conversation) { return item.readOnlyReason === '当前无法私信' ? undefined : identities.profiles[item.peerUserId || '']?.avatarUrl }
watch(conversations, items => {
  for (const item of items) {
    if (item.kind === 'DIRECT' && item.peerUserId && item.readOnlyReason !== '当前无法私信') void identities.ensure('user', item.peerUserId)
    if (item.kind === 'GROUP' && item.tripId) void identities.ensure('trip', item.tripId)
  }
}, { immediate: true })
watch(current, item => {
  if (item?.peerUserId && item.readOnlyReason !== '当前无法私信') void identities.ensure('user', item.peerUserId)
  if (item?.kind === 'GROUP' && item.tripId) void identities.ensure('trip', item.tripId)
}, { immediate: true })
const following = ref(false), relationshipLoading = ref(false), followBusy = ref(false), relationshipRevision = ref(0)
let relationshipGeneration = 0
watch([() => current.value?.peerUserId, () => current.value?.readOnlyReason, relationshipRevision], async () => {
  const peer = current.value?.peerUserId, request = ++relationshipGeneration
  following.value = false
  relationshipLoading.value = false
  if (!peer || current.value?.readOnlyReason === '当前无法私信') return
  relationshipLoading.value = true
  try {
    const response = await apiClient.get<{ following: boolean }>(`/users/${peer}/relationship`)
    if (request === relationshipGeneration) following.value = response.data.following
  } catch (reason) { if (request === relationshipGeneration && (reason as { response?: { status?: number } }).response?.status !== 404) actionError.value = apiError(reason) }
  finally { if (request === relationshipGeneration) relationshipLoading.value = false }
}, { immediate: true })
async function toggleFollow() {
  const peer = current.value?.peerUserId
  if (!peer || followBusy.value || relationshipLoading.value) return
  const request = relationshipGeneration, nextFollowing = !following.value
  followBusy.value = true
  try {
    if (!nextFollowing) await apiClient.delete(`/me/follows/${peer}`)
    else await apiClient.put(`/me/follows/${peer}`)
    if (request === relationshipGeneration) following.value = nextFollowing
    await load()
  } catch (reason) { if (request === relationshipGeneration) actionError.value = apiError(reason) }
  finally { followBusy.value = false }
}
const messages = ref<Message[]>([]), messageLoading = ref(false), messageError = ref(''), actionError = ref(''), text = ref(''), sending = ref(false)
watch(messages, items => {
  if (current.value?.readOnlyReason === '当前无法私信') return
  for (const userId of new Set(items.filter(item => item.kind === 'TEXT' && item.senderId !== session.account?.userId).map(item => item.senderId))) if (userId) void identities.ensure('user', userId)
})
function senderName(userId: string) {
  if (userId === session.account?.userId) return '我'
  return current.value?.readOnlyReason === '当前无法私信' ? '同行者' : identities.profiles[userId]?.nickname || '同行者'
}
const chatBody = ref<HTMLElement | null>(null)
const cursor = ref<string | null>(null)
let generation = 0, pendingId = '', pendingText = '', pendingRequest = '', timer: ReturnType<typeof setTimeout> | undefined
let messageTasks: Promise<void> = Promise.resolve()
function queueMessages(task: () => Promise<void>) {
  const activeId = id.value, request = generation
  const queued = messageTasks.then(async () => {
    if (request === generation && activeId === id.value && active.value) await task()
  })
  messageTasks = queued.catch(() => {})
  return queued
}
async function scrollToBottom() {
  await nextTick()
  if (chatBody.value) chatBody.value.scrollTop = chatBody.value.scrollHeight
}
function loadMessages(more = false) { return queueMessages(() => fetchMessages(more)) }
async function fetchMessages(more = false) {
  if (!id.value) return
  const activeId = id.value, request = generation
  messageLoading.value = true; messageError.value = ''
  try {
    const response = await apiClient.get<{ items: Message[]; nextCursor: string | null }>(`/conversations/${encodeURIComponent(activeId)}/messages`, { params: more ? { cursor: cursor.value, beforeSeq: messages.value[0]?.seq } : undefined })
    if (request !== generation || id.value !== activeId) return
    messages.value = Array.from(new Map((more ? [...response.data.items, ...messages.value] : response.data.items).map(message => [message.seq, message])).values())
    cursor.value = response.data.nextCursor
    if (!more) void scrollToBottom()
    const latest = messages.value.at(-1)
    if (latest && document.visibilityState === 'visible') void apiClient.put<{ unreadCount: number }>(`/conversations/${encodeURIComponent(activeId)}/read`, { readSeq: latest.seq }).then(({ data }) => { if (request === generation) conversationStore.updateUnread(activeId, data.unreadCount) }).catch(() => {})
  } catch (reason) { if (request === generation) { messages.value = []; messageError.value = apiError(reason, true) } }
  finally { if (request === generation) messageLoading.value = false }
}
function syncMessages(clear = false) {
  if (clear) { generation++; messages.value = []; cursor.value = null; messageLoading.value = false }
  return queueMessages(() => fetchUpdates(clear))
}
async function fetchUpdates(clear: boolean) {
  const activeId = id.value, request = generation
  await conversationStore.refresh(clear)
  if (request !== generation || id.value !== activeId) return
  if (!id.value) return
  if (!current.value) { messages.value = []; cursor.value = null; messageError.value = '此会话不存在或你已无权访问。'; return }
  const afterSeq = messages.value.at(-1)?.seq
  if (!afterSeq) { await fetchMessages(); return }
  messageError.value = ''
  let next: string | null = null
  try {
    do {
      const response: { data: { items: Message[]; nextCursor: string | null } } = await apiClient.get(`/conversations/${encodeURIComponent(activeId)}/messages`, { params: { afterSeq, ...(next ? { cursor: next } : {}) } })
      if (request !== generation || id.value !== activeId) return
      messages.value = Array.from(new Map([...messages.value, ...response.data.items].map(message => [message.seq, message])).values())
      next = response.data.nextCursor
    } while (next)
    const latest = messages.value.at(-1)
    if (latest && document.visibilityState === 'visible') {
      const { data } = await apiClient.put<{ unreadCount: number }>(`/conversations/${encodeURIComponent(activeId)}/read`, { readSeq: latest.seq })
      if (request === generation) conversationStore.updateUnread(activeId, data.unreadCount)
    }
    await scrollToBottom()
  } catch (reason) { if (request === generation) { messages.value = []; messageError.value = apiError(reason) } }
}
const ready = computed(() => realtime.ready), connecting = computed(() => realtime.connecting), connection = computed(() => realtime.status)
function connect() { realtime.reconnect() }
const unsubscribeRealtime = realtime.subscribe(data => {
  if (!active.value) return
  if (data.type === 'session.ready' || data.type === 'session.refresh') void syncMessages()
  if (data.type === 'message.ack' && data.clientMessageId === pendingId && data.conversationId === id.value) {
    clearTimeout(timer); sending.value = false
    if (text.value.trim() === pendingText) text.value = ''
    pendingId = ''; void syncMessages()
  }
  if (data.type === 'error' && data.requestId === pendingRequest) { clearTimeout(timer); sending.value = false; actionError.value = data.message || '消息发送失败，请重试。' }
  if (data.type === 'conversation.changed' && (!data.conversationId || data.conversationId === id.value)) { if (!data.conversationId) relationshipRevision.value++; void syncMessages(!data.conversationId) }
  if (data.type === 'connection.lost' && sending.value) { clearTimeout(timer); sending.value = false; actionError.value = '连接已中断，内容已保留。恢复后可重试。' }
})
function send() {
  if (!ready.value || !current.value?.canSend || sending.value || !text.value.trim()) return
  const body = text.value.trim()
  if (body !== pendingText || !pendingId) { pendingText = body; pendingId = crypto.randomUUID() }
  pendingRequest = crypto.randomUUID(); sending.value = true; actionError.value = ''
  if (!realtime.send({ type: 'message.send', requestId: pendingRequest, conversationId: id.value, clientMessageId: pendingId, text: body })) { sending.value = false; actionError.value = '连接已中断，内容已保留。'; return }
  timer = setTimeout(() => { sending.value = false; actionError.value = '尚未收到服务端确认。内容已保留，重试会复用同一消息编号。' }, 12000)
}
watch(id, () => { generation++; messageLoading.value = false; messageError.value = ''; messages.value = []; cursor.value = null; text.value = ''; pendingId = ''; pendingText = ''; sending.value = false; clearTimeout(timer); void loadMessages() }, { immediate: true })
if (realtime.ready) void syncMessages()
onActivated(() => { active.value = true; void conversationStore.refresh() })
onDeactivated(() => { active.value = false; generation++; relationshipGeneration++; messages.value = []; clearTimeout(timer); sending.value = false })
onBeforeUnmount(() => { unsubscribeRealtime(); generation++; relationshipGeneration++; clearTimeout(timer) })
</script>

<template>
  <section class="page messages-page">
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
            <img
              v-if="peerAvatar(item)"
              class="avatar"
              :src="peerAvatar(item)!"
              alt=""
            ><span
              v-else
              class="avatar"
            >{{ item.kind === 'GROUP' ? '群' : conversationTitle(item).slice(0, 1) }}</span><div><b>{{ conversationTitle(item) }}</b><small>{{ item.lastVisibleMessage?.text || '暂无可见消息' }}</small></div><span
              v-if="item.unreadCount"
              class="count"
            >{{ item.unreadCount }}</span>
          </RouterLink>
        </TransitionGroup><button
          v-if="hasMore"
          class="text-button"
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
              <h2>{{ conversationTitle(current) }}</h2><small>{{ current?.kind === 'GROUP' ? '同行群聊' : '同行私信' }}</small>
              <RouterLink
                v-if="current?.kind === 'DIRECT' && current.peerUserId && current.readOnlyReason !== '当前无法私信'"
                class="text-button"
                :to="{ path: `/users/${current.peerUserId}/profile`, query: { returnTo: route.fullPath } }"
              >
                查看资料
              </RouterLink>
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
                  <small>{{ senderName(message.senderId) }} · {{ timeLabel(message.createdAt) }}</small><p>{{ message.kind === 'CARD' ? '联系方式卡片需单独授权查看，当前页面不展开私密内容。' : message.text }}</p>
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
            <p>{{ current?.kind === 'DIRECT' ? current.remainingDirectMessages === null ? '互相关注期间可继续聊天' : `关注前你还可以发送 ${current?.remainingDirectMessages ?? 0} 条私信。` : '群聊发言资格以服务端实时校验为准。' }}</p><span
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
