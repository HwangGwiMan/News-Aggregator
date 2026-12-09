import { expect, test } from './support/fixtures'
import { item, items } from './support/data'

// 새 기사 알림(#32) 중 jsdom으로 확인할 수 없는 것: 스크롤해도 버튼이 보이는지(sticky), 실제 스크롤과 포커스.
// 주기·탭 가림·판단 규칙은 단위 테스트(usePolling, useNewItemsCheck)가 본다

test('아래로 읽는 중에도 새 기사 버튼이 보이고, 누르면 맨 위에서 새 목록을 읽는다', async ({
  page,
  api,
}) => {
  // 낮은 화면: 기본 크기에서는 목록이 다시 그려지며 스크롤이 저절로 맨 위 근처로 가서, scrollTo를 빼도 통과해 버린다
  await page.setViewportSize({ width: 390, height: 300 })
  await page.clock.install()
  api.items = items(25)
  await page.goto('/')
  const articles = page.getByRole('article')
  await expect(articles).toHaveCount(20)
  await page.getByRole('button', { name: '더 보기' }).click()
  await expect(articles).toHaveCount(25)
  await articles.last().scrollIntoViewIfNeeded()

  api.items.unshift(item(26, { title: '방금 들어온 기사' }))
  await page.clock.runFor(60_000)

  const notice = page.getByRole('button', { name: '새 기사가 있습니다 · 보기' })
  await expect(notice).toBeInViewport()
  // 목록은 저절로 바뀌지 않는다
  await expect(articles).toHaveCount(25)
  expect(api.requestsTo('GET', '/api/items').at(-1)?.query.get('size')).toBe('1')

  await notice.click()

  await expect(articles.first().getByRole('heading')).toHaveText('방금 들어온 기사')
  await expect(articles).toHaveCount(20)
  await expect.poll(() => page.evaluate(() => window.scrollY)).toBe(0)
  await expect(page.getByRole('heading', { name: '기사 목록', level: 2 })).toBeFocused()
  await expect(notice).toHaveCount(0)
})
