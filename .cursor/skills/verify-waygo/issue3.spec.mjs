import { test, expect } from '@playwright/test'
import { randomUUID } from 'node:crypto'

test('issue3 guest retains application destinations', async ({ page }, info) => {
  for (const path of ['/trips/101', '/my-trips', '/my-applications']) {
    await page.goto(path)
    await expect(page).toHaveURL(url => url.pathname === '/login' && url.searchParams.get('redirect') === path)
    await expect(page.getByLabel('邮箱')).toBeEditable()
    await page.screenshot({ path: info.outputPath(path.slice(1).replace('/', '-') + '.png') })
  }
})

const api = '/api/v1'
async function check(response, status, code) {
  expect(response.status(), response.url()).toBe(status)
  const body = await response.json()
  if (code) expect(body.code).toBe(code)
  return body
}
const read = async (ctx, path) => check(await ctx.get(api + path), 200)
async function prepare(ctx, path, data, method = 'POST') {
  const { token } = await read(ctx, '/auth/csrf')
  const headers = { 'X-CSRF-Token': token, 'Idempotency-Key': randomUUID() }
  return () => ctx.fetch(api + path, { method, headers, data, maxRedirects: 0 })
}
async function send(ctx, path, data, status = 200, code, method) {
  const submit = await prepare(ctx, path, data, method)
  return check(await submit(), status, code)
}
async function signup(ctx, nickname) {
  const credentials = { email: 'issue3-' + randomUUID() + '@example.com', password: 'WaygoFixture123' }
  await send(ctx, '/auth/register', credentials, 202)
  await send(ctx, '/auth/login', credentials)
  await send(ctx, '/me/profile', { nickname }, 200, undefined, 'PATCH')
  return ctx
}
const applications = id => '/trips/' + id + '/applications'
const review = (id, action = 'accept') => '/applications/' + id + '/' + action
async function apply(ctx, tripId) {
  const row = await send(ctx, applications(tripId), {}, 201)
  expect(row).toMatchObject({ tripId, status: 'PENDING', applicationId: expect.any(String) })
  return row.applicationId
}
async function seats(owner, id, confirmedCount) {
  expect(await read(owner, '/trips/' + id)).toMatchObject({ confirmedCount, remainingSeats: 1 - confirmedCount })
}
const card = (page, id) => page.getByRole('article').filter({ has: page.getByText('申请 #' + id, { exact: true }) })

