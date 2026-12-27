import { createApp } from 'vue'
import { createPinia } from 'pinia'
import { createRouter, createWebHistory } from 'vue-router'
import { Icon } from 'vant'
import 'vant/lib/icon/style'
import './styles/tokens.css'
import App from './App.vue'
import { routes } from './router/routes'
import { useSessionStore } from './stores/session'
import { setSessionHandlers } from './api/client'

const router = createRouter({
  history: createWebHistory(),
  routes,
  scrollBehavior: (to, _from, savedPosition) => ['/trips', '/my-trips', '/messages', '/profile'].includes(to.path) ? false : savedPosition || ({ top: 0 }),
})

const app = createApp(App)
const pinia = createPinia()
const session = useSessionStore(pinia)

setSessionHandlers({
  userId: () => session.account?.userId,
  expire: () => {
    const wasSignedIn = Boolean(session.account)
    session.clear()
    const current = router.currentRoute.value
    if (wasSignedIn && !current.meta.guest) {
      void router.replace({ path: '/login', query: { redirect: current.fullPath } })
    }
  },
})

router.beforeEach(async to => {
  if (!session.ready) await session.load()
  const isGuest = Boolean(to.meta.guest)
  const profilePage = to.path.startsWith('/profile')
  if (!isGuest && !session.account) {
    const target = to.fullPath
    localStorage.setItem('waygo.redirect', target)
    return { path: '/login', query: { redirect: target } }
  }
  if (session.account && !session.account.profileComplete && !profilePage && to.path !== '/login') return { path: '/profile/setup', query: to.query }
  if (isGuest && session.account && to.path === '/login') {
    if (!session.account.profileComplete) return { path: '/profile/setup', query: to.query }
    const target = to.query.redirect
    if (typeof target === 'string' && target.startsWith('/') && !target.startsWith('//') && !router.resolve(target).meta.guest) return target
    return '/trips'
  }
  if (to.query.redirect && typeof to.query.redirect === 'string') localStorage.setItem('waygo.redirect', to.query.redirect)
  const storedRedirect = localStorage.getItem('waygo.redirect')
  if (to.path === '/profile/setup' && !to.query.redirect && storedRedirect) return { path: to.path, query: { redirect: storedRedirect } }
  return true
})

router.afterEach(to => {
  document.title = `${String(to.meta.title || '同行')} · WAYGO`
  if (to.path === '/trips' && to.query.redirect === undefined) localStorage.removeItem('waygo.redirect')
})

void router.isReady().then(() => {
  app.use(Icon).mount('#app')
})
app.use(pinia).use(router)

