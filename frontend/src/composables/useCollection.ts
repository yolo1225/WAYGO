import axios from 'axios'
import { onScopeDispose, ref, shallowRef, watch } from 'vue'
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
  const loading = ref(false)
  const error = ref('')
  const initialized = ref(false)
  const nextCursor = ref<string | null>(null)
  let generation = 0
  let controller: AbortController | null = null

  async function load(more = false) {
    controller?.abort()
    controller = new AbortController()
    const current = ++generation
    const targetUrl = url()
    loading.value = true
    error.value = ''
    if (!targetUrl) {
      items.value = []
      nextCursor.value = null
      initialized.value = true
      loading.value = false
      return
    }
    try {
      const response = await apiClient.get<Page<T>>(targetUrl, {
        params: more ? { cursor: nextCursor.value } : undefined,
        signal: controller.signal,
      })
      if (current !== generation) return
      if (!Array.isArray(response.data.items)) throw new Error('Invalid list response')
      items.value = more ? [...items.value, ...response.data.items] : response.data.items
      nextCursor.value = response.data.nextCursor
      initialized.value = true
    } catch (reason) {
      if (axios.isCancel(reason)) return
      if (current === generation) {
        const status = (reason as { response?: { status?: number } }).response?.status
        if (status && [401, 403, 404].includes(status)) { items.value = []; nextCursor.value = null }
        error.value = apiError(reason, true)
      }
    } finally {
      if (current === generation) loading.value = false
    }
  }

  onScopeDispose(() => controller?.abort())
  watch(url, () => { void load() }, { immediate: true })
  return { items, loading, initialized, error, nextCursor, load }
}

