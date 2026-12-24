import { test, expect } from '@playwright/test'
import { randomUUID } from 'node:crypto'

const api = '/api/v1'
const applications = id => `/trips/${id}/applications`
const review = id => `/applications/${id}/accept`

async function check(response, status, code) {
  if (response.status() !== status) console.log('API_FAILURE', response.url(), response.status(), await response.text())
  expect(response.status(), response.url()).toBe(status)
  const body = response.status() === 204 ? null : await response.json()
  if (code) expect(body.code).toBe(code)
  return body
}

const read = async (ctx, path) => check(await ctx.get(api + path), 200)

async function send(ctx, path, data, status = 200, code, method = 'POST') {
  const { token } = await read(ctx, '/auth/csrf')
  const response = await ctx.fetch(api + path, {
    method,
    headers: { 'X-CSRF-Token': token, 'Idempotency-Key': randomUUID() },
    data,
    maxRedirects: 0,
  })
  return check(response, status, code)
}

async function signup(ctx, nickname) {
  const credentials = { email: `issue4-${randomUUID()}@example.com`, password: 'WaygoFixture123' }
  await send(ctx, '/auth/register', credentials, 202)
  await send(ctx, '/auth/login', credentials)
  await send(ctx, '/me/profile', { nickname }, 200, undefined, 'PATCH')
  return ctx
}

async function publish(ctx, offsetHours = 0, companions = 2) {
  const start = Math.ceil(Date.now() / 3600000) * 3600000 + 9 * 86400000 + offsetHours * 3600000
  const { tripId } = await send(ctx, '/trips', {
    origin: { text: '校南门' },
    destination: { text: '高铁站' },
    timeMode: 'WINDOW',
    departureStart: new Date(start).toISOString(),
    departureEnd: new Date(start + 30 * 60000).toISOString(),
    travelMode: 'TAXI',
    desiredCompanions: companions,
  }, 201)
  expect(tripId).toBeTruthy()
  return tripId
}

async function apply(ctx, tripId) {
  const result = await send(ctx, applications(tripId), {}, 201)
  expect(result).toMatchObject({ tripId, status: 'PENDING', applicationId: expect.any(String) })
  return result.applicationId
}

