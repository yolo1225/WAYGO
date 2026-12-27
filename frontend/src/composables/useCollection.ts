import axios from 'axios'
import { onActivated, onDeactivated, onScopeDispose, ref, shallowRef, watch } from 'vue'
import { cachedCollection, evictCollection, collectionTTL, fetchCollection, observeCollections, saveCollection } from './collectionCache'
import { apiClient } from '../api/client'
import type { Page } from '../api/types'

export function apiError(reason: unknown, unavailable = false): string {
  const error = reason as { response?: { status?: number; data?: { message?: string } } }
  if (error.response?.status === 401) return '登录状态已失效，请重新登录后继续。'
  if (error.response?.status === 403) return error.response.data?.message || '当前账号没有执行此操作的权限。'
  if (error.response?.status === 404) return '此资源不存在或你已无权访问。'
  if (unavailable && [404, 405, 501].includes(error.response?.status ?? 0)) return '此功能的服务接口尚未就绪，当前无法读取或保存真实数据。'
  return error.response?.data?.message || '暂时无法连接服务，请检查网络后重试。'
}

export function useCollection<T>(url: () => string) {
  const items = shallowRef<T[]>([])
  const loading = ref(false), refreshing = ref(false), error = ref(''), initialized = ref(false)
  const nextCursor = ref<string | null>(null)
  let generation = 0, target = '', active = true, disposed = false
  let scheduled: ReturnType<typeof setTimeout> | undefined
  function restore() {
    const entry = cachedCollection(target)
    items.value = entry ? entry.items as T[] : []
    nextCursor.value = entry?.nextCursor ?? null
    initialized.value = Boolean(entry); error.value = ''
  }
  async function load(more = false, force = true) {
    if (disposed || !active) return
    const targetUrl = url()
    if (target !== targetUrl) { generation++; target = targetUrl; restore() }
    if (!targetUrl) { items.value = []; nextCursor.value = null; initialized.value = true; loading.value = false; refreshing.value = false; return }
    const entry = cachedCollection(targetUrl)
    if (!more && !force && entry && !entry.dirty && Date.now() - entry.fetchedAt < collectionTTL) { restore(); return }
    if (more && (loading.value || !nextCursor.value)) return
    const current = ++generation
    loading.value = true; refreshing.value = initialized.value; error.value = ''
    try {
      const data = more
        ? (await apiClient.get<Page<T>>(targetUrl, { params: { cursor: nextCursor.value } })).data
        : await fetchCollection<T>(targetUrl, async () => (await apiClient.get<Page<T>>(targetUrl)).data)
      if (disposed || current !== generation || targetUrl !== url()) return
      if (!data) { schedule(); return }
      if (!Array.isArray(data.items)) throw new Error('Invalid list response')
      const result = more ? [...items.value, ...data.items] : data.items
      if (JSON.stringify(result) !== JSON.stringify(items.value)) items.value = result
      nextCursor.value = data.nextCursor; initialized.value = true
      saveCollection(targetUrl, items.value, data.nextCursor)
    } catch (reason) {
      if (axios.isCancel(reason)) return
      if (current === generation && !disposed) {
        const status = (reason as { response?: { status?: number } }).response?.status
        if (status && [401, 403, 404].includes(status)) { items.value = []; nextCursor.value = null; evictCollection(targetUrl) }
        error.value = apiError(reason, true)
      }
    } finally {
      if (current === generation) { loading.value = false; refreshing.value = false }
    }
  }
  function schedule() {
    clearTimeout(scheduled)
    scheduled = setTimeout(() => { if (active && !disposed) void load(false, false) }, 0)
  }
  const unsubscribe = observeCollections((prefix, clear) => {
    if (clear) { generation++; items.value = []; nextCursor.value = null; initialized.value = false; error.value = ''; loading.value = false; refreshing.value = false }
    else if (target.startsWith(prefix)) { generation++; loading.value = false; schedule() }
  })
  onDeactivated(() => { active = false; generation++; loading.value = false; refreshing.value = false; clearTimeout(scheduled) })
  onActivated(() => { active = true; void load(false, false) })
  onScopeDispose(() => { disposed = true; generation++; clearTimeout(scheduled); unsubscribe() })
  watch(url, value => { generation++; target = value; restore(); if (active) void load(false, false) }, { immediate: true, flush: 'sync' })
  function replaceItems(value: T[]) {
    generation++; loading.value = false; refreshing.value = false; items.value = value
  }
  return { items, loading, refreshing, initialized, error, nextCursor, load, replaceItems }
}
