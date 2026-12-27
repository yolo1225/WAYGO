import { expect } from '@playwright/test'
import { test, publish, join, read } from './issue5.helpers.mjs'

async function openContacts(actor, tripId) {
  await actor.page.goto(`/trips/${tripId}`)
  await actor.page.getByText('同行成员与联系方式', { exact: true }).click()
}

async function requestOwner(actor, tripId) {
  await openContacts(actor, tripId)
  const ownerRow = actor.page.locator('.applicant').filter({ hasText: '发布者' })
  await ownerRow.getByRole('button', { name: '申请交换联系方式', exact: true }).click()
  await actor.page.getByRole('dialog').getByRole('button', { name: '确认', exact: true }).click()
  await expect(actor.page.getByRole('status').filter({ hasText: '操作已由服务端确认' })).toContainText('操作已由服务端确认')
}

async function resolveRequest(actor, decision) {
  const buttonName = decision === 'accept' ? '同意' : '拒绝'
  await actor.page.locator('article.applicant').filter({ hasText: /交换联系方式/ })
    .getByRole('button', { name: buttonName, exact: true }).click()
  await actor.page.getByRole('dialog').getByRole('button', { name: '确认', exact: true }).click()
  await expect(actor.page.getByRole('status').filter({ hasText: '操作已由服务端确认' })).toContainText('操作已由服务端确认')
}

async function share(actor, secret) {
  await actor.page.getByRole('button', { name: '分享我的联系方式', exact: true }).click()
  await actor.page.getByLabel('联系方式类型').selectOption('WECHAT')
  await actor.page.getByLabel('我的联系方式').fill(secret)
  await actor.page.getByRole('button', { name: '确认分享', exact: true }).click()
  await actor.page.getByRole('dialog').getByRole('button', { name: '确认', exact: true }).click()
  await expect(actor.page.getByRole('status').filter({ hasText: '操作已由服务端确认' })).toContainText('操作已由服务端确认')
}

test('#12 consent, refusal, one-way card, withdrawal and unauthorized reads', async ({ actors }) => {
  const owner = await actors.create('Issue12 联系方式发布者')
  const sender = await actors.create('Issue12 联系方式同行甲')
  const second = await actors.create('Issue12 联系方式同行乙')
  const outsider = await actors.create('Issue12 非同行用户')
  const trip = await publish(owner, await actors.time(), 3)
  await join(owner, sender, trip)
  await join(owner, second, trip)

  await requestOwner(sender, trip.id)
  await openContacts(owner, trip.id)
  await expect(owner.page.locator('article.applicant').filter({ hasText: /交换联系方式/ })).toContainText('待同意')
  await resolveRequest(owner, 'accept')
  await openContacts(sender, trip.id)
  await expect(sender.page.locator('article.applicant').filter({ hasText: /交换联系方式/ })).toContainText('已同意')
  const firstSecret = `issue12-${crypto.randomUUID()}`
  await share(sender, firstSecret)

  await openContacts(owner, trip.id)
  const cardRow = owner.page.locator('article.applicant').filter({ hasText: /交换联系方式/ })
  await cardRow.getByRole('button', { name: '查看对方卡片', exact: true }).click()
  await expect(owner.page.getByText(firstSecret, { exact: true })).toBeVisible()
  const contactRequestId = (await read(owner, `/me/contact-requests?tripId=${trip.id}`)).items[0].requestId
  const requests = await read(owner, `/me/contact-requests?tripId=${trip.id}`)
  const firstCardId = requests.items.find(item => item.requestId === contactRequestId).cards[0].cardId
  const unauthorized = await outsider.context.request.get(`/api/v1/contact-cards/${firstCardId}`)
  expect(unauthorized.status()).toBe(404)

  await openContacts(sender, trip.id)
  await sender.page.getByRole('button', { name: '撤回我的卡片', exact: true }).click()
  await sender.page.getByRole('dialog').getByRole('button', { name: '确认', exact: true }).click()
  await expect(sender.page.getByRole('status').filter({ hasText: '操作已由服务端确认' })).toContainText('操作已由服务端确认')
  const revoked = await owner.context.request.get(`/api/v1/contact-cards/${firstCardId}`)
  expect(revoked.status()).toBe(404)

  await requestOwner(second, trip.id)
  await openContacts(owner, trip.id)
  await resolveRequest(owner, 'reject')
  await openContacts(second, trip.id)
  await expect(second.page.locator('article.applicant').filter({ hasText: /交换联系方式/ })).toContainText('已拒绝')

})

test('#12 expired trip immediately denies a previously shared card', async ({ actors }) => {
  const owner = await actors.create('Issue12 过期发布者')
  const sender = await actors.create('Issue12 过期同行者')
  const otherMember = await actors.create('Issue12 过期同行乙')
  const trip = await publish(owner, await actors.time(), 2)
  await join(owner, sender, trip)
  await join(owner, otherMember, trip)
  await requestOwner(sender, trip.id)
  await openContacts(owner, trip.id)
  await resolveRequest(owner, 'accept')
  await openContacts(sender, trip.id)
  const secret = `issue12-expiry-${crypto.randomUUID()}`
  await share(sender, secret)
  const requests = await read(owner, `/me/contact-requests?tripId=${trip.id}`)
  const cardId = requests.items[0].cards[0].cardId
  await actors.advance(trip.end)
  const expired = await owner.context.request.get(`/api/v1/contact-cards/${cardId}`)
  expect(expired.status()).toBe(404)
})