test('issue4 lifecycle transitions, seat release, history and notifications', async ({ request, playwright, baseURL }, info) => {
  test.setTimeout(90000)
  const origin = process.env.WAYGO_API_TARGET
  expect(origin, 'Run run.ps1 issue4 with the isolated local API').toBeTruthy()
  expect(await check(await request.get(origin + '/actuator/health/readiness'), 200)).toMatchObject({ status: 'UP' })

  const contexts = []
  async function session(name) {
    const ctx = await playwright.request.newContext({ baseURL })
    contexts.push(ctx)
    return signup(ctx, name)
  }

  try {
    const owner = await session('Issue4 发布者')
    const a = await session('Issue4 同行甲')
    const b = await session('Issue4 同行乙')
    const c = await session('Issue4 同行丙')
    const d = await session('Issue4 同行丁')
    const tripId = await publish(owner)
    const ids = [await apply(a, tripId), await apply(b, tripId), await apply(c, tripId)]

    const paused = await send(owner, `/trips/${tripId}/pause`)
    expect(paused).toMatchObject({ tripId, status: 'ACTIVE', paused: true })
    await send(d, applications(tripId), {}, 409, 'STATE_CHANGED')
    await send(owner, review(ids[0]))
    await send(owner, review(ids[1]))
    expect(await read(owner, `/trips/${tripId}`)).toMatchObject({ paused: true, confirmedCount: 2, remainingSeats: 0 })

    await send(owner, review(ids[2]), undefined, 409, 'TRIP_FULL')

    const firstParticipation = (await read(a, '/me/trips?scope=CURRENT&role=MEMBER')).items
      .find(item => item.tripId === tripId).participationId
    await send(a, `/participations/${firstParticipation}/leave`, { confirmed: true })
    const afterLeave = await read(owner, `/trips/${tripId}`)
    expect(afterLeave).toMatchObject({ paused: true, confirmedCount: 1, remainingSeats: 1 })
    expect((await read(owner, applications(tripId) + '?status=PENDING')).items)
      .toEqual([expect.objectContaining({ applicationId: ids[2], status: 'PENDING' })])
    await send(a, `/participations/${firstParticipation}/leave`, { confirmed: true }, 409, 'STATE_CHANGED')

    const version = afterLeave.version
    await send(owner, `/trips/${tripId}`, { version, notes: '出发前联系集合' }, 200, undefined, 'PATCH')
    const latest = await read(owner, `/trips/${tripId}`)
    await send(owner, `/trips/${tripId}`, {
      version: latest.version,
      origin: { text: '东门' },
    }, 409, 'STATE_CHANGED', 'PATCH')

    const resumed = await send(owner, `/trips/${tripId}/resume`)
    expect(resumed).toMatchObject({ paused: false, confirmedCount: 1, remainingSeats: 1 })
    await send(owner, review(ids[2]))
    expect(await read(owner, `/trips/${tripId}`)).toMatchObject({ confirmedCount: 2, remainingSeats: 0 })
    expect((await read(a, '/me/applications')).items)
      .toEqual(expect.arrayContaining([expect.objectContaining({ applicationId: ids[0], status: 'ACCEPTED', endReason: 'LEFT' })]))
    expect((await read(a, '/notifications')).items.map(item => item.kind)).toContain('MEMBER_LEFT')

    const cancelTrip = await publish(owner, 4)
    const pending = await apply(d, cancelTrip)
    const accepted = await apply(b, cancelTrip)
    await send(owner, review(accepted))
    const cancelled = await send(owner, `/trips/${cancelTrip}/cancel`, { confirmed: true })
    expect(cancelled).toMatchObject({ tripId: cancelTrip, status: 'CANCELLED', confirmedCount: 0 })
    await send(owner, `/trips/${cancelTrip}/resume`, undefined, 409, 'TRIP_EXPIRED')
    await send(owner, `/trips/${cancelTrip}/cancel`, { confirmed: true }, 409, 'TRIP_EXPIRED')
    const history = (await read(d, '/me/applications')).items
    expect(history).toEqual(expect.arrayContaining([
      expect.objectContaining({ applicationId: pending, status: 'TERMINATED', closeReason: 'CANCELLED' }),
    ]))
    expect((await read(d, '/notifications')).items.map(item => item.kind)).toContain('TRIP_CANCELLED')
    expect((await read(b, '/me/trips?scope=HISTORY&role=MEMBER')).items)
      .toEqual(expect.arrayContaining([expect.objectContaining({ tripId: cancelTrip, endReason: 'CANCELLED' })]))

    const republished = await publish(owner, 4)
    expect(republished).not.toBe(cancelTrip)
    const lastSeatTrip = await publish(owner, 12, 1)
    const contenders = [await apply(a, lastSeatTrip), await apply(d, lastSeatTrip)]
    const { token: reviewToken } = await read(owner, '/auth/csrf')
    const results = await Promise.all(contenders.map(applicationId => owner.post(api + review(applicationId), {
      headers: { 'X-CSRF-Token': reviewToken, 'Idempotency-Key': randomUUID() },
    })))
    expect(results.map(response => response.status()).sort()).toEqual([200, 409])
    const rejected = results.find(response => response.status() === 409)
    expect((await rejected.json()).code).toBe('TRIP_FULL')
    expect(await read(owner, `/trips/${lastSeatTrip}`)).toMatchObject({ confirmedCount: 1, remainingSeats: 0 })

    await info.attach('lifecycle-results.json', {
      contentType: 'application/json',
      body: JSON.stringify({ tripId, cancelTrip, ids, pending, accepted, afterLeave, cancelled }),
    })
  } finally {
    await Promise.all(contexts.map(ctx => ctx.dispose()))
  }
})

