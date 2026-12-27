import { defineStore } from 'pinia'
import { ref } from 'vue'
import { apiClient } from '../api/client'
import { useSessionStore } from './session'

export type RealtimeFrame = Record<string, string>
export const useRealtimeStore = defineStore('realtime', () => {
  const session = useSessionStore()
  const ready = ref(false), connecting = ref(false), status = ref('尚未连接实时消息服务')
  const listeners = new Set<(frame: RealtimeFrame) => void>()
  let socket: WebSocket | null = null, owner = '', generation = 0, attempts = 0, hiddenAt = 0
  let retry: ReturnType<typeof setTimeout> | undefined, handshake: ReturnType<typeof setTimeout> | undefined
  function emit(frame: RealtimeFrame) { for (const listener of listeners) { try { listener(frame) } catch { /* Subscribers isolate their own UI errors. */ } } }
  function subscribe(listener: (frame: RealtimeFrame) => void) { listeners.add(listener); return () => { listeners.delete(listener) } }
  function schedule() {
    if (!owner || retry || !navigator.onLine) return
    const delay = Math.min(30000, 1000 * 2 ** Math.min(attempts++, 5)) + Math.floor(Math.random() * 500)
    status.value = '连接已中断，正在自动重连…'
    retry = setTimeout(() => { retry = undefined; void connect() }, delay)
  }
  async function connect() {
    if (!owner || session.account?.userId !== owner || connecting.value || ready.value || !navigator.onLine) return
    const current = ++generation
    connecting.value = true; status.value = '正在连接实时消息服务…'
    try {
      const { data } = await apiClient.get<{ token: string }>('/auth/csrf')
      if (current !== generation || !owner) return
      const ws = new WebSocket(`${location.protocol === 'https:' ? 'wss:' : 'ws:'}//${location.host}/ws/v1`)
      socket = ws
      handshake = setTimeout(() => { if (socket === ws && !ready.value) ws.close() }, 15000)
      ws.onopen = () => { if (socket === ws) ws.send(JSON.stringify({ type: 'session.init', csrfToken: data.token })) }
      ws.onmessage = event => {
        if (socket !== ws || current !== generation) return
        try {
          const frame = JSON.parse(event.data) as RealtimeFrame
          if (typeof frame.type !== 'string') return
          if (frame.type === 'session.ready') { clearTimeout(handshake); ready.value = true; connecting.value = false; attempts = 0; status.value = '实时服务已连接' }
          emit(frame)
        } catch { emit({ type: 'connection.invalid' }) }
      }
      ws.onerror = () => { if (socket === ws) ws.close() }
      ws.onclose = event => {
        if (socket !== ws || current !== generation) return
        clearTimeout(handshake); socket = null; ready.value = false; connecting.value = false
        emit({ type: 'connection.lost' })
        if (event.code === 1008) {
          void session.refresh().then(() => { if (current === generation) schedule() }).catch(() => {
            if (current === generation) { if (session.account?.userId === owner) schedule(); else stop() }
          })
        } else schedule()
      }
    } catch {
      if (current === generation) { connecting.value = false; ready.value = false; emit({ type: 'connection.lost' }); schedule() }
    }
  }
  function send(frame: RealtimeFrame) {
    if (!ready.value || socket?.readyState !== WebSocket.OPEN) return false
    try { socket.send(JSON.stringify(frame)); return true } catch { socket.close(); return false }
  }
  function offline() {
    generation++; clearTimeout(retry); clearTimeout(handshake); retry = undefined
    const old = socket; socket = null; old?.close(); ready.value = false; connecting.value = false
    status.value = '网络已断开，联网后自动重连'; emit({ type: 'connection.lost' })
  }
  function resume() {
    if (!owner || document.visibilityState === 'hidden') return
    if (!ready.value) { clearTimeout(retry); retry = undefined; void connect() }
    else emit({ type: 'session.refresh' })
  }
  function visibilityChanged() {
    if (document.visibilityState === 'hidden') { hiddenAt = Date.now(); return }
    const wasSuspended = hiddenAt > 0 && Date.now() - hiddenAt > 30000
    hiddenAt = 0
    if (wasSuspended) reconnect()
    else resume()
  }
  function start(userId: string) {
    if (owner === userId) { resume(); return }
    stop(); owner = userId
    window.addEventListener('online', resume); window.addEventListener('offline', offline)
    window.addEventListener('focus', resume); document.addEventListener('visibilitychange', visibilityChanged)
    if (!navigator.onLine) status.value = '网络已断开，联网后自动重连'
    void connect()
  }
  function stop() {
    owner = ''; generation++; attempts = 0; hiddenAt = 0; clearTimeout(retry); clearTimeout(handshake); retry = undefined
    const old = socket; socket = null; old?.close(); ready.value = false; connecting.value = false; status.value = '尚未连接实时消息服务'
    window.removeEventListener('online', resume); window.removeEventListener('offline', offline)
    window.removeEventListener('focus', resume); document.removeEventListener('visibilitychange', visibilityChanged)
    emit({ type: 'connection.lost' })
  }
  function reconnect() { if (!owner) return; const user = owner; stop(); start(user) }
  return { ready, connecting, status, start, stop, reconnect, send, subscribe }
})
