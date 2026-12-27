import { test, expect } from '@playwright/test'
import { fileURLToPath, pathToFileURL } from 'node:url'

// These fixtures exercise UI layout and failure handling without claiming backend integration.
const profile = { userId: '10', nickname: '林间晚风', school: '浙江大学', college: '计算机学院', gender: null, avatarUrl: null, email: 'ui-fixture@example.com', emailVerified: true, profileComplete: true }
const trip = { tripId: '101', version: '1', status: 'ACTIVE', paused: false, origin: { text: '浙江大学 · 紫金港' }, destination: { text: '杭州东站' }, timeMode: 'WINDOW', departureStart: '2027-01-08T09:00:00Z', departureEnd: '2027-01-08T09:30:00Z', travelMode: 'TAXI', desiredCompanions: 3, capacity: 3, confirmedCount: 1, remainingSeats: 2, owner: { userId: '11', nickname: '周周', school: '浙江大学' }, notes: '可以在校门附近等，上车前再次确认位置。', costNotes: '约 ¥18 / 人' }
async function fixtures(page, fail = false) {
  await page.route('**/api/v1/**', async route => {
    const path = new URL(route.request().url()).pathname.replace('/api/v1', '')
    if (path === '/me') return route.fulfill({ json: profile })
    if (path === '/auth/csrf') return route.fulfill({ json: { token: 'ui-test-token' } })
    if (route.request().method() !== 'GET') return route.fulfill({ status: 503, json: { message: '测试服务暂时不可用，请重试。' } })
    if (fail) return route.fulfill({ status: 501, json: { message: '未实现' } })
    if (path === '/trips') return route.fulfill({ json: { items: [trip, { ...trip, tripId: '102', origin: { text: '西湖区 · 文三路' } }], nextCursor: null } })
    if (path === '/trips/101') return route.fulfill({ json: trip })
    if (path === '/conversations') return route.fulfill({ json: { items: [{ conversationId: '401', kind: 'DIRECT', unreadCount: 1, lastVisibleMessage: { text: '请问在哪里集合？', createdAt: '2027-01-07T09:00:00Z' }, canSend: true, remainingDirectMessages: 4 }], nextCursor: null } })
    if (path === '/conversations/401/messages') return route.fulfill({ json: { items: [{ messageId: '901', seq: 1, kind: 'TEXT', senderId: '11', text: '请问在哪里集合？', createdAt: '2027-01-07T09:00:00Z' }], nextCursor: null } })
    if (path.includes('/profile')) return route.fulfill({ json: trip.owner })
    return route.fulfill({ json: { items: [], nextCursor: null } })
  })
}
async function noOverflow(page) {
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true)
}

async function touchTargetsMeetMinimum(page) {
  const undersized = await page.locator('button:visible, a:visible, summary:visible, input:not([type="hidden"]):visible, select:visible, textarea:visible, [role="button"]:visible').evaluateAll(elements => elements.flatMap(element => {
    const bounds = element.getBoundingClientRect()
    const width = Number(bounds.width.toFixed(2))
    const height = Number(bounds.height.toFixed(2))
    return width < 44 || height < 44
      ? [{ label: element.getAttribute('aria-label') || element.textContent?.trim().slice(0, 32) || element.tagName, width, height }]
      : []
  }))
  expect(undersized).toEqual([])
}

