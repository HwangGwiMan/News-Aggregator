import { expect, test } from './support/fixtures'
import { item } from './support/data'

// 즐겨찾기 중 jsdom으로 확인할 수 없는 것: 실제 쿠키로 붙는 CSRF 헤더(PUT·DELETE), 주소창·뒤로 가기·새로 고침,
// 접근성 트리에서 보이는 토글 버튼의 이름과 눌린 상태. 낙관적 갱신·실패 되돌리기 같은 규칙은 Vitest 몫

test('별로 즐겨찾기하고 "즐겨찾기만"으로 모아 보며, 새로 고쳐도 남는다', async ({ page, api }) => {
  api.items = [item(2, { title: '경제 전망' }), item(1, { title: 'AI 소식' })]
  const star = (title: string) => page.getByRole('button', { name: `${title} 즐겨찾기` })
  const onlyBookmarks = page.getByRole('button', { name: '즐겨찾기만' })
  const titles = page.getByRole('article').getByRole('heading')

  await page.goto('/')
  await expect(star('AI 소식')).toHaveAttribute('aria-pressed', 'false')
  await star('AI 소식').click()
  await expect(star('AI 소식')).toHaveAttribute('aria-pressed', 'true')
  // 가짜 API는 쿠키와 X-XSRF-TOKEN 헤더가 같아야 받는다 (아니면 403이라 별이 되돌아감)
  await expect.poll(() => api.items.find((i) => i.id === 1)?.bookmarked).toBe(true)
  const [put] = api.requestsTo('PUT', '/api/items/1/bookmark')
  expect(put?.csrfHeader).toBeTruthy()

  await onlyBookmarks.click()
  await expect(page).toHaveURL('/?bookmarked=true')
  await expect(onlyBookmarks).toHaveAttribute('aria-pressed', 'true')
  await expect(titles).toHaveText(['AI 소식'])
  await expect(page).toHaveTitle('즐겨찾기 · 기사 · News Aggregator')

  await page.reload()
  await expect(titles).toHaveText(['AI 소식'])
  await expect(star('AI 소식')).toHaveAttribute('aria-pressed', 'true')

  // 빼도 다시 불러올 때까지 목록에 남는다 (잘못 눌렀으면 그 자리에서 되돌릴 수 있게)
  await star('AI 소식').click()
  await expect(star('AI 소식')).toHaveAttribute('aria-pressed', 'false')
  await expect.poll(() => api.requestsTo('DELETE', '/api/items/1/bookmark').length).toBe(1)
  await expect(titles).toHaveText(['AI 소식'])

  await page.goBack()
  await expect(page).toHaveURL('/')
  await expect(titles).toHaveText(['경제 전망', 'AI 소식'])
  await expect(onlyBookmarks).toHaveAttribute('aria-pressed', 'false')
})
