import type { Page } from '@playwright/test'
import { expect, test } from './support/fixtures'
import { problem } from './support/fakeApi'
import { source } from './support/data'

// 소스 등록/수정 폼 중 jsdom으로 확인할 수 없는 것: 브라우저가 보내기를 막는 것(required, type=url, min, setCustomValidity),
// 막힌 칸·서버 오류 칸·저장 안내로 옮겨 가는 실제 포커스

const field = (page: Page, name: string) => page.getByRole('textbox', { name, exact: true })
const interval = (page: Page) => page.getByRole('spinbutton', { name: '수집 주기 (분)' })
const submit = (page: Page, name: '등록' | '저장') =>
  page.getByRole('button', { name, exact: true })

test('브라우저 검증에 막힌 칸으로 포커스가 가고, 모두 고치면 등록하고 목록에서 안내를 읽는다', async ({
  page,
  api,
}) => {
  await page.goto('/sources/new')
  const name = field(page, '이름')
  const url = field(page, '주소 (피드 URL)')

  await submit(page, '등록').click()
  await expect(name).toBeFocused()
  await expect(name).toHaveJSProperty('validity.valueMissing', true)

  // required는 공백도 값으로 보므로 화면이 setCustomValidity로 더 막는다
  await name.fill('   ')
  await submit(page, '등록').click()
  await expect(name).toBeFocused()
  await expect(name).toHaveJSProperty('validationMessage', '공백만으로 된 이름은 쓸 수 없습니다')

  // type=url은 ftp://도 통과시킨다
  await name.fill('경향')
  await url.fill('ftp://khan.example.com/rss')
  await submit(page, '등록').click()
  await expect(url).toBeFocused()
  await expect(url).toHaveJSProperty('validity.customError', true)

  await url.fill('https://khan.example.com/rss')
  await interval(page).fill('3')
  await submit(page, '등록').click()
  await expect(interval(page)).toBeFocused()
  await expect(interval(page)).toHaveJSProperty('validity.rangeUnderflow', true)

  await interval(page).fill('60')
  await submit(page, '등록').click()

  await expect(page).toHaveURL('/sources')
  // 화면이 바뀌어도 포커스는 그대로라, 안내로 옮겨 화면 낭독기가 결과를 읽게 한다
  await expect(page.getByRole('status')).toBeFocused()
  await expect(page.getByRole('status')).toHaveText(
    "'경향' 소스를 등록했습니다. 1분 안에 첫 수집을 합니다.",
  )
  await expect(page.getByRole('heading', { name: '경향' })).toBeVisible()
  // 막힌 네 번은 보내지 않았다
  expect(api.requestsTo('POST', '/api/sources').map((r) => r.body)).toEqual([
    {
      name: '경향',
      type: 'RSS',
      url: 'https://khan.example.com/rss',
      fetchIntervalMinutes: 60,
    },
  ])
})

test('서버가 거절하면 틀린 칸으로 포커스를 옮기고, 고친 칸의 오류만 지운다', async ({
  page,
  api,
}) => {
  api.sources = [source(1, '경향', { url: 'https://khan.example.com/rss' })]
  await page.goto('/sources/new')
  const name = field(page, '이름')
  const url = field(page, '주소 (피드 URL)')
  await name.fill('경향 2')
  await url.fill('https://khan.example.com/rss')

  // 409(같은 URL)는 errors 없이 detail만 온다 → 주소 칸
  await submit(page, '등록').click()
  await expect(url).toBeFocused()
  await expect(url).toHaveAttribute('aria-invalid', 'true')
  // 등록(RSS)에서는 피드 찾기 안내가 먼저 연결돼 있어 오류는 설명의 끝에 붙는다
  await expect(url).toHaveAccessibleDescription(
    /^피드 주소를 모르면 .* 이미 등록된 URL: https:\/\/khan\.example\.com\/rss$/,
  )
  await expect(page.getByRole('alert')).toHaveText('입력값을 확인해 주세요.')

  // 400은 폼의 칸 순서로 첫 번째 틀린 칸(이름)으로
  api.on('POST', '/api/sources', () =>
    problem(400, '입력값이 올바르지 않습니다', {
      errors: [
        { field: 'labels', message: '라벨은 10개까지 붙일 수 있습니다' },
        { field: 'name', message: '이름에 제어 문자(보이지 않는 글자)를 쓸 수 없습니다' },
      ],
    }),
  )
  await url.fill('https://khan2.example.com/rss')
  await submit(page, '등록').click()
  await expect(name).toBeFocused()
  await expect(name).toHaveAccessibleDescription(
    '이름에 제어 문자(보이지 않는 글자)를 쓸 수 없습니다',
  )
  await expect(url).not.toHaveAttribute('aria-invalid')

  await name.pressSequentially('!')
  await expect(name).not.toHaveAttribute('aria-invalid')
  await expect(page.getByText('라벨은 10개까지 붙일 수 있습니다')).toBeVisible()
})

