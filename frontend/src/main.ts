import { createApp } from 'vue'
import { createPinia } from 'pinia'
import { createRouter, createWebHistory } from 'vue-router'
import Vant from 'vant'
import 'vant/lib/index.css'
import './styles/tokens.css'
import App from './App.vue'
import { routes } from './router/routes'
import { useSessionStore } from './stores/session'

const router = createRouter({
  history: createWebHistory(),
  routes,
  scrollBehavior: (_to, _from, savedPosition) => savedPosition || ({ top: 0 }),
})

const app = createApp(App)
const pinia = createPinia()
app.use(pinia).use(router).use(Vant)

const storedRedirect = localStorage.getItem('waygo.redirect')
router.beforeEach(async to => {
  const session = useSessionStore(pinia)
  if (!session.ready) await session.load()
  const isGuest = Boolean(to.meta.guest)
  const profilePage = to.path.startsWith('/profile')
  if (!isGuest && !session.profile) {
    const target = to.fullPath
    localStorage.setItem('waygo.redirect', target)
    return { path: '/login', query: { redirect: target } }
  }
  if (session.profile && !session.profile.emailVerified && !['/verify-email', '/login'].includes(to.path)) return { path: '/verify-email', query: to.query }
  if (session.profile?.emailVerified && !session.profile.profileComplete && !profilePage && !['/verify-email', '/login'].includes(to.path)) return { path: '/profile/setup', query: to.query }
  if (isGuest && session.profile && to.path === '/login') return { path: session.profile.emailVerified && session.profile.profileComplete ? (typeof to.query.redirect === 'string' ? to.query.redirect : '/trips') : session.profile.emailVerified ? '/profile/setup' : '/verify-email' }
  if (to.query.redirect && typeof to.query.redirect === 'string') localStorage.setItem('waygo.redirect', to.query.redirect)
  if (to.path === '/verify-email' && !to.query.redirect && storedRedirect) return { path: to.path, query: { ...to.query, redirect: storedRedirect } }
  if (to.path === '/profile/setup' && !to.query.redirect && storedRedirect) return { path: to.path, query: { redirect: storedRedirect } }
  return true
})

router.afterEach(to => {
  document.title = `${String(to.meta.title || '同行')} · WAYGO`
  if (to.path === '/trips' && to.query.redirect === undefined) localStorage.removeItem('waygo.redirect')
})

app.mount('#app')