for (const width of [320, 390, 600, 768, 1024, 1440]) {
  test(`design reference ${width}`, async ({ page }, info) => {
    await page.setViewportSize({ width, height: 900 })
    const reference = fileURLToPath(new URL('../../../docs/design/WAYGO_UI静态页面稿.html', import.meta.url))
    await page.goto(pathToFileURL(reference).href)
    await page.locator('#trips').screenshot({ path: info.outputPath(`reference-trips-${width}.png`) })
  })

  test(`guest layout ${width}`, async ({ page }, info) => {
    await page.setViewportSize({ width, height: 900 })
    await page.route('**/api/v1/me', route => route.fulfill({ status: 401, json: {} }))
    await page.goto('/login')
    await expect(page.getByRole('heading', { name: '登录', exact: true })).toBeVisible()
    await noOverflow(page)
    const brand = await page.locator('.auth-side').boundingBox(), form = await page.locator('.auth-main').boundingBox()
    if (width < 600) expect(form.y).toBeGreaterThan(brand.y)
    else expect(form.x).toBeGreaterThan(brand.x)
    await page.screenshot({ path: info.outputPath(`login-${width}.png`), fullPage: true })
  })

  test(`responsive layout ${width}`, async ({ page }, info) => {
    await page.setViewportSize({ width, height: 900 })
    await fixtures(page)
    const errors = []
    page.on('pageerror', error => errors.push(error.message))
    await page.goto('/trips')
    await expect(page.locator('.trip-card')).toHaveCount(2)
    await expect(page.locator('.trip-card-actions .button').first()).toHaveCSS('min-height', '44px')
    await expect(page.locator('.station-swap')).toHaveCSS('width', '44px')
    await noOverflow(page)
    await touchTargetsMeetMinimum(page)
    const first = await page.locator('.trip-card').first().boundingBox()
    const second = await page.locator('.trip-card').nth(1).boundingBox()
    expect(second.y).toBeGreaterThanOrEqual(first.y + first.height)
    if (width >= 1024) expect(first.width).toBeGreaterThan(900)
    else expect(first.width).toBeLessThanOrEqual(width - 32)
    const stations = page.locator('.station-pair > .station-field')
    const origin = await stations.first().boundingBox(), destination = await stations.nth(1).boundingBox()
    if (width < 600) expect(destination.y).toBeGreaterThan(origin.y)
    else expect(Math.abs(origin.y - destination.y)).toBeLessThan(2)
    await expect(page.locator('.waybar-inner')).toHaveCSS('height', width < 600 ? '56px' : '64px')
    if (width < 600) {
      await expect(page.locator('.bottom-nav')).toBeVisible()
      await expect(page.locator('.bottom-nav a')).toHaveCount(4)
    } else await expect(page.locator('.bottom-nav')).toBeHidden()
    await expect(page).toHaveScreenshot(`trips-${width}.png`, { fullPage: true, animations: 'disabled' })
    await page.goto('/trips/101')
    await expect(page.getByRole('heading', { name: '去杭州东站，刚好一起' })).toBeVisible()
    const main = await page.locator('.detail-main').boundingBox(), aside = await page.locator('.detail-aside').boundingBox()
    if (width >= 1024) expect(aside.x).toBeGreaterThan(main.x)
    else expect(aside.y).toBeGreaterThan(main.y)
    await noOverflow(page)
    await touchTargetsMeetMinimum(page)
    await page.screenshot({ path: info.outputPath(`detail-${width}.png`), fullPage: true })
    for (const path of ['/trips/new', '/my-trips', '/my-applications', '/notifications', '/my-reports', '/profile', '/profile/edit', '/messages']) {
      await page.goto(path)
      await expect(page.locator('main h1').first()).toHaveCount(1)
      await noOverflow(page)
      await touchTargetsMeetMinimum(page)
      await expect(page.getByText('前端骨架已建立', { exact: false })).toHaveCount(0)
      await page.screenshot({ path: info.outputPath(`${path.split('/').filter(Boolean).join('-')}-${width}.png`), fullPage: true })
    }
    await page.goto('/messages/401')
    await expect(page.getByText('请问在哪里集合？').last()).toBeVisible()
    if (width < 600) await expect(page.locator('.conversation-list')).toBeHidden()
    else await expect(page.locator('.conversation-list')).toBeVisible()
    await noOverflow(page)
    await touchTargetsMeetMinimum(page)
    await page.screenshot({ path: info.outputPath(`conversation-${width}.png`), fullPage: true })
    expect(errors).toEqual([])
  })
}

test('mobile navigation, shared layout and form leave prompt', async ({ page }) => {
  await page.addInitScript(() => Object.defineProperty(crypto, 'randomUUID', { value: undefined }))
  await page.setViewportSize({ width: 390, height: 844 })
  await fixtures(page)
  await page.goto('/trips')
  await expect(page.locator('.bottom-nav a')).toHaveCount(4)
  await expect(page.locator('.trip-card')).toHaveCount(2)
  await expect(page.locator('.trip-card.compact')).toHaveCount(0)
  await page.getByLabel('出发地').fill('未保存的地点')
  await page.goto('/trips/new')
  await page.getByLabel('出发地', { exact: true }).fill('浙江大学紫金港校区南门')
  await page.locator('.mobile-task-back').click()
  await expect(page.getByRole('dialog')).toBeVisible()
  await page.getByRole('button', { name: /放弃修改并离开/ }).click()
  await expect(page).toHaveURL(/\/my-trips$/)
  await page.goto('/trips/new')
  await expect(page.locator('.publish-mobile-actions')).toBeVisible()
  await expect(page.locator('.form-desktop-actions')).toBeHidden()
  const actions = page.locator('.publish-mobile-actions button')
  await expect(actions).toHaveCount(3)
  await expect.poll(() => actions.evaluateAll(buttons =>
    new Set(buttons.map(button => button.offsetTop)).size
  )).toBe(1)
  await page.locator('.mobile-preview-action').click()
  await expect(page.getByRole('dialog')).toContainText('行程预览')
  await noOverflow(page)
})

test('missing services show recovery and report keeps input', async ({ page }) => {
  await fixtures(page, true)
  for (const path of ['/trips', '/my-trips', '/my-applications', '/messages', '/notifications', '/my-reports']) {
    await page.goto(path)
    await expect(page.getByRole('alert').first()).toContainText('尚未就绪')
  }
  await page.goto('/my-reports?targetKind=TRIP&targetId=101')
  await page.getByLabel('具体说明').fill('测试举报说明，失败后应当保留。')
  await page.getByRole('button', { name: '提交', exact: true }).click()
  await expect(page.getByRole('alert').first()).toBeVisible()
  await expect(page.getByLabel('具体说明')).toHaveValue('测试举报说明，失败后应当保留。')
  await expect(page.getByRole('status')).toHaveCount(0)
})

