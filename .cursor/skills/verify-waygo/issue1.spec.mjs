import { randomUUID } from 'node:crypto'
import { test, expect } from '@playwright/test'

async function registrationBrowser({ page }, info) {
  const sharePath = '/trips/11'
  await page.goto(sharePath)
  await expect.poll(() => new URL(page.url()).searchParams.get('redirect')).toBe(sharePath)
  await expect(page.getByRole('heading', { name: '登录', exact: true })).toBeVisible()
  await page.getByRole('link', { name: '还没有账号？注册' }).click()
  await expect(page.getByRole('heading', { name: '注册', exact: true })).toBeVisible()

  const email = 'a01-' + randomUUID() + '@example.com'
  const emailInput = page.getByLabel('邮箱')
  await emailInput.fill('invalid-email')
  await page.getByLabel('密码').fill('WaygoFixture123')
  await page.getByRole('button', { name: '继续', exact: true }).click()
  await expect(page.locator('input[type="email"]:invalid')).toBeVisible()
  await expect(page).toHaveURL(/\/register\?redirect=/)
  await emailInput.fill(email)
  await page.screenshot({ path: info.outputPath('registration-before-submit.png') })
  await expect(page.locator('form :invalid'), '注册只需邮箱和密码').toHaveCount(0)

  const [response] = await Promise.all([
    page.waitForResponse(
      response => new URL(response.url()).pathname === '/api/v1/auth/register'
        && response.request().method() === 'POST',
      { timeout: 5000 },
    ),
    page.getByRole('button', { name: '继续', exact: true }).click(),
  ])
  expect(response.status()).toBe(202)
  expect(await response.json()).toMatchObject({ accepted: true })

  await expect(page.getByRole('status')).toContainText('账号已创建，请使用邮箱和密码登录')
  await page.getByRole('link', { name: '已有账号？登录', exact: true }).click()
  await page.getByLabel('邮箱').fill(email)
  await page.getByLabel('密码').fill('WaygoFixture123')
  await page.getByRole('button', { name: '登录并继续' }).click()
  await expect(page).toHaveURL(/\/profile\/setup\?redirect=/)
  await page.getByLabel('昵称').fill('分享验收用户')
  await page.getByRole('button', { name: '保存资料' }).click()
  await expect(page).toHaveURL(/\/trips\/11$/)
  await expect(page.getByRole('alert')).toContainText('当前不可见')
}

async function passwordResetBrowser({ page, stack, resetToken }) {
  const owner = await readyUser(stack, '找回浏览器验收')
  await page.goto('/login')
  await page.getByRole('link', { name: '忘记密码？' }).click()
  await page.getByLabel('邮箱').fill(owner.email)
  await page.getByRole('button', { name: '发送重设邮件' }).click()
  await expect(page.getByRole('status')).toContainText('重设密码邮件已发送')

  const token = await resetToken(owner.email)
  await page.goto('/reset-password?token=' + encodeURIComponent(token))
  await page.getByLabel('新密码').fill(newPassword)
  await page.getByRole('button', { name: '保存新密码' }).click()
  await expect(page).toHaveURL(/\/login$/)
  await page.getByLabel('邮箱').fill(owner.email)
  await page.getByLabel('密码').fill(newPassword)
  await page.getByRole('button', { name: '登录并继续' }).click()
  await expect(page).toHaveURL(/\/trips$/)

  await page.getByRole('link', { name: '我的', exact: true }).click()
  await page.getByRole('link', { name: '编辑资料', exact: true }).click()
  await page.getByLabel('昵称').fill('修改后的昵称')
  await page.getByRole('button', { name: '保存资料' }).click()
  await expect(page).toHaveURL(/\/profile$/)
  await expect(page.getByRole('heading', { name: '修改后的昵称', exact: true })).toBeVisible()

  await page.getByRole('button', { name: '退出登录', exact: true }).click()
  await page.getByRole('dialog', { name: '退出登录' })
    .getByRole('button', { name: '退出登录', exact: true }).click()
  await expect(page).toHaveURL(/\/login$/)
  await read(page.request, '/me', 401, 'AUTH_REQUIRED')
  await page.getByLabel('邮箱').fill(owner.email)
  await page.getByLabel('密码').fill(newPassword)
  await page.getByRole('button', { name: '登录并继续' }).click()
  await expect(page).toHaveURL(/\/trips$/)
  await page.getByRole('link', { name: '我的', exact: true }).click()
  await expect(page.getByRole('heading', { name: '修改后的昵称', exact: true })).toBeVisible()
}

