import type { Page } from '@playwright/test'
import type { FeedDiscoveryResponse } from '../src/api/types'
import { expect, test } from './support/fixtures'

// 피드 찾기 중 jsdom으로 확인할 수 없는 것: "피드 찾기" 버튼의 브라우저 검증(주소 칸만 reportValidity),
// 후보를 골라도 누른 버튼에 머무는 포커스, 채운 칸으로 실제 등록까지

const url = (page: Page) => page.getByRole('textbox', { name: '주소 (피드 URL)' })
const name = (page: Page) => page.getByRole('textbox', { name: '이름', exact: true })
const findButton = (page: Page) => page.getByRole('button', { name: '피드 찾기' })

const found: FeedDiscoveryResponse = {
  finalUrl: null,
  feeds: [
    {
      url: 'https://blog.example.com/feed.xml',
      title: '예시 블로그',
      type: 'RSS',
      registeredSourceId: null,
    },
    {
      url: 'https://blog.example.com/atom.xml',
      title: '예시 블로그 (Atom)',
      type: 'ATOM',
      registeredSourceId: null,
    },
  ],
}

test('주소 칸만 검사하고 찾는다: 비었거나 http가 아니면 막고 그 칸으로 간다 (이름은 비어도 됨)', async ({
  page,
  api,
}) => {
  api.on('POST', '/api/sources/feed-discovery', () => ({ status: 200, body: found }))
  await page.goto('/sources/new')

  await findButton(page).click()
  await expect(url(page)).toBeFocused()
  await expect(url(page)).toHaveJSProperty('validity.valueMissing', true)

  await url(page).fill('ftp://blog.example.com')
  await findButton(page).click()
  await expect(url(page)).toBeFocused()
  await expect(url(page)).toHaveJSProperty('validity.customError', true)

  await url(page).fill('https://blog.example.com')
  await findButton(page).click()
  await expect(page.getByText('피드 2개를 찾았습니다.')).toBeVisible()
  // 막힌 두 번은 보내지 않았다
  expect(api.requestsTo('POST', '/api/sources/feed-discovery').map((r) => r.body)).toEqual([
    { url: 'https://blog.example.com' },
  ])
})

test('후보를 고르면 포커스는 누른 버튼에 머물고, 채운 주소·이름으로 등록한다', async ({
  page,
  api,
}) => {
  api.on('POST', '/api/sources/feed-discovery', () => ({ status: 200, body: found }))
  await page.goto('/sources/new')
  await url(page).fill('https://blog.example.com')
  await findButton(page).click()

  const pickAtom = page.getByRole('button', { name: "'예시 블로그 (Atom)' 피드 쓰기" })
  await pickAtom.click()
  await expect(pickAtom).toBeFocused()
  await expect(url(page)).toHaveValue('https://blog.example.com/atom.xml')
  await expect(name(page)).toHaveValue('예시 블로그 (Atom)')
  await expect(page.getByText('✓ 주소 칸에 넣음')).toBeVisible()

  // 마음을 바꿔 다른 후보: 자동으로 채운 이름도 따라간다
  const pickRss = page.getByRole('button', { name: "'예시 블로그' 피드 쓰기" })
  await pickRss.click()
  await expect(pickRss).toBeFocused()
  await expect(url(page)).toHaveValue('https://blog.example.com/feed.xml')
  await expect(name(page)).toHaveValue('예시 블로그')

  await page.getByRole('button', { name: '등록', exact: true }).click()

  await expect(page).toHaveURL('/sources')
  await expect(page.getByRole('heading', { name: '예시 블로그' })).toBeVisible()
  expect(api.requestsTo('POST', '/api/sources').map((r) => r.body)).toEqual([
    {
      name: '예시 블로그',
      type: 'RSS',
      url: 'https://blog.example.com/feed.xml',
      fetchIntervalMinutes: 30,
    },
  ])
})