test('filters use documented names and preserve route navigation', async ({ page }) => {
  await fixtures(page)
  await page.goto('/trips')
  await page.getByLabel('出发日期', { exact: true }).fill('2027-01-08')
  const requested = page.waitForRequest(request => new URL(request.url()).pathname === '/api/v1/trips' && new URL(request.url()).searchParams.has('from'))
  await page.getByRole('button', { name: '查找行程' }).click()
  const url = new URL((await requested).url())
  expect(url.searchParams.get('minSeats')).toBe('1')
  expect(url.searchParams.get('sort')).toBe('DEPARTURE')
  expect(url.searchParams.get('from')).toMatch(/^2027-01-08T.*\+08:00$/)
})

test('filter refresh keeps current results visible and retry recovers', async ({ page }) => {
  await fixtures(page)
  let failNextRefresh = false
  await page.route('**/api/v1/trips?*', async route => {
    if (route.request().method() !== 'GET') return route.continue()
    if (failNextRefresh) {
      failNextRefresh = false
      return new Promise(resolve => setTimeout(() => resolve(route.fulfill({ status: 503, json: { message: '连接中断，请重试。' } })), 300))
    }
    if (new URL(route.request().url()).searchParams.has('origin')) {
      return new Promise(resolve => setTimeout(() => resolve(route.fulfill({ json: { items: [{ ...trip, tripId: '103' }], nextCursor: null } })), 400))
    }
    return route.fulfill({ json: { items: [trip, { ...trip, tripId: '102' }], nextCursor: null } })
  })
  await page.goto('/trips')
  await expect(page.locator('.trip-card')).toHaveCount(2)
  await page.getByLabel('出发地').fill('杭州')
  await page.getByRole('button', { name: '查找行程' }).click()
  await expect(page.getByRole('status')).toContainText('正在更新')
  await expect(page.locator('.trip-card')).toHaveCount(2)
  await expect(page.locator('.trip-card')).toHaveCount(1)
  failNextRefresh = true
  await page.getByLabel('出发地').fill('上海')
  await page.getByRole('button', { name: '查找行程' }).click()
  await expect(page.getByRole('alert')).toContainText('连接中断')
  await expect(page.locator('.trip-card')).toHaveCount(1)
  await page.getByRole('button', { name: '重新尝试' }).click()
  await expect(page.locator('.trip-card')).toHaveCount(1)
})

test('contact exchange requires explicit consent and keeps failed submissions unsuccessful', async ({ page }) => {
  await fixtures(page)
  await page.route('**/api/v1/trips/101', route => route.fulfill({ json: { ...trip, groupConversationId: '401' } }))
  await page.route('**/api/v1/trips/101/members', route => route.fulfill({ json: { items: [{ userId: '11', nickname: '周周', role: 'OWNER' }], nextCursor: null } }))
  await page.goto('/trips/101')
  await page.getByText('同行成员与联系方式').click()
  await page.getByRole('button', { name: '申请交换联系方式' }).click()
  await expect(page.getByRole('dialog', { name: /向这位同行者申请交换联系方式/ })).toBeVisible()
  await page.getByRole('button', { name: '确认' }).click()
  await expect(page.getByRole('alert')).toContainText('暂时不可用')
  await expect(page.getByRole('status')).toHaveCount(0)
})


for (const width of [390, 1440]) {
  test(`UX-16 page information hierarchy ${width}`, async ({ page }) => {
    await page.setViewportSize({ width, height: 900 })
    await fixtures(page)
    for (const path of ['/trips/101', '/trips/new', '/users/11/profile', '/notifications', '/my-applications', '/profile/blocks', '/my-reports', '/profile/edit', '/messages/401']) {
      await page.goto(path)
      await expect(page.locator('main h1')).toHaveCount(1)
      await expect(page.locator('.task-heading')).toHaveCount(0)
      if (width < 600) {
        await expect(page.locator('.mobile-task-back')).toBeVisible()
        await expect(page.locator('.mobile-task-title')).toBeVisible()
        await expect(page.locator('main > .page > .back')).not.toBeVisible()
        await expect(page.locator('.bottom-nav')).toHaveCount(0)
        if (path === '/messages/401') await expect(page.getByRole('link', { name: '查看通知', exact: true })).toBeHidden()
      } else await expect(page.locator('.mobile-task-back')).toBeHidden()
      await noOverflow(page)
    }
    await page.goto('/trips/101')
    await expect(page.locator('.detail-title > .badge')).toHaveCount(1)
    await expect(page.locator('.join-heading .badge')).toHaveCount(0)
    await page.route('**/api/v1/trips/101', route => route.fulfill({ status: 404, json: {} }))
    await page.reload()
    await expect(page.getByRole('heading', { name: '这条行程当前不可见', exact: true })).toBeVisible()
    await expect(page.locator('.feedback-state .button.primary')).toHaveCount(1)
    await expect(page.getByRole('link', { name: '管理黑名单', exact: true })).toHaveCount(0)
    await noOverflow(page)
  })
}
