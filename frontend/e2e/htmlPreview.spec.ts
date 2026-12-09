import type { Page } from '@playwright/test'
import type { HtmlPreviewResponse } from '../src/api/types'
import { expect, test } from './support/fixtures'

// 선택자 미리보기 중 jsdom으로 확인할 수 없는 것: 미리보기 버튼의 브라우저 검증(reportValidity),
// 결과가 와도 고치던 칸에 머무는 포커스, "이 주소로 바꾸기" 뒤 주소 칸으로 옮기는 포커스

const url = (page: Page) => page.getByRole('textbox', { name: '주소 (기사 목록 페이지 URL)' })
const itemSelector = (page: Page) => page.getByRole('textbox', { name: '기사 요소 (필수)' })

async function openHtmlForm(page: Page): Promise<void> {
  await page.goto('/sources/new')
  await page.getByRole('combobox', { name: '유형' }).selectOption('HTML')
}

function previewResult(overrides: Partial<HtmlPreviewResponse> = {}): HtmlPreviewResponse {
  return {
    finalUrl: null,
    matchedCount: 2,
    maxItems: 200,
    articleCount: 1,
    articles: [
      {
        position: 1,
        title: '첫 기사',
        url: 'https://blog.example.com/1',
        summary: null,
        publishedAt: null,
      },
    ],
    skippedCount: 1,
    skipped: [{ position: 2, url: null, reason: '제목 없음' }],
    ...overrides,
  }
}

test('미리보는 동안 버튼을 막고, 결과가 와도 고치던 칸에 포커스가 머문다', async ({
  page,
  api,
}) => {
  const response = Promise.withResolvers<void>()
  api.on('POST', '/api/sources/html-preview', async () => {
    await response.promise
    return { status: 200, body: previewResult() }
  })
  await openHtmlForm(page)
  await url(page).fill('https://blog.example.com/news')
  await itemSelector(page).fill('li')

  await page.getByRole('button', { name: '미리보기' }).click()

  await expect(page.getByRole('button', { name: '미리보는 중…' })).toBeDisabled()
  // 기다리는 동안 사용자가 선택자를 고치기 시작한다
  await itemSelector(page).pressSequentially('.item')
  response.resolve()

  await expect(
    page.getByText('미리보기 결과: 맞은 요소 2개, 저장될 기사 1개, 건너뛸 기사 1개'),
  ).toBeVisible()
  await expect(page.getByRole('link', { name: '첫 기사' })).toBeVisible()
  // 결과로 포커스를 옮기지 않는다
  await expect(itemSelector(page)).toBeFocused()
  await expect(
    page.getByText('미리본 뒤 주소나 선택자가 바뀌었습니다.', { exact: false }),
  ).toBeVisible()
  await expect(page.getByRole('button', { name: '미리보기' })).toBeEnabled()
  expect(api.requestsTo('POST', '/api/sources/html-preview').map((r) => r.body)).toEqual([
    {
      url: 'https://blog.example.com/news',
      html: {
        itemSelector: 'li',
        linkSelector: null,
        titleSelector: null,
        summarySelector: null,
        publishedAtSelector: null,
        timeZone: null,
      },
    },
  ])
})

test('주소가 비었으면 미리보지 않고, 리다이렉트된 주소로 바꾸면 주소 칸으로 포커스가 간다', async ({
  page,
  api,
}) => {
  api.on('POST', '/api/sources/html-preview', () => ({
    status: 200,
    body: previewResult({ finalUrl: 'https://blog.example.com/news/' }),
  }))
  await openHtmlForm(page)
  await itemSelector(page).fill('li')

  // 이름·주기는 비어도 되지만 미리보기에 쓰는 주소는 브라우저가 알려 준다
  await page.getByRole('button', { name: '미리보기' }).click()
  await expect(url(page)).toBeFocused()
  await expect(url(page)).toHaveJSProperty('validity.valueMissing', true)

  await url(page).fill('http://blog.example.com/news')
  await page.getByRole('button', { name: '미리보기' }).click()
  const adopt = page.getByRole('button', { name: '이 주소로 바꾸기' })
  await adopt.click()

  await expect(url(page)).toHaveValue('https://blog.example.com/news/')
  // 누른 버튼이 사라지므로 바뀐 칸으로 (문서 맨 앞으로 돌아가지 않게)
  await expect(adopt).toBeHidden()
  await expect(url(page)).toBeFocused()
  // 같은 페이지의 결과라 다시 미리보라고 하지 않는다
  await expect(
    page.getByText('미리본 뒤 주소나 선택자가 바뀌었습니다.', { exact: false }),
  ).toBeHidden()
  // 막힌 첫 번째는 보내지 않았다
  expect(
    api.requestsTo('POST', '/api/sources/html-preview').map((r) => (r.body as { url: string }).url),
  ).toEqual(['http://blog.example.com/news'])
})
