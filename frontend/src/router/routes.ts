import type { RouteRecordRaw } from 'vue-router'
import TripsView from '../views/TripsView.vue'
import TripDetailView from '../views/TripDetailView.vue'
import AccountView from '../views/AccountView.vue'
import PublicProfileView from '../views/PublicProfileView.vue'
import PublishTripView from '../views/PublishTripView.vue'
import MyTripsView from '../views/MyTripsView.vue'
import ApplicationsView from '../views/ApplicationsView.vue'
import MessagesView from '../views/MessagesView.vue'
import NotificationsView from '../views/NotificationsView.vue'
import ReportsView from '../views/ReportsView.vue'
import ProfileView from '../views/ProfileView.vue'
import UnavailableView from '../views/UnavailableView.vue'
const guest = ['/login','/register','/verify-email','/reset-password','/forgot-password']
const accountRoutes: Array<[string, string]> = [['/login', '登录'], ['/register', '注册'], ['/verify-email', '邮箱验证'], ['/reset-password', '重置密码'], ['/forgot-password', '找回密码'], ['/profile/setup', '完善资料'], ['/profile/edit', '编辑个人资料']]
export const routes: RouteRecordRaw[] = [
  { path: '/', redirect: '/trips' },
  { path: '/trips', component: TripsView, meta: { title: '发现行程' } },
  { path: '/trips/:id', component: TripDetailView, meta: { title: '行程详情' } },
  ...accountRoutes.map(([path, title]) => ({ path, name: path, component: AccountView, meta: { title, guest: guest.includes(path) } })),
  { path: '/users/:userId/profile', component: PublicProfileView, meta: { title: '公开资料' } },
  { path: '/trips/new', component: PublishTripView, meta: { title: '发布行程' } },
  { path: '/trips/:id/edit', component: PublishTripView, meta: { title: '编辑行程' } },
  { path: '/my-trips', component: MyTripsView, meta: { title: '我的行程' } },
  { path: '/my-applications', component: ApplicationsView, meta: { title: '我的申请' } },
  { path: '/messages/:conversationId?', component: MessagesView, meta: { title: '消息' } },
  { path: '/notifications', component: NotificationsView, meta: { title: '通知' } },
  { path: '/my-reports', component: ReportsView, meta: { title: '举报与反馈' } },
  { path: '/profile', component: ProfileView, meta: { title: '个人资料' } },
  { path: '/admin/:pathMatch(.*)*', component: UnavailableView, meta: { title: '页面不可用' } },
  { path: '/:pathMatch(.*)*', component: UnavailableView, meta: { title: '页面不存在' } },
]
