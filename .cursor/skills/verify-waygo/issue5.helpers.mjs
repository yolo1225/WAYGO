import { test as base, expect } from '@playwright/test'
import { randomUUID } from 'node:crypto'

export async function check(response, status = 200) {
  const body = response.status() === 204 ? null : await response.json()
  expect(response.status(), `${response.url()} ${JSON.stringify(body)}`).toBe(status)
  return body
}

export async function read(actor, path) {
  return check(await actor.context.request.get('/api/v1' + path))
}

export async function write(actor, method, path, data, status = 200) {
  const { token } = await read(actor, '/auth/csrf')
  return check(await actor.context.request.fetch('/api/v1' + path, {
    method, data, maxRedirects: 0,
    headers: { 'X-CSRF-Token': token, 'Idempotency-Key': randomUUID() },
  }), status)
}

function localOrigin(value, label) {
  const url = new URL(value)
  if (!['http:', 'https:'].includes(url.protocol) || !['localhost', '127.0.0.1', '[::1]'].includes(url.hostname)
    || url.pathname !== '/' || url.search || url.hash || url.username || url.password) {
    throw new Error(`${label} must be a local HTTP(S) origin`)
  }
  return url.origin
}

export const test = base.extend({
  actors: async ({ browser, baseURL, request }, use, info) => {
    const api = localOrigin(process.env.WAYGO_API_TARGET, 'WAYGO_API_TARGET')
    expect(await check(await request.get(api + '/actuator/health/readiness'))).toMatchObject({ status: 'UP' })
    const control = localOrigin(process.env.WAYGO_ISSUE5_CONTROL_URL || 'http://127.0.0.1:18085', 'WAYGO_ISSUE5_CONTROL_URL')
    const token = process.env.WAYGO_ISSUE5_CONTROL_TOKEN
    if (!token || token.length < 24) throw new Error('Set WAYGO_ISSUE5_CONTROL_TOKEN in both terminals and start issue5-server.ps1')
    const headers = { 'X-Issue5-Control-Token': token }
    const time = async () => {
      const result = await check(await request.get(control + '/clock', { headers }))
      expect(result.environment).toBe('issue5-test')
      return result.instant
    }
    await time()
    const all = []
    const create = async name => {
      const context = await browser.newContext({ baseURL, viewport: { width: 390, height: 844 } })
      // Playwright Test starts tracing for contexts created through its browser fixture.
      const actor = { context, page: await context.newPage(), name, frames: [], sockets: [] }
      all.push(actor)
      actor.page.on('websocket', socket => {
        actor.sockets.push(socket)
        for (const event of ['framesent', 'framereceived']) socket.on(event, frame => {
          try { actor.frames.push({ direction: event, ...JSON.parse(frame.payload.toString()) }) } catch { /* Non-JSON transport frames are irrelevant. */ }
        })
      })
      const credentials = { email: `issue5-${randomUUID()}@example.com`, password: 'WaygoFixture123' }
      await write(actor, 'POST', '/auth/register', credentials, 202)
      actor.id = (await write(actor, 'POST', '/auth/login', credentials)).userId
      await write(actor, 'PATCH', '/me/profile', { nickname: name })
      return actor
    }
    try {
      await use({ create, time, permissions: async (actor, permissions) => {
        await check(await request.post(control + '/report-permissions', { headers, data: { userId: actor.id, permissions } }), 204)
      }, operator: async (actor, enabled = true) => {
        await check(await request.post(control + '/report-permissions', { headers, data: { userId: actor.id, permissions: [], operator: enabled } }), 204)
      }, advance: async instant => {
        const result = await check(await request.post(control + '/clock', { headers, data: { instant } }))
        expect(Date.parse(result.instant)).toBe(Date.parse(instant))
      } })
    } finally {
      const cleanup = await Promise.allSettled(all.map(async (actor, index) => {
        try {
          if (!actor.page.isClosed()) {
            const path = info.outputPath(`actor-${index}.png`)
            await actor.page.screenshot({ path, fullPage: true, timeout: 5000 })
            await info.attach(`actor-${index}`, { path, contentType: 'image/png' })
          }
          await info.attach(`actor-${index}-protocol`, { body: JSON.stringify(actor.frames, null, 2), contentType: 'application/json' })
        } finally {
          await actor.context.close()
        }
      }))
      const failures = cleanup.filter(item => item.status === 'rejected')
      if (failures.length) throw new AggregateError(failures.map(item => item.reason), 'Issue 5 evidence or cleanup failed')
    }
  },
})

test.setTimeout(120000)

