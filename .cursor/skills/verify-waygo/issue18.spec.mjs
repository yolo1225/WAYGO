import { expect } from '@playwright/test'
import { test } from './issue5.helpers.mjs'

// Only the external provider is replaced. Accounts, local catalog and drafts use the real API.
async function provider(page, fail = false, mapFail = false) {
  await page.route('**/api/v1/client-config', route => route.fulfill({ json: {
    amap: { enabled: process.env.WAYGO_AMAP_VERIFY_DISABLED !== '1', webKey: 'issue18-fixture', securityCode: 'issue18-fixture' },
  } }))
  await page.route('https://webapi.amap.com/maps?*', route => route.fulfill({
    contentType: 'application/javascript',
    body: `window.AMap = {
      AutoComplete: class { search(q, cb) {
        window.dispatchEvent(new CustomEvent('fixture:search', {detail:q}));
        setTimeout(() => { cb('${fail ? 'error' : 'complete'}', {tips: [
          {id:'fixture-north',name:q+'北广场',district:'示例市示例区',address:'示例路1号',location:{lng:118,lat:32}},
          {id:'fixture-south',name:q+'南广场',district:'另一示例市',address:'示例路2号',location:[]}
        ]}); window.dispatchEvent(new CustomEvent('fixture:finished', {detail:q})); }, q === '旧词' ? 800 : 10)
      } },
      Map: class { constructor(el) { if (${mapFail}) throw new Error('fixture map failure'); this.el=el; el.textContent='测试地图'; }
        on(event, cb) { if(event==='complete') setTimeout(cb, 10) }
        destroy() {this.el.textContent=''} },
      Marker: class { constructor(options) { this.options=options } setMap(map) {
        map.el.textContent += ' 标记 '+this.options.position.join(',')
      } }
    }; window[new URL(document.currentScript.src).searchParams.get('callback')]();`,
  }))
}

test('I18-01/02/03 selection, lazy map, reselect and manual edit', async ({ actors }) => {
  test.skip(process.env.WAYGO_AMAP_VERIFY_DISABLED === '1', 'Provider disabled pass')
  const actor = await actors.create('地点确认')
  await provider(actor.page)
  await actor.page.goto('/trips/new')
  const input = actor.page.getByRole('combobox', { name: '出发地', exact: true })
  let calls = 0
  actor.page.on('request', req => { if (req.url().includes('/api/v1/places?')) calls++ })
  await input.focus()
  await expect(actor.page.getByRole('listbox', { name: '出发地建议' })).toBeHidden()
  expect(calls).toBe(0)
  await input.fill('示例车站')
  await expect(actor.page.getByRole('option', { name: /示例车站北广场/ })).toBeVisible()
  await input.press('ArrowDown')
  await input.press('Enter')
  await expect(input).toHaveValue('示例车站北广场')
  await expect(actor.page.getByText('测试地图', { exact: true })).toHaveCount(0)
  const mapButton = actor.page.getByRole('button', { name: '查看地图：出发地' })
  await expect(mapButton).toBeVisible()
  await actor.page.getByRole('combobox', { name: '目的地', exact: true }).focus()
  await expect(mapButton).toBeVisible()
  await mapButton.click()
  const panel = actor.page.getByRole('dialog', { name: '确认出发地位置' })
  await expect(panel).toContainText('标记 118,32')
  await panel.getByRole('button', { name: '看好了', exact: true }).click()
  await expect(mapButton).toBeFocused()
  await mapButton.click()
  await panel.getByRole('button', { name: '重新选择', exact: true }).click()
  await expect(input).toBeFocused()
  await input.fill('手填校门')
  await expect(mapButton).toHaveCount(0)
  await input.press('Escape')
  await expect(input).toHaveValue('手填校门')
  const saved = actor.page.waitForRequest(req => req.url().endsWith('/api/v1/trip-drafts') && req.method() === 'POST')
  await actor.page.getByRole('button', { name: '保存草稿', exact: true }).filter({ visible: true }).click()
  const payload = (await saved).postDataJSON()
  expect(payload.fields.origin).toEqual({ text: '手填校门' })
  expect(JSON.stringify(payload)).not.toMatch(/fixture-north|position|district|address/)
  await expect(actor.page.getByText('草稿已保存，可在我的行程中恢复。')).toBeVisible()
})

test('I18-01/04 cleared and stale suggestions do not return', async ({ actors }) => {
  test.skip(process.env.WAYGO_AMAP_VERIFY_DISABLED === '1', 'Provider disabled pass')
  const actor = await actors.create('地点清空')
  await provider(actor.page)
  await actor.page.goto('/trips')
  const input = actor.page.getByRole('combobox', { name: '出发地', exact: true })
  await actor.page.evaluate(() => {
    window.addEventListener('fixture:search', event => { document.body.dataset.searched = event.detail })
    window.addEventListener('fixture:finished', event => { document.body.dataset.finished = event.detail })
  })
  await input.fill('旧词')
  await expect(actor.page.locator('body')).toHaveAttribute('data-searched', '旧词')
  await input.fill('新词')
  await expect(actor.page.getByRole('option', { name: /新词北广场/ })).toBeVisible()
  await input.fill('')
  await expect(actor.page.locator('body')).toHaveAttribute('data-finished', '旧词')
  await expect(actor.page.getByRole('listbox', { name: '出发地建议' })).toBeHidden()
  await expect(actor.page.getByRole('button', { name: /查看地图/ })).toHaveCount(0)
})

