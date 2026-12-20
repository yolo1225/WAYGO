import { defineStore } from 'pinia'
import { ref } from 'vue'
import { apiClient } from '../api/client'

export const useNotificationStore = defineStore('notifications', () => {
  const unreadCount = ref<number | null>(null)
  let generation = 0

  async function refresh() {
    const current = ++generation
    try {
      const { data } = await apiClient.get<{ unreadCount?: number }>('/notifications', { params: { unreadOnly: true } })
      if (current === generation) unreadCount.value = typeof data.unreadCount === 'number' ? data.unreadCount : null
    } catch {
      if (current === generation) unreadCount.value = null
    }
  }

  function clear() {
    generation++
    unreadCount.value = null
  }

  return { unreadCount, refresh, clear }
})
