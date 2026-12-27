import { defineStore } from 'pinia'
import { ref, watch } from 'vue'
import { apiClient } from '../api/client'
import { apiError } from '../composables/useCollection'
import { useSessionStore } from './session'

export const useBlockStore = defineStore('blocks', () => {
  const session = useSessionStore()
  const userIds = ref<string[]>([]), loading = ref(false), initialized = ref(false), error = ref('')
  let generation = 0, fetchedAt = 0, inflight: Promise<void> | null = null
  async function refresh(force = false) {
    if (!session.account) return
    if (inflight) return inflight
    if (!force && initialized.value && Date.now() - fetchedAt < 30000) return
    const current = generation
    loading.value = true; error.value = ''
    const task = (async () => {
      try {
        let cursor: string | null = null
        const result: string[] = []
        do {
          const { data }: { data: { items: { userId: string }[]; nextCursor: string | null } } = await apiClient.get('/me/blocks', { params: { limit: 100, ...(cursor ? { cursor } : {}) } })
          if (current !== generation) return
          result.push(...data.items.map(item => item.userId)); cursor = data.nextCursor
        } while (cursor)
        if (current === generation) { userIds.value = result; initialized.value = true; fetchedAt = Date.now() }
      } catch (reason) { if (current === generation) { userIds.value = []; initialized.value = false; error.value = apiError(reason) } }
      finally { if (current === generation) { loading.value = false; inflight = null } }
    })()
    inflight = task
    return task
  }
  function clear() { generation++; fetchedAt = 0; inflight = null; userIds.value = []; initialized.value = false; loading.value = false; error.value = '' }
  function setBlocked(userId: string, blocked: boolean) { generation++; inflight = null; loading.value = false; initialized.value = true; error.value = ''; userIds.value = blocked ? [...new Set([...userIds.value, userId])] : userIds.value.filter(id => id !== userId); fetchedAt = 0 }
  watch(() => session.account?.userId, clear, { flush: 'sync' })
  return { userIds, loading, initialized, error, refresh, clear, setBlocked }
})
