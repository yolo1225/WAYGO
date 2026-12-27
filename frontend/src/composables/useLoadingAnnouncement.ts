import { nextTick, onScopeDispose, ref, watch } from 'vue'

export function useLoadingAnnouncement(message: () => string) {
  const announcement = ref('')
  let last = '', generation = 0
  onScopeDispose(() => { generation++ })
  watch(message, async value => {
    const current = ++generation
    await nextTick()
    if (current !== generation) return
    if (!value) { announcement.value = ''; return }
    const next = value === last ? value + '\u00a0' : value
    last = next; announcement.value = next
  }, { immediate: true })
  return announcement
}