test('I18-02 provider failure preserves manual text', async ({ actors }) => {
  test.skip(process.env.WAYGO_AMAP_VERIFY_DISABLED === '1', 'Provider disabled pass')
  const actor = await actors.create('地点兜底')
  await provider(actor.page, true)
  await actor.page.goto('/trips')
  const input = actor.page.getByRole('combobox', { name: '出发地', exact: true })
  await input.fill('手填车站')
  await expect(actor.page.getByText('高德地点联想暂不可用，仍可手动输入。')).toBeVisible()
  await actor.page.getByRole('button', { name: '直接使用「手填车站」', exact: true }).click()
  await expect(input).toHaveValue('手填车站')
  await actor.page.getByRole('button', { name: '查找行程', exact: true }).click()
  await expect.poll(() => new URL(actor.page.url()).searchParams.get('origin')).toBe('手填车站')
})

test('I18-04 disabled provider never loads SDK and local text still works', async ({ actors }) => {
  test.skip(process.env.WAYGO_AMAP_VERIFY_DISABLED !== '1', 'Run separately with provider disabled')
  const actor = await actors.create('未开启地图')
  await provider(actor.page)
  const externalRequests = []
  actor.page.on('request', req => { if (/amap\.com/.test(req.url())) externalRequests.push(req.url()) })
  await actor.page.goto('/trips/new')
  const input = actor.page.getByRole('combobox', { name: '出发地', exact: true })
  await input.fill('手填校门')
  await actor.page.getByRole('button', { name: '直接使用「手填校门」', exact: true }).click()
  await expect(input).toHaveValue('手填校门')
  await expect(actor.page.getByRole('button', { name: /查看地图/ })).toHaveCount(0)
  expect(externalRequests).toEqual([])
})

test('I18-03 missing position hides map and map errors preserve selection', async ({ actors }) => {
  test.skip(process.env.WAYGO_AMAP_VERIFY_DISABLED === '1', 'Provider disabled pass')
  const actor = await actors.create('地图失败')
  await provider(actor.page, false, true)
  await actor.page.goto('/trips/new')
  const input = actor.page.getByRole('combobox', { name: '出发地', exact: true })
  await input.fill('示例车站')
  await actor.page.getByRole('option', { name: /示例车站南广场/ }).click()
  await expect(actor.page.getByRole('button', { name: /查看地图/ })).toHaveCount(0)
  await input.fill('另一车站')
  await actor.page.getByRole('option', { name: /另一车站北广场/ }).click()
  await expect(input).toHaveValue('另一车站北广场')
  await actor.page.getByRole('combobox', { name: '目的地', exact: true }).focus()
  await expect(actor.page.getByRole('button', { name: '查看地图：出发地' })).toBeVisible()
  await actor.page.getByRole('button', { name: '查看地图：出发地' }).click()
  const panel = actor.page.getByRole('dialog', { name: '确认出发地位置' })
  await expect(panel).toContainText('地图暂不可用，已选地点仍保留。')
  await panel.getByRole('button', { name: '重试', exact: true }).click()
  await expect(panel).toContainText('地图暂不可用，已选地点仍保留。')
  await panel.getByRole('button', { name: '看好了', exact: true }).click()
  await expect(input).toHaveValue('另一车站北广场')
})

test('I18-04 selected name saves as text and restored draft has no inferred marker', async ({ actors }) => {
  test.skip(process.env.WAYGO_AMAP_VERIFY_DISABLED === '1', 'Provider disabled pass')
  const actor = await actors.create('地点保存边界')
  await provider(actor.page)
  await actor.page.goto('/trips/new')
  const input = actor.page.getByRole('combobox', { name: '出发地', exact: true })
  await input.fill('示例车站')
  await actor.page.getByRole('option', { name: /示例车站北广场/ }).click()
  const saved = actor.page.waitForResponse(res => res.url().endsWith('/api/v1/trip-drafts') && res.request().method() === 'POST')
  await actor.page.getByRole('button', { name: '保存草稿', exact: true }).filter({ visible: true }).click()
  const response = await saved
  expect(response.status()).toBe(201)
  expect(response.request().postDataJSON().fields.origin).toEqual({ text: '示例车站北广场' })
  const { draftId } = await response.json()
  await actor.page.goto(`/trips/new?draftId=${draftId}`)
  await expect(input).toHaveValue('示例车站北广场')
  await expect(actor.page.getByRole('button', { name: /查看地图/ })).toHaveCount(0)
})

test('I18-05 runtime configuration is authenticated, uncached and explicitly projected', async ({ actors, request }) => {
  const actor = await actors.create('运行时配置')
  const response = await actor.context.request.get('/api/v1/client-config')
  expect(response.status()).toBe(200)
  expect(response.headers()['cache-control']).toBe('no-store')
  const config = await response.json()
  expect(Object.keys(config)).toEqual(['amap'])
  expect(Object.keys(config.amap).sort()).toEqual(['enabled', 'securityCode', 'webKey'])
  expect(typeof config.amap.enabled).toBe('boolean')
  if (!config.amap.enabled) expect(config.amap).toEqual({ enabled: false, webKey: '', securityCode: '' })
  const guest = await request.get('/api/v1/client-config')
  expect(guest.status()).toBe(401)
})