export async function publish(owner, instant, companions = 2) {
  const start = Math.ceil(Date.parse(instant) / 3600000) * 3600000 + 3 * 86400000
  const end = new Date(start + 30 * 60000).toISOString()
  const { tripId } = await write(owner, 'POST', '/trips', {
    origin: { text: 'Issue5 校南门' }, destination: { text: 'Issue5 高铁站' },
    timeMode: 'WINDOW', departureStart: new Date(start).toISOString(), departureEnd: end,
    travelMode: 'TAXI', desiredCompanions: companions,
  }, 201)
  return { id: tripId, end }
}

export async function join(owner, member, trip) {
  const { applicationId } = await write(member, 'POST', `/trips/${trip.id}/applications`, {}, 201)
  return write(owner, 'POST', `/applications/${applicationId}/accept`)
}

export async function consult(actor, trip) {
  await actor.page.goto(`/trips/${trip.id}`)
  // The mobile layout contains a second, hidden desktop action.
  await actor.page.getByRole('button', { name: '咨询行程', exact: true }).filter({ visible: true }).click()
  await expect(actor.page).toHaveURL(/\/messages\/[1-9][0-9]*$/)
  const id = new URL(actor.page.url()).pathname.split('/').at(-1)
  await ready(actor)
  return id
}

export async function ready(actor) {
  await expect(actor.page.getByRole('status').filter({ hasText: '实时服务已连接' })).toBeVisible()
}

export async function open(actor, id) {
  await actor.page.goto(`/messages/${id}`)
  await ready(actor)
}

export const bubbles = actor => actor.page.locator('.chat-body .message p')

export async function send(actor, text) {
  await actor.page.getByRole('textbox', { name: '消息内容' }).fill(text)
  await actor.page.getByRole('button', { name: '发送', exact: true }).click()
  await expect(actor.page.getByRole('textbox', { name: '消息内容' })).toHaveValue('')
  await expect(bubbles(actor).filter({ hasText: new RegExp('^' + text.replace(/[.*+?^${}()|[\]\\]/g, '\\$&') + '$') })).toHaveCount(1)
}

export async function history(actor, id) {
  return (await read(actor, `/conversations/${id}/messages?limit=100`)).items
}

export async function summary(actor, id) {
  return (await read(actor, '/conversations')).items.find(item => item.conversationId === id)
}

export async function follow(actor) {
  await actor.page.getByRole('button', { name: /^(关注|关注对方)$/ }).click()
  await expect(actor.page.getByRole('button', { name: /^(取消关注|已关注)$/ })).toBeVisible()
}

export async function leaveThroughPage(actor) {
  await actor.page.goto('/my-trips?tab=member')
  const trip = actor.page.locator('article').filter({ hasText: 'Issue5 校南门' }).first()
  await trip.getByRole('button', { name: /退出行程/ }).click()
  const response = actor.page.waitForResponse(item => /\/participations\/[^/]+\/leave$/.test(item.url()) && item.request().method() === 'POST')
  await actor.page.getByRole('button', { name: '确认', exact: true }).click()
  await check(await response)
}

export async function cancelThroughPage(owner) {
  await owner.page.goto('/my-trips?tab=owner')
  const trip = owner.page.locator('article').filter({ hasText: 'Issue5 校南门' }).first()
  await trip.getByRole('button', { name: /取消行程/ }).click()
  const response = owner.page.waitForResponse(item => /\/trips\/[^/]+\/cancel$/.test(item.url()) && item.request().method() === 'POST')
  await owner.page.getByRole('button', { name: '确认', exact: true }).click()
  await check(await response)
}

/** Real upstream traffic, with an optional dropped frame or explicit connection failure. */
export async function transport(actor, shouldDrop = () => false) {
  const connections = []
  const sent = []
  const received = []
  await actor.page.routeWebSocket('**/ws/v1', pageSocket => {
    const server = pageSocket.connectToServer()
    connections.push({ pageSocket, server })
    pageSocket.onMessage(message => {
      sent.push(JSON.parse(message.toString()))
      server.send(message)
    })
    server.onMessage(message => {
      const frame = JSON.parse(message.toString())
      received.push(frame)
      if (!shouldDrop(frame)) pageSocket.send(message)
    })
  })
  return {
    sent, received,
    disconnect: async () => {
      for (const { pageSocket, server } of connections.splice(0)) {
        await pageSocket.close({ code: 1012, reason: 'Issue5 network interruption' })
        await server.close({ code: 1000, reason: 'Issue5 network interruption' })
      }
    },
  }
}