const prefix = '/api/v1'
const password = 'WaygoFixture123'
const newPassword = 'WaygoFixture456'

function localOrigin(value, fallback) {
  const url = new URL(value || fallback)
  if (!['http:', 'https:'].includes(url.protocol) || !['127.0.0.1', 'localhost', '[::1]'].includes(url.hostname)
      || url.username || url.password || url.pathname !== '/' || url.search || url.hash) {
    throw new Error('Issue #1 tests require a loopback origin with no path or credentials')
  }
  return url.origin
}

async function checked(response, status, code) {
  expect(response.status(), response.url()).toBe(status)
  if (status === 204) return
  const data = await response.json()
  if (code) expect(data).toMatchObject({ code })
  return data
}

const apiTest = test.extend({
  stack: async ({ playwright }, use) => {
    const origin = localOrigin(process.env.WAYGO_ISSUE1_API, 'http://localhost:8080')
    const contexts = []
    async function session(baseURL = origin) {
      const context = await playwright.request.newContext({ baseURL, timeout: 5000 })
      contexts.push(context)
      return context
    }
    try {
      const probe = await session()
      const health = await checked(await probe.get('/actuator/health/readiness'), 200)
      expect(health).toMatchObject({ status: 'UP' })
      await use({ session })
    } finally {
      await Promise.all(contexts.map(context => context.dispose()))
    }
  },
  resetToken: async ({ stack }, use) => {
    const mailOrigin = localOrigin(process.env.WAYGO_ISSUE1_MAIL, 'http://localhost:8026')
    const mail = await stack.session(mailOrigin)
    await use(async (email) => {
      let id
      await expect.poll(async () => {
        const data = await checked(await mail.get('/api/v1/search', { params: { query: 'to:' + email } }), 200)
        id = data.messages.find(message => message.To.some(recipient => recipient.Address === email))?.ID
        return Boolean(id)
      }, { timeout: 15000, message: '测试收件箱应收到发给此独立账号的密码重设邮件' }).toBe(true)
      const message = await checked(await mail.get('/api/v1/message/' + encodeURIComponent(id)), 200)
      const urls = (message.Text + ' ' + message.HTML).match(/https?:\/\/[^\s<>"']+/g) ?? []
      const token = urls.map(raw => new URL(raw.replaceAll('&amp;', '&')))
        .find(url => url.pathname === '/reset-password' && url.searchParams.has('token'))?.searchParams.get('token')
      expect(token, '邮件应包含密码重设令牌链接').toBeTruthy()
      return token
    })
  },
})

test('issue1 A01 browser validates email format and restores shared destination after signup', registrationBrowser)

const read = async (ctx, path, status = 200, code) =>
  checked(await ctx.get(prefix + path, { maxRedirects: 0 }), status, code)

async function write(ctx, method, path, data, status, code, multipart) {
  const { token } = await read(ctx, '/auth/csrf')
  expect(token).toEqual(expect.any(String))
  return checked(await ctx.fetch(prefix + path, {
    method, data, multipart, maxRedirects: 0, headers: { 'X-CSRF-Token': token },
  }), status, code)
}

async function register(ctx) {
  const email = 'waygo-' + randomUUID() + '@example.com'
  expect(await write(ctx, 'POST', '/auth/register', { email, password }, 202)).toMatchObject({ accepted: true })
  return email
}

const login = (ctx, email, pwd = password, status = 200, code) =>
  write(ctx, 'POST', '/auth/login', { email, password: pwd }, status, code)

async function readyUser(stack, nickname) {
  const ctx = await stack.session()
  const email = await register(ctx)
  const { userId } = await login(ctx, email)
  await write(ctx, 'PATCH', '/me/profile', { nickname }, 200)
  return { ctx, email, userId }
}

// 当前验收不接 SMTP。保留邮件场景作为后续资产，接入邮件时再恢复并验证。
apiTest.skip('issue1 A02 SMTP deferred browser requests a reset email and logs in with the replacement password', passwordResetBrowser)

apiTest('issue1 A02 browser edits profile, logs out and signs in again without SMTP', async ({ page, stack }) => {
  const owner = await readyUser(stack, '退出浏览器验收')
  await page.goto('/login')
  await page.getByLabel('邮箱').fill(owner.email)
  await page.getByLabel('密码').fill(password)
  await page.getByRole('button', { name: '登录并继续' }).click()
  await expect(page).toHaveURL(/\/trips$/)
  await page.getByRole('link', { name: '我的', exact: true }).click()
  await page.getByRole('link', { name: '编辑资料', exact: true }).click()
  await page.getByLabel('昵称').fill('修改后的昵称')
  await page.getByRole('button', { name: '保存资料' }).click()
  await expect(page).toHaveURL(/\/profile$/)
  await page.getByRole('button', { name: '退出登录', exact: true }).click()
  await page.getByRole('dialog', { name: '退出登录' })
    .getByRole('button', { name: '退出登录', exact: true }).click()
  await expect(page).toHaveURL(/\/login$/)
  await read(page.request, '/me', 401, 'AUTH_REQUIRED')
  await page.getByLabel('邮箱').fill(owner.email)
  await page.getByLabel('密码').fill(password)
  await page.getByRole('button', { name: '登录并继续' }).click()
  await expect(page).toHaveURL(/\/trips$/)
  await page.getByRole('link', { name: '我的', exact: true }).click()
  await expect(page.getByRole('heading', { name: '修改后的昵称', exact: true })).toBeVisible()
})

apiTest('issue1 A02 API logout revokes the session without SMTP', async ({ stack }) => {
  const owner = await readyUser(stack, '退出接口验收')
  await read(owner.ctx, '/trips')
  await write(owner.ctx, 'POST', '/auth/logout', undefined, 204)
  await read(owner.ctx, '/trips', 401, 'AUTH_REQUIRED')
})

apiTest('issue1 A01 API validates email format and grants access after nickname setup', async ({ stack }) => {
  const ctx = await stack.session()
  await read(ctx, '/trips', 401, 'AUTH_REQUIRED')
  await read(ctx, '/trips/11', 401, 'AUTH_REQUIRED')
  await checked(await ctx.post(prefix + '/auth/register', { data: { email: 'missing-csrf@example.com', password } }), 403, 'CSRF_INVALID')
  const invalid = await write(ctx, 'POST', '/auth/register', { email: 'invalid-email', password }, 400, 'VALIDATION_FAILED')
  expect(invalid.fieldErrors).toContainEqual(expect.objectContaining({ field: 'email' }))
  const email = await register(ctx)
  const { token: anonymousCsrf } = await read(ctx, '/auth/csrf')
  const { userId, ...loginFields } = await login(ctx, email)
  expect(userId).toEqual(expect.any(String))
  expect(loginFields).toEqual({ profileComplete: false })
  await read(ctx, '/trips', 403, 'FORBIDDEN')
  await read(ctx, '/trips/11', 403, 'FORBIDDEN')
  expect(await read(ctx, '/me')).toMatchObject({
    userId, email, emailVerified: false, profileComplete: false, nickname: null,
  })
  await checked(await ctx.patch(prefix + '/me/profile', {
    data: { nickname: '应被拒绝' }, headers: { 'X-CSRF-Token': anonymousCsrf },
  }), 403, 'CSRF_INVALID')
  const csrfResponse = await ctx.get(prefix + '/auth/csrf')
  expect(csrfResponse.headers()['cache-control']).toBe('no-store')
  const { token } = await checked(csrfResponse, 200)
  expect(token).not.toBe(anonymousCsrf)
  await checked(await ctx.patch(prefix + '/me/profile', {
    data: { nickname: '验收小林', school: '其他学校' }, headers: { 'X-CSRF-Token': token },
  }), 200)
  expect(await read(ctx, '/auth/csrf')).toEqual({ token, userId })
  expect(await read(ctx, '/me')).toMatchObject({ emailVerified: false, profileComplete: true, nickname: '验收小林', school: '其他学校', college: null })
  expect(await login(ctx, email)).toEqual({ userId, profileComplete: true })
  expect((await read(ctx, '/auth/csrf')).token).not.toBe(token)
  expect(await read(ctx, '/trips')).toMatchObject({ items: expect.any(Array) })
})

// 同上，延期范围有显式 skip，不能将邮件场景报告为已通过。
apiTest.skip('issue1 A02 SMTP deferred API reset invalidates old password and sessions, logout revokes access', async ({ stack, resetToken }) => {
  const owner = await readyUser(stack, '重置验收')
  const guest = await stack.session()
  expect(await write(guest, 'POST', '/auth/password/reset-request', { email: owner.email }, 202)).toMatchObject({ accepted: true })
  const token = await resetToken(owner.email)
  await write(guest, 'POST', '/auth/password/reset', { token, newPassword }, 204)
  await write(guest, 'POST', '/auth/password/reset', { token, newPassword }, 400, 'TOKEN_INVALID')
  await read(owner.ctx, '/me', 401, 'AUTH_REQUIRED')
  await login(owner.ctx, owner.email, password, 401, 'INVALID_CREDENTIALS')
  await login(owner.ctx, owner.email, newPassword)
  await read(owner.ctx, '/trips')
  await write(owner.ctx, 'POST', '/auth/logout', undefined, 204)
  await read(owner.ctx, '/trips', 401, 'AUTH_REQUIRED')
})

apiTest('issue1 A03 API owner edits persist and peer sees only public fields', async ({ stack }) => {
  const owner = await readyUser(stack, '资料所有者')
  const peer = await readyUser(stack, '资料查看者')
  const profile = { nickname: '新昵称', school: '其他学校', college: '理学院', gender: 'NON_BINARY' }
  await write(owner.ctx, 'PATCH', '/me/profile', profile, 200)
  const file = {
    name: 'avatar.png', mimeType: 'image/png',
    buffer: Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+a/rkAAAAASUVORK5CYII=', 'base64'),
  }
  const avatarPath = '/users/' + owner.userId + '/avatar'
  expect(await write(owner.ctx, 'PUT', '/me/avatar', undefined, 200, undefined, { file }))
    .toMatchObject({ avatarUrl: prefix + avatarPath })
  expect(await read(owner.ctx, '/me')).toMatchObject({ ...profile, email: owner.email, avatarUrl: prefix + avatarPath })

  const publicPath = '/users/' + owner.userId + '/profile'
  const publicProfile = { ...profile, userId: owner.userId, avatarUrl: prefix + avatarPath }
  expect(await read(peer.ctx, publicPath)).toEqual(publicProfile)
  const image = await peer.ctx.get(prefix + avatarPath)
  expect(image.status()).toBe(200)
  expect(image.headers()['content-type']).toMatch(/^image\/png\b/)
  expect(image.headers()['cache-control']).toBe('no-store')
  expect((await image.body()).length).toBeGreaterThan(0)
  await write(peer.ctx, 'PUT', '/me/avatar', undefined, 200, undefined, { file })
  expect((await owner.ctx.get(prefix + '/users/' + peer.userId + '/avatar')).status()).toBe(200)
  await write(peer.ctx, 'PUT', '/me/blocks/' + owner.userId, undefined, 204)
  expect((await peer.ctx.get(prefix + avatarPath)).status()).toBe(404)
  expect((await owner.ctx.get(prefix + '/users/' + peer.userId + '/avatar')).status()).toBe(404)
  expect((await owner.ctx.get(prefix + avatarPath)).status()).toBe(200)
  await write(peer.ctx, 'DELETE', '/me/blocks/' + owner.userId, undefined, 204)
  expect((await peer.ctx.get(prefix + avatarPath)).status()).toBe(200)

  await write(peer.ctx, 'PATCH', '/me/profile', { nickname: '另一账号的新昵称' }, 200)
  expect(await read(peer.ctx, '/me')).toMatchObject({ userId: peer.userId, nickname: '另一账号的新昵称' })
  expect(await read(peer.ctx, publicPath)).toEqual(publicProfile)
  await write(owner.ctx, 'PATCH', '/me/profile', { gender: null }, 200)
  expect(await read(peer.ctx, publicPath)).toEqual({ ...publicProfile, gender: null })
})

