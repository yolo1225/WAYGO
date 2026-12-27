import { test, expect } from '@playwright/test'

const email = process.env.WAYGO_ISSUE2_EMAIL
const password = process.env.WAYGO_ISSUE2_PASSWORD
const viewerEmail = process.env.WAYGO_ISSUE2_VIEWER_EMAIL
const viewerPassword = process.env.WAYGO_ISSUE2_VIEWER_PASSWORD

test('issue2 saves a real draft and keeps it out of the public hall', async ({ page }, info) => {
  test.setTimeout(120000)
  expect(email, 'Set WAYGO_ISSUE2_EMAIL to a user with a completed profile').toBeTruthy()
  expect(password, 'Set WAYGO_ISSUE2_PASSWORD to that user password').toBeTruthy()
  expect(viewerEmail, 'Set WAYGO_ISSUE2_VIEWER_EMAIL to a second user with a completed profile').toBeTruthy()
  expect(viewerPassword, 'Set WAYGO_ISSUE2_VIEWER_PASSWORD to that user password').toBeTruthy()

  await page.goto('/login')
  await page.getByLabel('邮箱').fill(email)
  await page.getByLabel('密码').fill(password)
  await page.getByRole('button', { name: '登录并继续' }).click()
  await expect(page).toHaveURL(/\/trips(?:\?.*)?$/)

  await page.getByRole('link', { name: '发布行程' }).click()
  await expect(page).toHaveURL(/\/trips\/new(?:\?.*)?$/)
  await expect(page.getByRole('heading', { name: '路线与时间', exact: true })).toBeVisible()
  await page.getByLabel('出发地').fill('Issue2 验收出发点')
  await page.screenshot({ path: info.outputPath('draft-before-save.png') })

  const [saved] = await Promise.all([
    page.waitForResponse(response => new URL(response.url()).pathname === '/api/v1/trip-drafts'
      && response.request().method() === 'POST'),
    page.getByRole('button', { name: '保存草稿' }).first().click(),
  ])
  expect(saved.status()).toBe(201)
  const draft = await saved.json()
  expect(draft).toMatchObject({ draftId: expect.any(String), version: expect.any(String) })
  expect(draft.fields).toMatchObject({ origin: { text: 'Issue2 验收出发点' } })
  await expect(page.getByRole('region', { name: '操作提示' }).getByRole('status').filter({ hasText: '草稿已保存' })).toContainText('草稿已保存')
  await expect(page.locator('p.success')).toHaveCount(0)
  await page.screenshot({ path: info.outputPath('draft-saved.png') })

  const draftList = await page.request.get('/api/v1/trip-drafts')
  expect(draftList.status()).toBe(200)
  expect(await draftList.json()).toMatchObject({
    items: expect.arrayContaining([expect.objectContaining({ draftId: draft.draftId })]),
  })

  const hall = await page.request.get('/api/v1/trips')
  expect(hall.status()).toBe(200)
  const hallData = await hall.json()
  expect(hallData.items).not.toEqual(expect.arrayContaining([
    expect.objectContaining({ tripId: draft.draftId }),
  ]))

  const csrfResponse = await page.request.get('/api/v1/auth/csrf')
  const csrf = (await csrfResponse.json()).token
  const invalidPublish = await page.request.post(`/api/v1/trip-drafts/${draft.draftId}/publish`, {
    data: { version: draft.version },
    headers: { 'X-CSRF-Token': csrf, 'Idempotency-Key': crypto.randomUUID() },
  })
  expect(invalidPublish.status()).toBe(400)
  const retainedDraft = await page.request.get(`/api/v1/trip-drafts/${draft.draftId}`)
  expect(retainedDraft.status()).toBe(200)
  const start = new Date()
  start.setUTCDate(start.getUTCDate() + 10 + Math.floor(Math.random() * 300))
  start.setUTCHours(Math.floor(Math.random() * 24), Math.floor(Math.random() * 60), 0, 0)
  const tripFields = {
    origin: { text: 'Issue2 验收出发点' },
    destination: { text: 'Issue2 验收目的地' },
    timeMode: 'EXACT',
    departureStart: start.toISOString(),
    departureEnd: start.toISOString(),
    arrivalDeadline: null,
    travelMode: 'TAXI',
    desiredCompanions: 2,
    passengerSeats: null,
    notes: 'Issue2 API 验收',
    costNotes: null,
  }
  const savedDraft = await page.request.patch(`/api/v1/trip-drafts/${draft.draftId}`, {
    data: { version: draft.version, fields: tripFields },
    headers: { 'X-CSRF-Token': csrf },
  })
  expect(savedDraft.status()).toBe(200)
  const completeDraft = await savedDraft.json()
  const staleSave = await page.request.patch(`/api/v1/trip-drafts/${draft.draftId}`, {
    data: { version: draft.version, fields: { notes: '过期版本不应覆盖新草稿' } },
    headers: { 'X-CSRF-Token': csrf },
  })
  expect(staleSave.status()).toBe(409)
  expect(await staleSave.json()).toMatchObject({ code: 'STATE_CHANGED' })
  const idempotencyKey = crypto.randomUUID()
  const publishResponse = await page.request.post(`/api/v1/trip-drafts/${draft.draftId}/publish`, {
    data: { version: completeDraft.version },
    headers: { 'X-CSRF-Token': csrf, 'Idempotency-Key': idempotencyKey },
  })
  expect(publishResponse.status()).toBe(201)
  const published = await publishResponse.json()
  expect(published).toMatchObject({ tripId: expect.any(String), status: 'ACTIVE', capacity: 2, remainingSeats: 2 })

  const replay = await page.request.post(`/api/v1/trip-drafts/${draft.draftId}/publish`, {
    data: { version: completeDraft.version },
    headers: { 'X-CSRF-Token': csrf, 'Idempotency-Key': idempotencyKey },
  })
  expect(replay.status()).toBe(201)
  expect(await replay.json()).toMatchObject({ tripId: published.tripId })
  const idempotencyConflict = await page.request.post(`/api/v1/trip-drafts/${draft.draftId}/publish`, {
    data: { version: '999' },
    headers: { 'X-CSRF-Token': csrf, 'Idempotency-Key': idempotencyKey },
  })
  expect(idempotencyConflict.status()).toBe(409)
  expect(await idempotencyConflict.json()).toMatchObject({ code: 'IDEMPOTENCY_CONFLICT' })

  const removedDrafts = await page.request.get('/api/v1/trip-drafts')
  expect((await removedDrafts.json()).items).not.toEqual(expect.arrayContaining([
    expect.objectContaining({ draftId: draft.draftId }),
  ]))
  const privateDraftResponse = await page.request.post('/api/v1/trip-drafts', {
    data: { fields: { origin: { text: 'Issue2 私有草稿' } } },
    headers: { 'X-CSRF-Token': csrf },
  })
  expect(privateDraftResponse.status()).toBe(201)
  const privateDraft = await privateDraftResponse.json()
  const deletableDraftResponse = await page.request.post('/api/v1/trip-drafts', {
    data: { fields: {} },
    headers: { 'X-CSRF-Token': csrf },
  })
  expect(deletableDraftResponse.status()).toBe(201)
  const deletableDraft = await deletableDraftResponse.json()
  const deleteDraftResponse = await page.request.delete(`/api/v1/trip-drafts/${deletableDraft.draftId}`, {
    headers: { 'X-CSRF-Token': csrf },
  })
  expect(deleteDraftResponse.status()).toBe(204)
  const deletedDraft = await page.request.get(`/api/v1/trip-drafts/${deletableDraft.draftId}`)
  expect(deletedDraft.status()).toBe(404)

  const directStart = new Date(start.getTime() + 24 * 60 * 60 * 1000).toISOString()
  const directFields = {
    ...tripFields,
    origin: { text: 'Issue2 直接发布出发点' },
    destination: { text: 'Issue2 直接发布目的地' },
    departureStart: directStart,
    departureEnd: directStart,
  }
  await page.getByRole('link', { name: '我的行程', exact: true }).click()
  await page.getByRole('link', { name: /发布行程/ }).click()
  await page.getByLabel('出发地').fill(directFields.origin.text)
  await page.getByLabel('目的地').fill(directFields.destination.text)
  await page.getByLabel('时间安排').selectOption('EXACT')
  const beijingStart = new Date(Date.parse(directStart) + 8 * 60 * 60 * 1000).toISOString().slice(0, 16)
  await page.getByLabel('最早出发').fill(beijingStart)
  await page.getByRole('button', { name: '预览并发布', exact: true }).last().click()
  const [direct] = await Promise.all([
    page.waitForResponse(response => new URL(response.url()).pathname === '/api/v1/trips'
      && response.request().method() === 'POST'),
    page.getByRole('dialog', { name: '确认发布行程' })
      .getByRole('button', { name: '确认提交', exact: true }).click(),
  ])
  expect(direct.status()).toBe(201)
  const directTrip = await direct.json()
  expect(directTrip).toMatchObject({ status: 'ACTIVE', capacity: 2, remainingSeats: 2 })
  await expect(page).toHaveURL(new RegExp('/trips/' + directTrip.tripId + '$'))
  await expect(page.getByRole('heading', {
    name: `去${directFields.destination.text}，刚好一起`,
  })).toBeVisible()

  const conflicting = await page.request.post('/api/v1/trips', {
    data: directFields,
    headers: { 'X-CSRF-Token': csrf, 'Idempotency-Key': crypto.randomUUID() },
  })
  expect(conflicting.status()).toBe(409)
  expect(await conflicting.json()).toMatchObject({ code: 'TIME_CONFLICT' })

  const logout = await page.request.post('/api/v1/auth/logout', {
    headers: { 'X-CSRF-Token': csrf },
  })
  expect(logout.status()).toBe(204)
  await page.goto('/login')
  await page.getByLabel('邮箱').fill(viewerEmail)
  await page.getByLabel('密码').fill(viewerPassword)
  await page.getByRole('button', { name: '登录并继续' }).click()
  await expect(page).toHaveURL(/\/trips(?:\?.*)?$/)

  const hiddenDraft = await page.request.get(`/api/v1/trip-drafts/${privateDraft.draftId}`)
  expect(hiddenDraft.status()).toBe(404)
  const viewerDrafts = await page.request.get('/api/v1/trip-drafts')
  expect(await viewerDrafts.json()).toMatchObject({ items: [] })

  const list = await page.request.get(`/api/v1/trips?origin=${encodeURIComponent('Issue2 验收出发点')}&sort=DEPARTURE`)
  expect(list.status()).toBe(200)
  expect(await list.json()).toMatchObject({
    items: expect.arrayContaining([expect.objectContaining({ tripId: published.tripId })]),
  })
  const detail = await page.request.get(`/api/v1/trips/${published.tripId}`)
  expect(detail.status()).toBe(200)
  expect(await detail.json()).toMatchObject({
    tripId: published.tripId,
    status: 'ACTIVE',
    departureStart: start.toISOString().replace('.000Z', 'Z'),
    origin: { text: 'Issue2 验收出发点' },
    destination: { text: 'Issue2 验收目的地' },
    owner: { userId: expect.any(String) },
  })
})
