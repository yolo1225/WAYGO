import { expect } from '@playwright/test'
import { test, publish, read, write } from './issue5.helpers.mjs'

test('#11 notification list, unread filter, single read and bulk read persist after reload', async ({ actors }) => {
  const owner = await actors.create('Issue6 通知接收者')
  const applicantA = await actors.create('Issue6 申请者甲')
  const applicantB = await actors.create('Issue6 申请者乙')
  const trip = await publish(owner, await actors.time(), 3)
  await write(applicantA, 'POST', `/trips/${trip.id}/applications`, {}, 201)
  await write(applicantB, 'POST', `/trips/${trip.id}/applications`, {}, 201)
  const details = await read(owner, `/trips/${trip.id}`)
  await write(owner, 'PATCH', `/trips/${trip.id}`, { version: details.version, notes: 'Issue6 集合点更新' })

  await owner.page.goto('/notifications')
  await expect(owner.page.getByRole('heading', { name: '通知', exact: true })).toBeVisible()
  const rows = owner.page.locator('button.notification')
  await expect(rows).toHaveCount(2)
  await expect(rows.first().locator('.unread')).toBeVisible()

  await rows.first().click()
  await expect(owner.page).toHaveURL(/\/notifications$/)
  await owner.page.goto('/notifications')
  await expect(rows).toHaveCount(2)
  await expect(rows.first().locator('.unread')).toHaveCount(0)
  await expect(rows.nth(1).locator('.unread')).toBeVisible()

  await owner.page.getByRole('button', { name: '仅看未读', exact: true }).click()
  await expect(rows).toHaveCount(1)
  await owner.page.getByRole('button', { name: '全部标为已读', exact: true }).click()
  await expect(rows).toHaveCount(0)
  await owner.page.reload()
  await expect(rows).toHaveCount(0)

  const persisted = await read(owner, '/notifications?unreadOnly=false&limit=10')
  expect(persisted.unreadCount).toBe(0)
  expect(persisted.items).toHaveLength(2)
  expect(persisted.items.every(item => item.readAt)).toBe(true)

  await applicantA.page.goto('/notifications')
  const applicantRows = applicantA.page.locator('button.notification')
  await expect(applicantRows).toHaveCount(1)
  await expect(applicantRows.first()).toContainText('行程安排已更新')
  await expect(applicantRows.first()).toContainText(trip.id)
})
