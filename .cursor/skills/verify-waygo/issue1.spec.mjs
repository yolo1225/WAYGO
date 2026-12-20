import { randomUUID } from 'node:crypto'
import { test, expect } from '@playwright/test'

async function registrationBrowser({ page, stack }, info) {
  const sharePath = '/trips/11'
  await page.goto(sharePath)
  await expect.poll(() => new URL(page.url()).searchParams.get('redirect')).toBe(sharePath)
  await expect(page.getByRole('heading', { name: '登录', exact: true })).toBeVisible()
  await page.getByRole('link', { name: '还没有账号？注册' }).click()
  await expect(page.getByRole('heading', { name: '注册', exact: true })).toBeVisible()

  // A01 sets the nickname after email verification.
  const email = 'a01-' + randomUUID() + '@example.com'
  await page.getByLabel('邮箱').fill(email)
  await page.getByLabel('密码').fill('WaygoFixture123')
  await page.screenshot({ path: info.outputPath('registration-before-submit.png') })
  await expect(page.locator('form :invalid'), '注册只需邮箱和密码，昵称应在验证邮箱后设置').toHaveCount(0)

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

  const verification = await stack.delivery(email, '/verify-email')
  await page.goto('/verify-email?token=' + encodeURIComponent(verification.token))
  await page.getByRole('button', { name: '确认验证邮箱' }).click()
  await expect(page.getByRole('status')).toContainText('邮箱验证成功')
  await page.getByRole('link', { name: '前往登录' }).click()
  await page.getByLabel('邮箱').fill(email)
  await page.getByLabel('密码').fill('WaygoFixture123')
  await page.getByRole('button', { name: '登录并继续' }).click()
  await expect(page).toHaveURL(/\/profile\/setup\?redirect=/)
  await page.getByLabel('昵称').fill('分享验收用户')
  await page.getByRole('button', { name: '保存资料' }).click()
  await expect(page).toHaveURL(/\/trips\/11$/)
  await expect(page.getByRole('alert')).toContainText('当前不可见')
}

async function passwordResetBrowser({ page, stack }) {
  const owner = await readyUser(stack, '找回浏览器验收')
  await page.goto('/login')
  await page.getByRole('link', { name: '忘记密码？' }).click()
  await page.getByLabel('邮箱').fill(owner.email)
  await page.getByRole('button', { name: '发送重设邮件' }).click()
  await expect(page.getByRole('status')).toContainText('重设密码邮件已发送')

  const reset = await stack.delivery(owner.email, '/reset-password', [owner.verification.id])
  await page.goto('/reset-password?token=' + encodeURIComponent(reset.token))
  await page.getByLabel('新密码').fill(newPassword)
  await page.getByRole('button', { name: '保存新密码' }).click()
  await expect(page).toHaveURL(/\/login$/)
  await page.getByLabel('邮箱').fill(owner.email)
  await page.getByLabel('密码').fill(newPassword)
  await page.getByRole('button', { name: '登录并继续' }).click()
  await expect(page).toHaveURL(/\/trips$/)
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
    const mailOrigin = localOrigin(process.env.WAYGO_ISSUE1_MAIL, 'http://localhost:8026')
    const contexts = []
    async function session(baseURL = origin) {
      const context = await playwright.request.newContext({ baseURL, timeout: 5000 })
      contexts.push(context)
      return context
    }
    try {
      const probe = await session()
      const health = await checked(await probe.get('/actuator/health'), 200)
      expect(health).toMatchObject({ status: 'UP' })
      const mail = await session(mailOrigin)
      async function messages(email) {
        const data = await checked(await mail.get('/api/v1/search', { params: { query: 'to:' + email } }), 200)
        return data.messages.filter(message => message.To.some(recipient => recipient.Address === email))
      }
      async function delivery(email, route, excluded = []) {
        let id
        await expect.poll(async () => {
          id = (await messages(email)).find(message => !excluded.includes(message.ID))?.ID
          return Boolean(id)
        }, { timeout: 15000, message: '测试收件箱应收到发给此独立账号的邮件' }).toBe(true)
        const message = await checked(await mail.get('/api/v1/message/' + encodeURIComponent(id)), 200)
        const urls = (message.Text + ' ' + message.HTML).match(/https?:\/\/[^\s<>"']+/g) ?? []
        const token = urls.map(raw => new URL(raw.replaceAll('&amp;', '&')))
          .find(url => url.pathname === route && url.searchParams.has('token'))?.searchParams.get('token')
        expect(Boolean(token), '邮件应包含 ' + route + ' 的 token 链接').toBe(true)
        return { token, id }
      }
      await use({ session, delivery })
    } finally {
      await Promise.all(contexts.map(context => context.dispose()))
    }
  },
})