test('issue4 owner manages pause, edit and cancellation from My Trips', async ({ page }, info) => {
  const owner = await signup(page.request, 'Issue4 页面发布者')
  const tripId = await publish(owner, 8, 1)
  await page.goto('/my-trips?tab=owner')
  await expect(page.getByRole('heading', { name: '我的行程' })).toBeVisible()
  const trip = page.locator('article').filter({ hasText: '校南门' }).filter({ hasText: '高铁站' }).first()
  await expect(trip).toBeVisible()
  await page.screenshot({ path: info.outputPath('my-trips-before.png'), fullPage: true })

  await trip.getByRole('button', { name: /暂停招募|暂停/ }).click()
  await page.getByRole('button', { name: '确认', exact: true }).click()
  await expect(trip).toContainText('已暂停')
  await expect(trip.getByRole('button', { name: /恢复招募|恢复/ })).toBeVisible()

  await trip.getByRole('button', { name: /恢复招募|恢复/ }).click()
  await page.getByRole('button', { name: '确认', exact: true }).click()
  await expect(trip).toContainText('招募中')
  await trip.getByRole('link', { name: /编辑/ }).click()
  await page.getByRole('textbox', { name: /^说明（选填）/ }).fill('页面编辑集合说明')
  await page.getByRole('button', { name: '预览并保存', exact: true }).first().click()
  const editResponse = page.waitForResponse(response => response.url().endsWith(`/trips/${tripId}`) && response.request().method() === 'PATCH')
  await page.getByRole('button', { name: '确认提交', exact: true }).click()
  await check(await editResponse, 200)
  expect((await read(page.request, `/trips/${tripId}`)).notes).toBe('页面编辑集合说明')
  await page.goto('/my-trips?tab=owner')
  await expect(trip).toBeVisible()

  await trip.getByRole('button', { name: /取消行程/ }).click()
  const responsePromise = page.waitForResponse(response => response.url().endsWith(`/trips/${tripId}/cancel`) && response.request().method() === 'POST')
  await page.getByRole('button', { name: '确认', exact: true }).click()
  await check(await responsePromise, 200)
  await expect(trip).toHaveCount(0)
  await expect.poll(async () => (await read(page.request, `/trips/${tripId}`)).status).toBe('CANCELLED')
  await page.screenshot({ path: info.outputPath('my-trips-cancelled.png'), fullPage: true })
  expect((await read(page.request, `/trips/${tripId}`))).toMatchObject({ status: 'CANCELLED' })
})


test('issue4 member leaves through My Trips and retains history', async ({ page, playwright, baseURL }) => {
  const owner = await playwright.request.newContext({ baseURL })
  try {
    await signup(owner, '退出页面发布者')
    await signup(page.request, '退出页面同行者')
    const tripId = await publish(owner, 20, 1)
    const applicationId = await apply(page.request, tripId)
    await send(owner, review(applicationId))
    await page.goto('/my-trips?tab=member')
    const trip = page.locator('article').filter({ hasText: '校南门' }).filter({ hasText: '高铁站' }).first()
    await trip.getByRole('button', { name: /退出行程/ }).click()
    const leaveResponse = page.waitForResponse(response => /\/participations\/[^/]+\/leave$/.test(response.url()) && response.request().method() === 'POST')
    await page.getByRole('button', { name: '确认', exact: true }).click()
    await check(await leaveResponse, 200)
    await expect(trip).toHaveCount(0)
    expect(await read(owner, `/trips/${tripId}`)).toMatchObject({ confirmedCount: 0, remainingSeats: 1 })
    expect((await read(page.request, '/me/trips?scope=HISTORY&role=MEMBER')).items)
      .toEqual(expect.arrayContaining([expect.objectContaining({ tripId, endReason: 'LEFT' })]))
  } finally { await owner.dispose() }
})