test('HTML 유형을 고르면 선택자 칸이 생기고, 기사 요소를 비우면 브라우저가 막는다', async ({
  page,
  api,
}) => {
  await page.goto('/sources/new')
  await page.getByRole('combobox', { name: '유형' }).selectOption('HTML')
  await expect(page.getByRole('group', { name: 'HTML 선택자' })).toBeVisible()
  await field(page, '이름').fill('블로그')
  await field(page, '주소 (기사 목록 페이지 URL)').fill('https://blog.example.com/news')
  const itemSelector = field(page, '기사 요소 (필수)')

  await submit(page, '등록').click()
  await expect(itemSelector).toBeFocused()
  await expect(itemSelector).toHaveJSProperty('validity.valueMissing', true)

  await itemSelector.fill('   ')
  await submit(page, '등록').click()
  await expect(itemSelector).toBeFocused()
  await expect(itemSelector).toHaveJSProperty(
    'validationMessage',
    '공백만으로 된 선택자는 쓸 수 없습니다',
  )

  await itemSelector.fill('ul.news > li')
  await field(page, '제목').fill('h3')
  await submit(page, '등록').click()

  await expect(page).toHaveURL('/sources')
  expect(api.requestsTo('POST', '/api/sources').map((r) => r.body)).toEqual([
    expect.objectContaining({
      type: 'HTML',
      html: {
        itemSelector: 'ul.news > li',
        linkSelector: null,
        titleSelector: 'h3',
        summarySelector: null,
        publishedAtSelector: null,
        timeZone: null,
      },
    }),
  ])
})

test('수정: 주소·선택자를 바꾸면 수집 기록 초기화를 알리고, 바뀐 것만 보낸 뒤 목록에서 안내를 읽는다', async ({
  page,
  api,
}) => {
  api.sources = [
    source(1, '블로그', {
      type: 'HTML',
      url: 'https://blog.example.com/news',
      html: {
        itemSelector: 'li',
        linkSelector: null,
        titleSelector: null,
        summarySelector: null,
        publishedAtSelector: null,
        timeZone: null,
      },
    }),
  ]
  await page.goto('/sources/1/edit')
  const url = field(page, '주소 (기사 목록 페이지 URL)')
  await expect(url).toHaveValue('https://blog.example.com/news')
  await expect(submit(page, '저장')).toBeDisabled()

  await url.fill('https://blog.example.com/articles')
  await expect(url).toHaveAccessibleDescription(/주소를 바꾸면 수집 기록/)
  await field(page, '기사 요소 (필수)').fill('article')
  await expect(page.getByText('선택자를 바꾸면 수집 기록')).toBeVisible()

  await submit(page, '저장').click()

  await expect(page).toHaveURL('/sources')
  await expect(page.getByRole('status')).toBeFocused()
  await expect(page.getByRole('status')).toHaveText("'블로그' 소스를 저장했습니다.")
  expect(api.requestsTo('PATCH', '/api/sources/1').map((r) => r.body)).toEqual([
    {
      url: 'https://blog.example.com/articles',
      html: {
        itemSelector: 'article',
        linkSelector: null,
        titleSelector: null,
        summarySelector: null,
        publishedAtSelector: null,
        timeZone: null,
      },
    },
  ])
})
