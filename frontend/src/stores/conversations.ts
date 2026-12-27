import { defineStore } from 'pinia'
import { computed, ref, watch } from 'vue'
import { apiClient } from '../api/client'
import type { Page } from '../api/types'
import { apiError } from '../composables/useCollection'
import { useSessionStore } from './session'

export interface Conversation { conversationId: string; kind: string; peerUserId?: string; unreadCount: number; lastVisibleMessage: { text?: string } | null; canSend: boolean; remainingDirectMessages: number | null; tripId?: string; readOnlyReason?: string }

export const useConversationStore = defineStore('conversations', () => {
  const session = useSessionStore()
  const items = ref<Conversation[]>([]), loading = ref(false), initialized = ref(false), error = ref('')
  const unreadCount = computed(() => initialized.value && !error.value ? items.value.reduce((total, item) => total + Math.max(0, item.unreadCount || 0), 0) : null)
  let generation = 0, fetchedAt = 0, inflight: Promise<void> | null = null, refreshAgain = false
  async function refresh(force = false): Promise<void> {
    if (!session.account?.profileComplete) return
    if (inflight) { if (force) refreshAgain = true; return inflight }
    if (!force && Date.now() - fetchedAt < 10000) return
    const current = generation
    loading.value = true; error.value = ''
    const task = (async () => {
      try {
        const result: Conversation[] = []
        let cursor: string | null = null
        do {
          const { data }: { data: Page<Conversation> } = await apiClient.get('/conversations', { params: { limit: 100, ...(cursor ? { cursor } : {}) } })
          if (current !== generation) return
          result.push(...data.items); cursor = data.nextCursor
        } while (cursor)
        if (current === generation) { items.value = result; initialized.value = true; fetchedAt = Date.now() }
      } catch (reason) {
        if (current === generation) {
          error.value = apiError(reason)
          const code = (reason as { response?: { status?: number } }).response?.status
          if (code && [401, 403].includes(code)) items.value = []
        }
      } finally {
        if (current === generation) {
          loading.value = false; inflight = null
          if (refreshAgain) { refreshAgain = false; void refresh(true) }
        }
      }
    })()
    inflight = task
    return task
  }
  function clear() { generation++; inflight = null; refreshAgain = false; fetchedAt = 0; items.value = []; error.value = ''; initialized.value = false; loading.value = false }
  function updateUnread(conversationId: string, count: number) {
    items.value = items.value.map(item => item.conversationId === conversationId ? { ...item, unreadCount: count } : item)
  }
  watch(() => session.account?.userId, clear, { flush: 'sync' })
  return { items, loading, initialized, error, unreadCount, refresh, clear, updateUnread }
})
