import { defineStore } from 'pinia'
import { ref } from 'vue'
import { apiClient, clearCsrfToken } from '../api/client'

interface SignedInAccount {
  userId: string
  profileComplete: boolean
}

export interface Profile extends SignedInAccount {
  roles: string[]
  permissions: string[]
  nickname: string | null
  school: string | null
  college: string | null
  gender: string | null
  avatarUrl: string | null
  email: string
  emailVerified: boolean
}

type EditableProfile = Pick<Profile, 'nickname' | 'school' | 'college' | 'gender'>

export function clearWaygoStorage() {
  for (const storage of [localStorage, sessionStorage]) {
    for (let i = storage.length - 1; i >= 0; i--) {
      const key = storage.key(i)
      if (key?.startsWith('waygo.')) storage.removeItem(key)
    }
  }
}

export const useSessionStore = defineStore('session', () => {
  const account = ref<SignedInAccount | null>(null)
  const profile = ref<Profile | null>(null)
  const ready = ref(false)
  const avatarRevision = ref(0)
  let generation = 0

  async function load() {
    const current = generation
    try {
      await refresh()
    } catch {
      // The API client clears expired sessions. Keep the last profile on transport errors.
    } finally {
      if (current === generation) ready.value = true
    }
  }

  async function refresh() {
    const current = generation
    const response = await apiClient.get<Profile>('/me')
    if (current === generation) {
      updateProfile(response.data)
      ready.value = true
    }
    return response.data
  }

  async function login(email: string, password: string) {
    const { data } = await apiClient.post<SignedInAccount>('/auth/login', { email, password })
    clear()
    account.value = { userId: data.userId, profileComplete: data.profileComplete }
    return data
  }

  async function logout() {
    await apiClient.post('/auth/logout')
    clear()
  }

  async function saveProfile(fields: EditableProfile) {
    const current = generation
    const { data } = await apiClient.patch<Profile>('/me/profile', fields)
    if (current === generation) updateProfile(data)
  }

  function updateProfile(data: Profile) {
    profile.value = data
    account.value = { userId: data.userId, profileComplete: data.profileComplete }
  }

  function updateAvatar(userId: string, avatarUrl: string) {
    if (account.value?.userId !== userId || profile.value?.userId !== userId) return
    profile.value = { ...profile.value, avatarUrl }
    avatarRevision.value++
  }

  function clear() {
    generation++
    account.value = null
    profile.value = null
    avatarRevision.value = 0
    ready.value = true
    clearCsrfToken()
    clearWaygoStorage()
  }

  return { account, profile, ready, avatarRevision, load, refresh, login, logout, saveProfile, updateAvatar, clear }
})
