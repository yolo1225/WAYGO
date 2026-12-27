import { readonly, ref } from 'vue'

export type ToastTone = 'info' | 'success' | 'error'

export interface ToastItem {
  id: number
  message: string
  tone: ToastTone
}

const items = ref<ToastItem[]>([])
let nextId = 1
const origins = new Map<number, HTMLElement>()

export function useToast() {
  function dismiss(id: number) {
    const focused = document.querySelector(`[data-toast-id="${id}"]`)?.contains(document.activeElement)
    const origin = origins.get(id)
    items.value = items.value.filter(item => item.id !== id)
    origins.delete(id)
    if (focused) (origin?.isConnected ? origin : document.getElementById('main-content'))?.focus()
  }

  function show(message: string, tone: ToastTone = 'info', durationMs = 3200) {
    const id = nextId++
    if (document.activeElement instanceof HTMLElement) origins.set(id, document.activeElement)
    for (const item of items.value.filter(item => item.message === message)) origins.delete(item.id)
    items.value = [...items.value.filter(item => item.message !== message).slice(-2), { id, message, tone }]
    if (durationMs > 0) {
      const expire = () => {
        if (!items.value.some(item => item.id === id)) return
        const region = document.querySelector(`[data-toast-id="${id}"]`)
        if (region?.contains(document.activeElement)) { window.setTimeout(expire, 1000); return }
        dismiss(id)
      }
      window.setTimeout(expire, durationMs)
    }
    return id
  }

  return {
    items: readonly(items),
    show,
    dismiss,
    success: (message: string) => show(message, 'success'),
    error: (message: string) => show(message, 'error', 4500),
    info: (message: string) => show(message, 'info'),
  }
}
