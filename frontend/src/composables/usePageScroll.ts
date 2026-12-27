import { nextTick, onActivated } from 'vue'
import { onBeforeRouteLeave } from 'vue-router'

export function usePageScroll() {
  let top = 0
  onBeforeRouteLeave(() => { top = window.scrollY })
  onActivated(async () => { await nextTick(); window.scrollTo({ top, behavior: 'instant' }) })
}
