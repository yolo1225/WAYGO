import { readonly, ref } from 'vue'

export type ToastTone = 'info' | 'success' | 'error'

export interface ToastItem {
  id: number
  message: string
  tone: ToastTone
}

const items = ref<ToastItem[]>([])
let nextId = 1

export function useToast() {
  function dismiss(id: number) {
    items.value = items.value.filter(item => item.id !== id)
  }

  function show(message: string, tone: ToastTone = 'info', durationMs = 3200) {
    const id = nextId++
    items.value = [...items.value.slice(-2), { id, message, tone }]
    if (durationMs > 0) {
      window.setTimeout(() => dismiss(id), durationMs)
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
