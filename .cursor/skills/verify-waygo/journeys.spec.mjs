import { test, expect } from '@playwright/test'

test.beforeEach(async ({ page }) => {
  await page.goto('/')
  await expect(page).toHaveURL(/\/login\?redirect=\/trips$/)
  await expect(page.getByRole('heading', { name: '登录', exact: true })).toBeVisible()
  await expect(page.getByLabel('邮箱')).toBeEditable()
})

test('doctor', async () => {})

test('login feedback', async ({ page }, info) => {
  await page.getByLabel('邮箱').fill('waygo-verification@example.com')
  await page.getByLabel('密码').fill('fixture-password')
  await page.screenshot({ path: info.outputPath('before-submit.png') })
  await page.getByRole('button', { name: '登录并继续', exact: true }).click()
  await expect(page.getByRole('alert')).toBeVisible()
  await expect(page).toHaveURL(/\/login\?redirect=\/trips$/)
  await page.screenshot({ path: info.outputPath('after-submit.png') })
})

test('registration navigation', async ({ page }, info) => {
  await page.screenshot({ path: info.outputPath('before-register.png') })
  await page.getByRole('link', { name: '还没有账号？注册' }).click()
  await expect(page).toHaveURL(/\/register(?:\?|$)/)
  await expect(page.getByRole('heading', { name: '注册', exact: true })).toBeVisible()
  await expect(page.getByLabel('邮箱')).toBeEditable()
  await expect(page.getByLabel('密码')).toBeEditable()
  await expect(page.getByLabel('昵称')).toHaveCount(0)
  await page.screenshot({ path: info.outputPath('registration.png') })
  await page.getByRole('link', { name: '已有账号？登录' }).click()
  await expect(page).toHaveURL(/\/login(?:\?|$)/)
})

test('protected navigation', async ({ page }, info) => {
  await page.screenshot({ path: info.outputPath('before-navigation.png') })
  // Guest pages intentionally hide signed-in navigation; exercise actual protected deep links.
  for (const target of ['/my-trips', '/profile', '/trips']) {
    await page.goto(target)
    await expect.poll(() => new URL(page.url()).searchParams.get('redirect')).toBe(target)
    await expect(page.getByRole('heading', { name: '登录', exact: true })).toBeVisible()
  }
  await page.screenshot({ path: info.outputPath('after-navigation.png') })
})
