import type { RouteRecordRaw } from 'vue-router'
import { createPlaceholder } from '../views/createPlaceholder'

const routeGroups: Array<[string, string]> = [
  ['/login', '登录'], ['/register', '注册'], ['/verify-email', '邮箱验证'], ['/reset-password', '重置密码'],
  ['/profile/setup', '完善资料'], ['/profile', '个人资料'], ['/trips', '发现行程'], ['/trips/new', '发布行程'],
  ['/trips/:id/edit', '编辑行程'], ['/trips/:id', '行程详情'], ['/my-trips', '我的行程'],
  ['/my-applications', '我的申请'], ['/messages', '消息'], ['/messages/:conversationId', '会话'],
  ['/notifications', '通知'], ['/my-reports', '我的举报'], ['/admin/:pathMatch(.*)*', '管理后台'],
]

const pages: RouteRecordRaw[] = routeGroups.map(([path, title]) => ({
  path,
  name: path,
  component: createPlaceholder(title),
  meta: { title, guest: ['/login', '/register', '/verify-email', '/reset-password'].includes(path) },
}))

export const routes: RouteRecordRaw[] = [
  { path: '/', redirect: '/login' },
  ...pages,
  { path: '/:pathMatch(.*)*', redirect: '/login' },
]
