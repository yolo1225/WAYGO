import { computed, shallowRef } from 'vue'
import { apiClient } from '../api/client'

// This boundary owns all provider data. Callers must not persist provider IDs or coordinates.
export interface PlaceSuggestion {
  key: string
  name: string
  source: 'local' | 'amap'
  placeId?: string
  district?: string
  address?: string
  position?: [number, number]
}
interface AutoComplete {
  search(keyword: string, callback: (status: string, result: { tips?: unknown[] }) => void): void
}
interface AMapInstance {
  on(event: string, listener: () => void): void
  destroy(): void
}
interface AMapSDK {
  AutoComplete: new (options: { datatype: string }) => AutoComplete
  Map: new (element: HTMLElement, options: { center: [number, number]; zoom: number }) => AMapInstance
  Marker: new (options: { position: [number, number] }) => { setMap(map: AMapInstance): void }
}
type AMapWindow = Window & {
  AMap?: AMapSDK
  _AMapSecurityConfig?: { securityJsCode: string }
  [callback: `waygoAMap${number}`]: (() => void) | undefined
}
interface BrowserSettings { enabled: boolean; webKey: string; securityCode: string }
const config = shallowRef<BrowserSettings>({ enabled: false, webKey: '', securityCode: '' })
export const amapEnabled = computed(() => config.value.enabled)
let configTask: Promise<void> | undefined
export function initializePlaces(): Promise<void> {
  if (configTask) return configTask
  const task = apiClient.get<{ amap: BrowserSettings }>('/client-config', { timeout: 3000 }).then(({ data }) => {
    const settings = data.amap
    if (settings?.enabled === true && typeof settings.webKey === 'string' && settings.webKey.trim()
      && typeof settings.securityCode === 'string' && settings.securityCode.trim()) {
      config.value = { enabled: true, webKey: settings.webKey, securityCode: settings.securityCode }
    }
  })
  configTask = task
  void task.catch(() => { if (configTask === task) configTask = undefined })
  return task
}
let sdkTask: Promise<AMapSDK> | undefined
let attempt = 0
function loadSDK(): Promise<AMapSDK> {
  if (!amapEnabled.value) return Promise.reject(new Error('高德服务未启用'))
  if (sdkTask) return sdkTask
  const host = window as unknown as AMapWindow
  host._AMapSecurityConfig = { securityJsCode: config.value.securityCode }
  const task = new Promise<AMapSDK>((resolve, reject) => {
    const script = document.createElement('script')
    const callback = `waygoAMap${++attempt}` as const
    const cleanup = () => { clearTimeout(timeout); delete host[callback]; script.onerror = null }
    const fail = () => { cleanup(); script.remove(); reject(new Error('高德服务暂不可用')) }
    const timeout = setTimeout(fail, 10000)
    host[callback] = () => {
      cleanup()
      if (host.AMap?.AutoComplete) resolve(host.AMap)
      else { script.remove(); reject(new Error('高德服务暂不可用')) }
    }
    script.async = true
    script.referrerPolicy = 'strict-origin-when-cross-origin'
    const query = new URLSearchParams({ v: '2.0', key: config.value.webKey, plugin: 'AMap.AutoComplete', callback })
    script.src = `https://webapi.amap.com/maps?${query}`
    script.onerror = fail
    document.head.append(script)
  })
  sdkTask = task
  void task.catch(() => { if (sdkTask === task) sdkTask = undefined })
  return task
}
function string(value: unknown) { return typeof value === 'string' ? value.trim() : '' }
function suggestion(value: unknown, index: number): PlaceSuggestion | null {
  if (!value || typeof value !== 'object') return null
  const item = value as Record<string, unknown>, name = string(item.name)
  if (!name) return null
  let position: [number, number] | undefined
  if (item.location && typeof item.location === 'object' && !Array.isArray(item.location)) {
    const point = item.location as { lng?: number; lat?: number }
    if (typeof point.lng === 'number' && typeof point.lat === 'number'
      && Number.isFinite(point.lng) && Number.isFinite(point.lat)
      && Math.abs(point.lng) <= 180 && Math.abs(point.lat) <= 90) position = [point.lng, point.lat]
  }
  return { key: `amap-${index}`, source: 'amap', name, district: string(item.district), address: string(item.address), position }
}
export async function searchAMap(keyword: string): Promise<PlaceSuggestion[]> {
  const sdk = await loadSDK()
  return new Promise((resolve, reject) => {
    const timeout = setTimeout(() => reject(new Error('高德地点联想超时')), 5000)
    try {
      new sdk.AutoComplete({ datatype: 'poi' }).search(keyword, (status, result) => {
        clearTimeout(timeout)
        if (status === 'no_data') { resolve([]); return }
        if (status !== 'complete') { reject(new Error('高德地点联想暂不可用')); return }
        resolve((Array.isArray(result?.tips) ? result.tips : []).slice(0, 6)
          .map(suggestion).filter((item): item is PlaceSuggestion => !!item))
      })
    } catch { clearTimeout(timeout); reject(new Error('高德地点联想暂不可用')) }
  })
}
// Abort releases the map even if the provider never emits a completion event.
export async function mountPlaceMap(element: HTMLElement, position: [number, number], signal: AbortSignal): Promise<void> {
  const sdk = await loadSDK()
  if (signal.aborted) return
  const map = new sdk.Map(element, { center: position, zoom: 16 })
  const destroy = () => { map.destroy() }
  signal.addEventListener('abort', destroy, { once: true })
  try {
    new sdk.Marker({ position }).setMap(map)
    await new Promise<void>((resolve, reject) => {
      const finish = (error?: Error) => {
        clearTimeout(timeout); signal.removeEventListener('abort', aborted)
        if (error) reject(error); else resolve()
      }
      const aborted = () => finish()
      const timeout = setTimeout(() => finish(new Error('地图加载超时')), 10000)
      signal.addEventListener('abort', aborted, { once: true })
      map.on('complete', () => finish())
    })
  } catch {
    signal.removeEventListener('abort', destroy); destroy()
    throw new Error('地图暂不可用')
  }
}
