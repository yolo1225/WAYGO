import { defineStore } from 'pinia'
import { ref, watch } from 'vue'
import { apiClient } from '../api/client'
import type { PublicProfile, Trip } from '../api/types'
import { useSessionStore } from './session'

/** Display-only, session-scoped data. Authorization always remains on the server. */
export const useIdentityStore = defineStore('identities', () => {
  const profiles = ref<Record<string, PublicProfile | null>>({})
  const routes = ref<Record<string, string>>({})
  const session = useSessionStore()
  let generation = 0
  const inflight = new Map<string, Promise<void>>()
  const fetchedAt = new Map<string, number>()
  async function ensure(kind: 'user' | 'trip', id: string) {
    const key = `${kind}:${id}`, current = generation
    if (Date.now() - (fetchedAt.get(key) || 0) < 30000) return
    if (inflight.has(key)) return inflight.get(key)
    const task = (async () => {
      try {
        if (kind === 'user') {
          const { data } = await apiClient.get<PublicProfile>(`/users/${encodeURIComponent(id)}/profile`)
          if (current === generation) profiles.value = { ...profiles.value, [id]: data }
        } else {
          const { data } = await apiClient.get<Trip>(`/trips/${encodeURIComponent(id)}`)
          if (current === generation) routes.value = { ...routes.value, [id]: `${data.origin.text} → ${data.destination.text}` }
        }
        if (current === generation) fetchedAt.set(key, Date.now())
      } catch (reason) {
        if (current === generation) {
          if (kind === 'user') profiles.value = { ...profiles.value, [id]: null }
          else routes.value = { ...routes.value, [id]: '' }
          if ((reason as { response?: { status?: number } }).response?.status === 404) fetchedAt.set(key, Date.now())
        }
      } finally { if (current === generation) inflight.delete(key) }
    })()
    inflight.set(key, task)
    return task
  }
  function clear() { generation++; profiles.value = {}; routes.value = {}; inflight.clear(); fetchedAt.clear() }
  watch(() => session.account?.userId, clear, { flush: 'sync' })
  return { profiles, routes, ensure, clear }
})
