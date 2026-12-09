import { expect, test } from './support/fixtures'
import { item, items, source } from './support/data'

// 기사 목록 중 jsdom으로 확인할 수 없는 것: 실제 주소창·뒤로 가기·새로 고침, 브라우저가 보내기를 막는 것, 새 탭

const titles = (page: import('@playwright/test').Page) =>
  page.getByRole('article').getByRole('heading')

test('"더 보기"로 다음 페이지를 붙이고, 마지막이면 알린다', async ({ page, api }) => {
  api.items = items(25)
  await page.goto('/')
  await expect(page.getByRole('article')).toHaveCount(20)

  await page.getByRole('button', { name: '더 보기' }).click()

  await expect(page.getByRole('article')).toHaveCount(25)
  await expect(page.getByText('마지막 기사입니다.')).toBeVisible()
  expect(api.requestsTo('GET', '/api/items').map((r) => r.query.get('cursor'))).toEqual([
    null,
    '20',
  ])
})

test('라벨·검색 조건은 주소에 남아, 뒤로 가기와 새로 고침에도 같은 목록이 보인다', async ({
  page,
  api,
}) => {
  api.sources = [source(1, '뉴스', { labels: ['AI'] }), source(2, '블로그')]
  api.items = [
    item(4, { title: '경제 전망', source: { id: 1, name: '뉴스' } }),
    item(3, { title: '경제 블로그', source: { id: 2, name: '블로그' } }),
    item(2, { title: 'AI 소식', source: { id: 1, name: '뉴스' } }),
    item(1, { title: '일상', source: { id: 2, name: '블로그' } }),
  ]
  const search = page.getByRole('searchbox', { name: '검색' })
  const chip = (name: string) =>
    page.getByRole('group', { name: '라벨' }).getByRole('button', { name, exact: true })

  await page.goto('/')
  await chip('AI').click()
  await expect(titles(page)).toHaveText(['경제 전망', 'AI 소식'])
  await search.fill('경제')
  await search.press('Enter')
  await expect(titles(page)).toHaveText(['경제 전망'])
  await chip('AI').click() // 고른 칩을 다시 누르면 해제
  await expect(titles(page)).toHaveText(['경제 전망', '경제 블로그'])
  await expect(page).toHaveURL('/?q=경제')

  await page.goBack()
  await expect(titles(page)).toHaveText(['경제 전망'])
  await expect(chip('AI')).toHaveAttribute('aria-pressed', 'true')
  await expect(search).toHaveValue('경제')

  await page.reload()
  await expect(titles(page)).toHaveText(['경제 전망'])
  await expect(chip('AI')).toHaveAttribute('aria-pressed', 'true')
  await expect(search).toHaveValue('경제')

  await page.goBack()
  await expect(titles(page)).toHaveText(['경제 전망', 'AI 소식'])
  await expect(search).toHaveValue('')
  await page.goBack()
  await expect(titles(page)).toHaveText(['경제 전망', '경제 블로그', 'AI 소식', '일상'])
  await expect(chip('전체')).toHaveAttribute('aria-pressed', 'true')
})

test('검색어가 한도를 넘으면 브라우저가 보내기를 막고, 고치면 검색한다', async ({ page, api }) => {
  api.items = [item(1, { title: 'a b 기사' })]
  await page.goto('/')
  await expect(page.getByRole('article')).toHaveCount(1)
  const search = page.getByRole('searchbox', { name: '검색' })

  await search.fill('a b c d e f')
  await expect(page.getByText('검색어는 5단어까지 넣을 수 있습니다. (지금 6단어)')).toBeVisible()
  await search.press('Enter')
  await expect(search).toHaveJSProperty('validity.customError', true)

  await search.fill('a b')
  await search.press('Enter')
  await expect(page).toHaveURL((url) => url.searchParams.get('q') === 'a b')
  // 한도를 넘었을 때는 요청이 나가지 않았다 (처음 목록 + 고친 검색어)
  expect(api.requestsTo('GET', '/api/items').map((r) => r.query.get('q'))).toEqual([null, 'a b'])
})

test('원문은 새 탭으로 열리고, 열린 페이지는 이 화면에 접근하지 못하며 어디서 왔는지도 모른다', async ({
  page,
  api,
  context,
}) => {
  api.items = [item(1, { title: '원문 기사', url: 'https://news.example.com/1' })]
  await context.route('https://news.example.com/**', (route) =>
    route.fulfill({ contentType: 'text/html', body: '<h1>원문</h1>' }),
  )
  await page.goto('/')

  const [popup] = await Promise.all([
    page.waitForEvent('popup'),
    page.getByRole('link', { name: '원문 기사' }).click(),
  ])

  await expect(popup).toHaveURL('https://news.example.com/1')
  expect(await popup.evaluate(() => window.opener)).toBeNull()
  expect(await popup.evaluate(() => document.referrer)).toBe('')
})
