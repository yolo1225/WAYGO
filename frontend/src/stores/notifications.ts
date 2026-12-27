import { defineStore } from 'pinia'
import { ref } from 'vue'
import { apiClient } from '../api/client'

export const useNotificationStore = defineStore('notifications', () => {
  const unreadCount = ref<number | null>(null)
  let generation = 0
  let inflight: Promise<void> | null = null
  let lastFetchedAt = 0

  async function refresh(force = false) {
    if (!force && inflight) return inflight
    if (!force && Date.now() - lastFetchedAt < 3000) return
    const current = ++generation
    const task = (async () => {
      try {
        const { data } = await apiClient.get<{ unreadCount?: number }>('/notifications', { params: { unreadOnly: true } })
        if (current === generation) {
          unreadCount.value = typeof data.unreadCount === 'number' ? data.unreadCount : null
          lastFetchedAt = Date.now()
        }
      } catch {
        if (current === generation) unreadCount.value = null
      } finally {
        if (current === generation) inflight = null
      }
    })()
    inflight = task
    return task
  }

  function optimisticRead(count: number) {
    generation++; inflight = null; lastFetchedAt = 0
    if (unreadCount.value !== null) unreadCount.value = Math.max(0, unreadCount.value - count)
  }

  function clear() {
    generation++
    inflight = null
    lastFetchedAt = 0
    unreadCount.value = null
  }

  return { unreadCount, refresh, clear, optimisticRead }
})
