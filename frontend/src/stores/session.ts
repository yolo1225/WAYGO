import { defineStore } from 'pinia'
import { ref } from 'vue'
import { apiClient } from '../api/client'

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
  }

  return { profile, ready, load, refresh, clear }
})
