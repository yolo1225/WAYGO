import { defineStore } from 'pinia'
import { ref } from 'vue'
import { apiClient, clearCsrfToken } from '../api/client'

export interface Profile {
  userId: string
  nickname: string | null
  school: string | null
  college: string | null
  gender: string | null
  avatarUrl: string | null
  email: string
  emailVerified: boolean
  profileComplete: boolean
}

export function clearWaygoStorage() {
  for (const storage of [localStorage, sessionStorage]) {
    for (let i = storage.length - 1; i >= 0; i--) {
      const key = storage.key(i)
      if (key?.startsWith('waygo.')) storage.removeItem(key)
    }
  }
}

export const useSessionStore = defineStore('session', () => {
  const profile = ref<Profile | null>(null)
  const ready = ref(false)

  async function load() {
    try {
      const response = await apiClient.get<Profile>('/me')
      profile.value = response.data
    } catch {
      profile.value = null
    } finally {
      ready.value = true
    }
  }

  async function refresh() {
    const response = await apiClient.get<Profile>('/me')
    profile.value = response.data
    ready.value = true
    return response.data
  }

  function clear() {
    profile.value = null
    ready.value = true
    clearCsrfToken()
    clearWaygoStorage()
  }

  return { profile, ready, load, refresh, clear }
})
