import { expect, test } from './support/fixtures'
import { items, source } from './support/data'

// 로그인 흐름 중 jsdom으로 확인할 수 없는 것: 실제 주소창·뒤로 가기 기록, 브라우저의 입력 검증, 실제 쿠키

test('로그인하지 않고 들어오면 로그인 화면으로 갔다가, 로그인하면 가려던 주소로 돌아온다', async ({
  page,
  api,
}) => {
  api.user = null
  api.sources = [source(1, '뉴스')]
  await page.goto('/sources')

  await expect(page).toHaveURL(
    (url) => url.pathname === '/login' && url.searchParams.get('redirect') === '/sources',
  )
  await expect(page.getByLabel('아이디')).toBeFocused()

  await page.getByLabel('아이디').fill('tester')
  await page.getByLabel('비밀번호').fill('test-password')
  await page.getByRole('button', { name: '로그인' }).click()

  await expect(page).toHaveURL('/sources')
  await expect(page.getByRole('heading', { name: '뉴스' })).toBeVisible()
  await expect(page.getByText('tester')).toBeVisible()
})

test('빈 칸이 있으면 브라우저가 보내기를 막는다', async ({ page, api }) => {
  api.user = null
  await page.goto('/login')

  await page.getByLabel('비밀번호').fill('test-password')
  await page.getByRole('button', { name: '로그인' }).click()
  // required인 아이디 칸이 비어 브라우저가 submit 이벤트를 보내지 않는다
  await expect(page.getByLabel('아이디')).toHaveJSProperty('validity.valueMissing', true)

  await page.getByLabel('아이디').fill('tester')
  await page.getByRole('button', { name: '로그인' }).click()
  await expect(page).toHaveURL('/')
  // 처음 누른 것은 보내지지 않았다
  expect(api.requestsTo('POST', '/api/auth/login')).toHaveLength(1)
})

test('쓰는 중에 세션이 끝나면 로그인 화면으로 갔다가 돌아오고, 뒤로 가기 기록에 로그인 화면이 남지 않는다', async ({
  page,
  api,
}) => {
  api.sources = [source(1, '뉴스')]
  api.items = items(1)
  await page.goto('/')
  await page.getByRole('link', { name: '소스 관리' }).click()
  await expect(page).toHaveURL('/sources')

  api.user = null // 서버를 다시 시작하는 등으로 세션이 끝났다
  await page.getByRole('link', { name: '기사', exact: true }).click()
  await expect(page).toHaveURL('/login') // 첫 화면(/)으로 돌아갈 때는 redirect를 붙이지 않는다

  await page.getByLabel('아이디').fill('tester')
  await page.getByLabel('비밀번호').fill('test-password')
  await page.getByRole('button', { name: '로그인' }).click()
  await expect(page).toHaveURL('/')
  await expect(page.getByRole('article')).toHaveCount(1)

  await page.goBack()
  await expect(page).toHaveURL('/sources')
})

test('CSRF 쿠키가 없어 거절되면 새로 받은 토큰으로 한 번 다시 보낸다', async ({
  page,
  api,
  context,
}) => {
  await page.goto('/')
  await expect(page.getByRole('button', { name: '로그아웃' })).toBeVisible()

  await context.clearCookies() // 토큰 쿠키가 없는 상태 (앱을 열 때 서버가 꺼져 있었던 경우 등)
  await page.getByRole('button', { name: '로그아웃' }).click()

  await expect(page).toHaveURL('/login')
  const logouts = api.requestsTo('POST', '/api/auth/logout')
  expect(logouts.map((r) => r.csrfHeader)).toEqual([null, expect.stringMatching(/^token-/)])
})