apiTest('issue1 A01 browser registration verifies email and restores shared destination', registrationBrowser)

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
  const verification = await stack.delivery(email, '/verify-email')
  await write(ctx, 'POST', '/auth/verify', { token: verification.token }, 204)
  const { userId } = await login(ctx, email)
  await write(ctx, 'PATCH', '/me/profile', { nickname }, 200)
  return { ctx, email, userId, verification }
}

apiTest('issue1 A02 browser requests a reset email and logs in with the replacement password', passwordResetBrowser)

apiTest('issue1 A01 API gates unauthenticated, unverified and incomplete users', async ({ stack }) => {
  const ctx = await stack.session()
  await read(ctx, '/trips', 401, 'AUTH_REQUIRED')
  await read(ctx, '/trips/11', 401, 'AUTH_REQUIRED')
  await checked(await ctx.post(prefix + '/auth/register', { data: { email: 'missing-csrf@example.com', password } }), 403, 'CSRF_INVALID')
  const email = await register(ctx)
  expect(await login(ctx, email)).toMatchObject({ emailVerified: false, profileComplete: false })
  await read(ctx, '/trips', 403, 'FORBIDDEN')
  await read(ctx, '/trips/11', 403, 'FORBIDDEN')
  const { token } = await stack.delivery(email, '/verify-email')
  await write(ctx, 'POST', '/auth/verify', { token }, 204)
  await write(ctx, 'POST', '/auth/verify', { token }, 400, 'TOKEN_INVALID')
  expect(await read(ctx, '/me')).toMatchObject({ emailVerified: true, profileComplete: false, nickname: null })
  await read(ctx, '/trips', 403, 'FORBIDDEN')
  await write(ctx, 'PATCH', '/me/profile', { nickname: '验收小林', school: '其他学校' }, 200)
  expect(await read(ctx, '/me')).toMatchObject({ profileComplete: true, nickname: '验收小林', school: '其他学校', college: null })
  expect(await read(ctx, '/trips')).toMatchObject({ items: expect.any(Array) })
})

apiTest('issue1 A02 API reset invalidates old password and sessions, logout revokes access', async ({ stack }) => {
  const owner = await readyUser(stack, '重置验收')
  const guest = await stack.session()
  expect(await write(guest, 'POST', '/auth/password/reset-request', { email: owner.email }, 202)).toMatchObject({ accepted: true })
  const { token } = await stack.delivery(owner.email, '/reset-password', [owner.verification.id])
  await write(guest, 'POST', '/auth/password/reset', { token, newPassword }, 204)
  await write(guest, 'POST', '/auth/password/reset', { token, newPassword }, 400, 'TOKEN_INVALID')
  await read(owner.ctx, '/me', 401, 'AUTH_REQUIRED')
  await login(guest, owner.email, password, 401, 'INVALID_CREDENTIALS')
  await login(guest, owner.email, newPassword)
  await read(guest, '/trips')
  await write(guest, 'POST', '/auth/logout', undefined, 204)
  await read(guest, '/trips', 401, 'AUTH_REQUIRED')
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
  expect((await image.body()).length).toBeGreaterThan(0)

  await write(peer.ctx, 'PATCH', '/me/profile', { nickname: '另一账号的新昵称' }, 200)
  expect(await read(peer.ctx, '/me')).toMatchObject({ userId: peer.userId, nickname: '另一账号的新昵称' })
  expect(await read(peer.ctx, publicPath)).toEqual(publicProfile)
  await write(owner.ctx, 'PATCH', '/me/profile', { gender: null }, 200)
  expect(await read(peer.ctx, publicPath)).toEqual({ ...publicProfile, gender: null })
})

