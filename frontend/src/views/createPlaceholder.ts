import { defineComponent, h } from 'vue'
import WorkspacePage from './WorkspacePage.vue'
export function createPlaceholder(title: string) { return defineComponent({ name: `${title.replaceAll(/[^\p{L}\p{N}]/gu, '')}Page`, setup: () => () => h(WorkspacePage, { title }) }) }
