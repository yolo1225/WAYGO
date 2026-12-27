import type { Page } from '../api/types'

interface Entry { items: unknown[]; nextCursor: string | null; fetchedAt: number; dirty: boolean }
const entries = new Map<string, Entry>()
const pending = new Map<string, Promise<Entry>>()
const revisions = new Map<string, number>()
const listeners = new Set<(prefix: string, clear: boolean) => void>()
let epoch = 0
export const collectionTTL = 30000
export function cacheableCollection(url: string) {
  return /^\/(trips\?|me\/trips\?|trip-drafts(?:\?|$)|me\/applications\?|notifications\?)/.test(url)
}
export function cachedCollection(url: string) { return entries.get(url) }
export function evictCollection(url: string) { entries.delete(url) }
export function observeCollections(listener: (prefix: string, clear: boolean) => void) {
  listeners.add(listener)
  return () => { listeners.delete(listener) }
}
export function invalidateCollection(prefix: string, notify = true) {
  for (const url of new Set([...entries.keys(), ...pending.keys()])) {
    if (!url.startsWith(prefix)) continue
    const entry = entries.get(url)
    if (entry) entry.dirty = true
    revisions.set(url, (revisions.get(url) || 0) + 1)
    pending.delete(url)
  }
  if (notify) for (const listener of listeners) listener(prefix, false)
}
export function clearCollections() {
  epoch++; entries.clear(); pending.clear(); revisions.clear()
  for (const listener of listeners) listener('', true)
}
export function saveCollection(url: string, items: unknown[], nextCursor: string | null) {
  if (!cacheableCollection(url)) return
  entries.delete(url)
  entries.set(url, { items, nextCursor, fetchedAt: Date.now(), dirty: false })
  // Bound memory for many combinations of discovery filters.
  if (entries.size > 60) entries.delete(entries.keys().next().value!)
}
export async function fetchCollection<T>(url: string, request: () => Promise<Page<T>>): Promise<Page<T> | null> {
  if (!cacheableCollection(url)) return request()
  let task = pending.get(url)
  if (!task) {
    const version = epoch, revision = revisions.get(url) || 0
    task = request().then(data => {
      if (!Array.isArray(data.items)) throw new Error('Invalid list response')
      if (version !== epoch || revision !== (revisions.get(url) || 0)) throw new StaleCollection()
      saveCollection(url, data.items, data.nextCursor)
      return entries.get(url)!
    })
    pending.set(url, task)
    void task.finally(() => { if (pending.get(url) === task) pending.delete(url) }).catch(() => {})
  }
  try { return await task as Page<T> } catch (error) { if (error instanceof StaleCollection) return null; throw error }
}
class StaleCollection extends Error {}

export function markCachedNoticesRead(ids: Set<string>, readAt: string, throughId?: string) {
  invalidateCollection('/notifications', false)
  for (const [url, entry] of entries) {
    if (!url.startsWith('/notifications?')) continue
    entry.items = entry.items.map(value => {
      const item = value as { notificationId: string; readAt: string | null }
      return (ids.has(item.notificationId) || throughId && BigInt(item.notificationId) <= BigInt(throughId)) ? { ...item, readAt } : item
    }).filter(value => !url.includes('unreadOnly=true') || !(value as { readAt: string | null }).readAt)
    entry.dirty = true
  }
}

export function restoreCachedNotice(notice: { notificationId: string; readAt: string | null }) {
  for (const [url, entry] of entries) {
    if (!url.startsWith('/notifications?')) continue
    const index = entry.items.findIndex(value => (value as typeof notice).notificationId === notice.notificationId)
    if (index >= 0) entry.items = entry.items.map((value, i) => i === index ? notice : value)
    else if (url.includes('unreadOnly=true')) entry.items = [notice, ...entry.items].sort((a, b) => BigInt((a as typeof notice).notificationId) > BigInt((b as typeof notice).notificationId) ? -1 : 1)
    entry.dirty = true
  }
}
