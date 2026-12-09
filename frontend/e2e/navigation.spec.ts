import { expect, test } from './support/fixtures'
import { items, source } from './support/data'

// 화면 이동 중 jsdom으로 확인할 수 없는 것: Tab 키로 옮겨 가는 실제 포커스 순서, 실제 탭 제목,
// 뒤로 가기·새로 고침 뒤의 제목과 포커스, 건너뛰기 링크가 주소를 바꾸지 않는지

test('첫 Tab은 "본문으로 건너뛰기"이고, 누르면 상단 메뉴를 건너뛰어 본문의 첫 컨트롤로 간다', async ({
  page,
  api,
}) => {
  api.sources = [source(1, '뉴스')]
  await page.goto('/sources')
  await expect(page.getByRole('heading', { name: '뉴스' })).toBeVisible()

  await page.keyboard.press('Tab')
  const skip = page.getByRole('link', { name: '본문으로 건너뛰기' })
  await expect(skip).toBeFocused()
  // 평소에는 화면 밖에 숨어 있다가 포커스를 받으면 보인다
  await expect(skip).toBeInViewport()

  await page.keyboard.press('Enter')
  await expect(page.getByRole('main')).toBeFocused()
  await expect(skip).not.toBeInViewport()
  // 주소에 #main이 붙지 않는다 (공유하는 주소에 남고 라우터가 이동으로 볼 수 있다)
  await expect(page).toHaveURL('/sources')

  await page.keyboard.press('Tab')
  await expect(page.getByRole('link', { name: '소스 추가' })).toBeFocused()
})

test('화면을 옮기면 탭 제목이 바뀌고 새 화면 제목으로 포커스가 가며, 뒤로 가기·새로 고침에도 제목이 맞다', async ({
  page,
  api,
}) => {
  api.sources = [source(1, '뉴스')]
  api.items = items(3)
  await page.goto('/')
  await expect(page).toHaveTitle('기사 · News Aggregator')

  await page
    .getByRole('navigation', { name: '주 메뉴' })
    .getByRole('link', { name: '소스 관리' })
    .click()
  await expect(page).toHaveTitle('소스 관리 · News Aggregator')
  await expect(page.getByRole('heading', { name: '소스 관리', level: 2 })).toBeFocused()

  // 본문 안의 링크: 누른 링크가 사라져도 포커스가 문서 맨 앞으로 돌아가지 않는다
  await page.getByRole('link', { name: '소스 추가' }).click()
  await expect(page).toHaveTitle('소스 추가 · News Aggregator')
  await expect(page.getByRole('heading', { name: '소스 추가' })).toBeFocused()
  // 키보드는 새 화면의 제목 다음부터 이어진다
  await page.keyboard.press('Tab')
  await expect(page.getByRole('link', { name: '소스 목록으로' })).toBeFocused()

  await page.goBack()
  await expect(page).toHaveTitle('소스 관리 · News Aggregator')
  await expect(page.getByRole('heading', { name: '소스 관리', level: 2 })).toBeFocused()

  await page.reload()
  await expect(page).toHaveTitle('소스 관리 · News Aggregator')
  // 페이지를 새로 읽으면 브라우저 기본 동작대로 (포커스를 옮기지 않는다)
  await expect(page.getByRole('heading', { name: '뉴스' })).toBeVisible()
  await expect.poll(() => page.evaluate(() => document.activeElement === document.body)).toBe(true)
})

test('검색하면 탭 제목에 검색어가 들어가고, 포커스는 검색 칸에 남는다', async ({ page, api }) => {
  api.items = items(3, { title: '경제 기사' })
  await page.goto('/?label=AI')
  await expect(page).toHaveTitle("'AI' 라벨 · 기사 · News Aggregator")

  const search = page.getByRole('searchbox', { name: '검색' })
  await search.fill('경제')
  await search.press('Enter')

  await expect(page).toHaveURL('/?label=AI&q=경제')
  await expect(page).toHaveTitle("'경제' 검색 · 'AI' 라벨 · 기사 · News Aggregator")
  // 같은 화면에서 쿼리만 바뀌었으므로 입력하던 곳을 빼앗지 않는다
  await expect(search).toBeFocused()
})