test('issue3 review, seat races and application history', async ({ page, request, playwright, baseURL }, info) => {
  test.setTimeout(90000)
  const origin = process.env.WAYGO_API_TARGET
  expect(origin, 'Use run.ps1 issue3 with the isolated local API').toBeTruthy()
  expect(await check(await request.get(origin + '/actuator/health/readiness'), 200)).toMatchObject({ status: 'UP' })
  const extra = []
  async function session(name) {
    const ctx = await playwright.request.newContext({ baseURL })
    extra.push(ctx)
    return signup(ctx, name)
  }
  const start = Math.ceil(Date.now() / 3600000) * 3600000 + 7 * 86400000
  async function publish(owner, minutes) {
    const time = offset => new Date(start + (minutes + offset) * 60000).toISOString()
    const { tripId } = await send(owner, '/trips', {
      origin: { text: '校南门' }, destination: { text: '高铁站' }, timeMode: 'WINDOW',
      departureStart: time(0), departureEnd: time(30), travelMode: 'TAXI', desiredCompanions: 1,
    }, 201)
    expect(tripId).toBeTruthy()
    return tripId
  }
  try {
    const a = await signup(page.request, '申请人甲')
    expect((await read(a, '/me/applications')).items).toEqual([])
    const owner = await signup(request, '发布者甲')
    const other = await session('发布者乙')
    const b = await session('申请人乙')
    const first = await publish(owner, 0)
    await page.goto('/trips/' + first)
    await page.getByRole('button', { name: '申请加入', exact: true }).first().click()
    await page.getByLabel(/申请说明/).fill('一人同行')
    await page.screenshot({ path: info.outputPath('apply.png') })
    const submitted = page.waitForResponse(r => new URL(r.url()).pathname === api + applications(first)
      && r.request().method() === 'POST')
    await page.getByRole('button', { name: '确认提交' }).click()
    const { applicationId: old } = await check(await submitted, 201)
    await page.getByRole('link', { name: '查看我的申请' }).click()
    await expect(card(page, old)).toContainText('待审核')
    await send(a, applications(first), {}, 409, 'STATE_CHANGED')
    expect((await read(owner, applications(first) + '?status=PENDING')).items)
      .toEqual([expect.objectContaining({ applicationId: old, note: '一人同行' })])
    await seats(owner, first, 0)
    await card(page, old).getByText('撤回申请').click()
    await page.getByRole('button', { name: '确认', exact: true }).click()
    await expect(card(page, old)).toContainText('已撤回')
    const primary = await apply(a, first)
    expect(primary).not.toBe(old)
    await send(owner, review(old), undefined, 409, 'STATE_CHANGED')
    await send(other, review(primary), undefined, 403, 'FORBIDDEN')
    const overlap = await publish(other, 15)
    const later = await publish(owner, 180)
    const secondary = await apply(a, overlap)
    const pending = await apply(a, later)
    await seats(owner, first, 0)
    const approvals = await Promise.all([prepare(owner, review(primary)), prepare(other, review(secondary))])
    const conflict = await Promise.all(approvals.map(run => run()))
    expect(conflict.map(r => r.status()).sort()).toEqual([200, 409])
    const success = conflict.findIndex(r => r.status() === 200)
    const accepted = [primary, secondary][success]
    const automatic = [secondary, primary][success]
    expect(await check(conflict[success], 200)).toMatchObject({
      applicationId: accepted, status: 'ACCEPTED', participationId: expect.any(String),
    })
    expect(['TIME_CONFLICT', 'STATE_CHANGED']).toContain((await check(conflict[1 - success], 409)).code)
    await seats(owner, first, 1 - success)
    await seats(other, overlap, success)
    const denied = await publish(owner, 360)
    const rejected = await apply(a, denied)
    await send(owner, review(rejected, 'reject'))
    await send(a, applications(denied), {}, 409, 'STATE_CHANGED')
    await seats(owner, denied, 0)

    const last = await publish(owner, 540)
    const ids = [await apply(a, last), await apply(b, last)]
    await seats(owner, last, 0)
    const submit = await Promise.all(ids.map(id => prepare(owner, review(id))))
    const responses = await Promise.all(submit.map(run => run()))
    expect(responses.map(r => r.status()).sort()).toEqual([200, 409])
    const winner = responses.findIndex(r => r.status() === 200)
    await check(responses[1 - winner], 409, 'TRIP_FULL')
    expect(await check(responses[winner], 200)).toMatchObject({ applicationId: ids[winner], status: 'ACCEPTED' })
    await seats(owner, last, 1)
    const results = (await read(owner, applications(last))).items
    expect(results.filter(x => x.status === 'ACCEPTED').map(x => x.applicationId)).toEqual([ids[winner]])

    const history = (await read(a, '/me/applications')).items
    await info.attach('results.json', { contentType: 'application/json',
      body: JSON.stringify({ history, results, statuses: responses.map(r => r.status()) }) })
    await page.reload()
    expect(history).toHaveLength(6)
    for (const [id, status, label, reason = null] of [
      [old, 'WITHDRAWN', '已撤回', 'USER_WITHDRAWAL'], [automatic, 'WITHDRAWN', '已撤回', 'TIME_CONFLICT'],
      [accepted, 'ACCEPTED', '已接受'], [pending, 'PENDING', '待审核'], [rejected, 'REJECTED', '已拒绝'],
    ]) {
      expect(history.find(x => x.applicationId === id)).toMatchObject({ status, closeReason: reason })
      await expect(card(page, id)).toContainText(label)
      if (reason) await expect(card(page, id)).toContainText(reason === 'TIME_CONFLICT'
        ? '因其他出行安排时间冲突，系统已自动撤回'
        : '你已主动撤回申请')
    }
    const finalState = winner === 0 ? 'ACCEPTED' : 'PENDING'
    expect(results.find(x => x.applicationId === ids[1 - winner]).status).toBe('PENDING')
    expect(history.find(x => x.applicationId === ids[0]).status).toBe(finalState)
    await expect(card(page, ids[0])).toContainText(winner === 0 ? '已接受' : '待审核')
    await page.screenshot({ path: info.outputPath('history.png'), fullPage: true })
  } finally {
    await Promise.all(extra.map(ctx => ctx.dispose()))
  }
})
