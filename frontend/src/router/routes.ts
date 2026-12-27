import type { RouteRecordRaw } from 'vue-router'
const TripsView = () => import('../views/TripsView.vue')
const TripDetailView = () => import('../views/TripDetailView.vue')
const AccountView = () => import('../views/AccountView.vue')
const PublicProfileView = () => import('../views/PublicProfileView.vue')
const PublishTripView = () => import('../views/PublishTripView.vue')
const MyTripsView = () => import('../views/MyTripsView.vue')
const ApplicationsView = () => import('../views/ApplicationsView.vue')
const MessagesView = () => import('../views/MessagesView.vue')
const NotificationsView = () => import('../views/NotificationsView.vue')
const ReportsView = () => import('../views/ReportsView.vue')
const BlocksView = () => import('../views/BlocksView.vue')
const ProfileView = () => import('../views/ProfileView.vue')
const UnavailableView = () => import('../views/UnavailableView.vue')
const AdminReportsView = () => import('../views/AdminReportsView.vue')
const AdminModerationView = () => import('../views/AdminModerationView.vue')
const AdminPlacesView = () => import('../views/AdminPlacesView.vue')
const AdminStatisticsView = () => import('../views/AdminStatisticsView.vue')
const guest = ['/login','/register','/reset-password','/forgot-password']
const accountRoutes: Array<[string, string]> = [['/login', '登录'], ['/register', '注册'], ['/reset-password', '重置密码'], ['/forgot-password', '找回密码'], ['/profile/setup', '完善资料'], ['/profile/edit', '编辑个人资料']]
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
  { path: '/admin/places', component: AdminPlacesView, meta: { title: '地点维护' } },
  { path: '/admin/statistics', component: AdminStatisticsView, meta: { title: '试点统计' } },
  { path: '/admin/users', component: AdminModerationView, meta: { title: '用户管理' } },
  { path: '/admin/trips', component: AdminModerationView, meta: { title: '行程管理' } },
  { path: '/admin/reports', component: AdminReportsView, meta: { title: '举报案件管理' } },
  { path: '/profile/blocks', component: BlocksView, meta: { title: '黑名单' } },
  { path: '/profile', component: ProfileView, meta: { title: '个人资料' } },
  { path: '/admin/:pathMatch(.*)*', component: UnavailableView, meta: { title: '页面不可用' } },
  { path: '/:pathMatch(.*)*', component: UnavailableView, meta: { title: '页面不存在' } },
]
