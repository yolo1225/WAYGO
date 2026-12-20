import type { RouteRecordRaw } from 'vue-router'
import { createPlaceholder } from '../views/createPlaceholder'
import TripsView from '../views/TripsView.vue'
import TripDetailView from '../views/TripDetailView.vue'
import AccountView from '../views/AccountView.vue'
import PublicProfileView from '../views/PublicProfileView.vue'
const guest = ['/login','/register','/verify-email','/reset-password','/forgot-password']
const accountRoutes: Array<[string, string]> = [['/login', '登录'], ['/register', '注册'], ['/verify-email', '邮箱验证'], ['/reset-password', '重置密码'], ['/forgot-password', '找回密码'], ['/profile/setup', '完善资料'], ['/profile', '个人资料'], ['/profile/edit', '编辑个人资料']]
const workspaceRoutes: Array<[string, string]> = [['/trips/new','发布行程'],['/trips/:id/edit','编辑行程'],['/trips/:id','行程详情'],['/my-trips','我的行程'],['/my-applications','我的申请'],['/messages','消息'],['/messages/:conversationId','会话'],['/notifications','通知'],['/my-reports','我的举报'],['/admin/:pathMatch(.*)*','管理后台']]
export const routes: RouteRecordRaw[] = [
  { path: '/', redirect: '/trips' },
  { path: '/trips', component: TripsView, meta: { title: '发现行程' } },
  { path: '/trips/:id', component: TripDetailView, meta: { title: '行程详情' } },
  ...accountRoutes.map(([path, title]) => ({ path, name: path, component: AccountView, meta: { title, guest: guest.includes(path) } })),
  { path: '/users/:userId/profile', component: PublicProfileView, meta: { title: '公开资料' } },
  ...workspaceRoutes.map(([path, title]) => ({ path, name: path, component: createPlaceholder(title), meta: { title } })),
  { path: '/:pathMatch(.*)*', redirect: '/trips' },
]
