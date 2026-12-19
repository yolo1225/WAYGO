import { createApp } from 'vue'
import { createPinia } from 'pinia'
import { createRouter, createWebHistory } from 'vue-router'
import Vant from 'vant'
import 'vant/lib/index.css'
import './styles/tokens.css'
import App from './App.vue'
import { routes } from './router/routes'

const router = createRouter({
  history: createWebHistory(),
  routes,
  scrollBehavior: () => ({ top: 0 }),
})

// 账号模块接入前只开放访客入口，保留站内目标供登录后恢复。
router.beforeEach(to => to.meta.guest ? true : { path: '/login', query: { redirect: to.fullPath } })

createApp(App).use(createPinia()).use(router).use(Vant).mount('#app')

