import { defineComponent, h } from 'vue'

export function createPlaceholder(title: string) {
  return defineComponent({
    name: `${title.replaceAll(/[^\p{L}\p{N}]/gu, '')}Page`,
    setup() {
      return () => h('section', { class: 'page-placeholder' }, [
        h('p', { class: 'eyebrow' }, 'WAYGO · 维途'),
        h('h1', title),
        h('p', '页面骨架已就位，后续按已确认的产品与界面规范实现具体流程。'),
      ])
    },
  })
}
