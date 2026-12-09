import type { Page } from '@playwright/test'
import { expect, test } from './support/fixtures'
import { source } from './support/data'

// 소스 폼의 라벨 입력 중 jsdom으로 확인할 수 없는 것: 한글 조합(IME), 브라우저의 입력 제안(datalist), 실제 폼 검증

const labelInput = (page: Page) => page.getByRole('combobox', { name: '라벨' })
const chips = (page: Page) => page.getByRole('list', { name: '붙인 라벨' }).getByRole('listitem')

async function fillRequired(page: Page): Promise<void> {
  await page.getByLabel('이름').fill('새 소스')
  await page.getByLabel('주소 (피드 URL)').fill('https://new.example.com/rss')
}

test('한글 조합 중에 누른 Enter는 라벨을 붙이지 않고, 조합을 마친 뒤 Enter로 붙인다', async ({
  page,
}) => {
  await page.goto('/sources/new')
  await labelInput(page).focus()
  // 실제 IME처럼 "경"은 확정하고 "제"는 조합 중으로 만든다 (jsdom은 조합을 만들 수 없다).
  // 조합 중에는 v-model이 값을 옮기지 않아, 이때 Enter로 붙이면 마지막 글자가 빠진 "경"이 붙는다.
  const cdp = await page.context().newCDPSession(page)
  await cdp.send('Input.insertText', { text: '경' })
  await cdp.send('Input.imeSetComposition', { text: '제', selectionStart: 1, selectionEnd: 1 })
  // IME가 처리한 Enter: 키 코드 229, 글자 없음(keypress가 없어 폼을 보내지 않는다). keyboard.press는 글자를 보내 폼이 제출된다.
  for (const type of ['rawKeyDown', 'keyUp'] as const) {
    await cdp.send('Input.dispatchKeyEvent', {
      type,
      key: 'Enter',
      code: 'Enter',
      windowsVirtualKeyCode: 229,
    })
  }
  await cdp.send('Input.insertText', { text: '제' }) // 조합 확정

  await expect(labelInput(page)).toHaveValue('경제')
  await expect(chips(page)).toHaveCount(0)

  await page.keyboard.press('Enter')

  await expect(chips(page)).toHaveText(['경제×'])
  await expect(labelInput(page)).toHaveValue('')
  await expect(labelInput(page)).toBeFocused()
})

test('이미 있는 라벨을 입력 제안으로 보여 주고, 붙인 라벨은 제안에서 뺀다', async ({
  page,
  api,
}) => {
  api.sources = [
    source(1, '뉴스', { labels: ['AI', '경제'] }),
    source(2, '블로그', { labels: ['AI'] }),
  ]
  await page.goto('/sources/new')
  // 브라우저가 띄우는 제안 목록은 페이지 밖이라 볼 수 없다. 입력 칸에 연결된 목록(input.list)의 값을 본다.
  const suggestions = () =>
    labelInput(page).evaluate((input: HTMLInputElement) =>
      [...(input.list?.options ?? [])].map((option) => option.value),
    )
  await expect.poll(suggestions).toEqual(['AI', '경제'])

  await labelInput(page).fill('AI')
  await labelInput(page).press('Enter')

  await expect(chips(page)).toHaveText(['AI×'])
  await expect.poll(suggestions).toEqual(['경제'])
})

test('붙이지 않은 글자가 남아 있으면 브라우저가 저장을 막고, 붙이면 저장된다', async ({
  page,
  api,
}) => {
  await page.goto('/sources/new')
  await fillRequired(page)
  await labelInput(page).fill('AI')

  await page.getByRole('button', { name: '등록' }).click()

  // 저장할 때 몰래 붙이거나 버리지 않는다: 브라우저가 이 칸을 알려 주고 요청을 보내지 않는다
  await expect(labelInput(page)).toBeFocused()
  await expect(labelInput(page)).toHaveJSProperty('validity.customError', true)
  expect(api.requestsTo('POST', '/api/sources')).toHaveLength(0)

  await labelInput(page).press('Enter')
  await page.getByRole('button', { name: '등록' }).click()

  await expect(page).toHaveURL('/sources')
  expect(api.requestsTo('POST', '/api/sources').map((r) => r.body)).toEqual([
    expect.objectContaining({ labels: ['AI'] }),
  ])
})
