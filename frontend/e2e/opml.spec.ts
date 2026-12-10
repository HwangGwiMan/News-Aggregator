import { readFile } from 'node:fs/promises'
import type { OpmlImportResponse } from '../src/api/types'
import { expect, test } from './support/fixtures'
import { source } from './support/data'

// OPML 가져오기·내보내기 중 jsdom으로 확인할 수 없는 것: 실제 파일 칸으로 고른 파일의 바이트가 그대로 가는지,
// 등록 버튼 → 진행 표시 → 결과 요약으로 옮겨 가는 실제 포커스, 내보내기가 실제 다운로드를 일으키는지

/** "한글" 폴더가 든 EUC-KR OPML. 화면이 문자열로 읽어 보내면 바이트가 UTF-8로 바뀌어 서버가 읽지 못한다 */
const eucKrOpml = Buffer.concat([
  Buffer.from('<?xml version="1.0" encoding="EUC-KR"?><opml version="2.0"><body><outline text="'),
  Buffer.from([0xc7, 0xd1, 0xb1, 0xdb]), // "한글"
  Buffer.from('"><outline text="a" xmlUrl="https://a.example.com/rss"/></outline></body></opml>'),
])

const found: OpmlImportResponse = {
  feeds: [
    {
      url: 'https://a.example.com/rss',
      name: '에이 뉴스',
      labels: ['한글'],
      registeredSourceId: null,
    },
    { url: 'https://b.example.com/rss', name: null, labels: [], registeredSourceId: null },
  ],
  skipped: [],
}

test('고른 파일을 바이트 그대로 보내고, 등록하면 진행 표시를 거쳐 결과 요약으로 포커스가 간다', async ({
  page,
  api,
}) => {
  api.on('POST', '/api/sources/opml-import', () => ({ status: 200, body: found }))
  await page.goto('/sources')
  await page.getByRole('link', { name: 'OPML 가져오기' }).click()
  await expect(page.getByRole('heading', { name: 'OPML 가져오기' })).toBeFocused()

  await page.getByLabel('OPML 파일').setInputFiles({
    name: 'subscriptions.opml',
    mimeType: 'text/x-opml',
    buffer: eucKrOpml,
  })

  await expect(page.getByText('피드 2개를 찾았습니다.')).toBeVisible()
  const [upload] = api.requestsTo('POST', '/api/sources/opml-import')
  expect(upload!.rawBody?.equals(eucKrOpml)).toBe(true)
  // 바꾸는 요청이라 CSRF 헤더도 붙는다
  expect(upload!.csrfHeader).not.toBeNull()

  // 첫 등록을 잡아 두어 진행 중인 모습을 본다
  const firstPost = Promise.withResolvers<void>()
  api.on('POST', '/api/sources', async (request) => {
    if ((request.body as { url: string }).url === 'https://a.example.com/rss') {
      await firstPost.promise
    }
    return undefined
  })
  await page.getByRole('button', { name: '2개 등록' }).click()

  const progress = page.getByRole('group', { name: /등록 중/ })
  await expect(progress).toBeFocused()
  await expect(page.getByRole('progressbar')).toHaveAttribute('max', '2')
  firstPost.resolve()

  const summary = page.getByRole('status').filter({ hasText: '2개 등록했습니다.' })
  await expect(summary).toBeFocused()
  expect(api.requestsTo('POST', '/api/sources').map((r) => r.body)).toEqual([
    { name: '에이 뉴스', type: 'RSS', url: 'https://a.example.com/rss', labels: ['한글'] },
    { name: 'b.example.com', type: 'RSS', url: 'https://b.example.com/rss', labels: [] },
  ])

  await page.getByRole('link', { name: '소스 목록으로' }).click()
  await expect(page.getByRole('heading', { name: '에이 뉴스' })).toBeVisible()
  await expect(page.getByRole('heading', { name: 'b.example.com' })).toBeVisible()
})

test('내보내기는 서버가 알려 준 이름으로 실제 파일을 내려받는다', async ({ page, api }) => {
  api.sources.push(source(1, '경향'), source(2, '블로그', { type: 'HTML' }))
  const opml = '<?xml version="1.0" encoding="UTF-8"?><opml version="2.0"><body/></opml>'
  api.on('GET', '/api/sources/opml', () => ({
    status: 200,
    headers: { 'Content-Disposition': 'attachment; filename="news-aggregator-20261210.opml"' },
    file: { contentType: 'text/x-opml; charset=UTF-8', body: opml },
  }))
  await page.goto('/sources')

  const downloading = page.waitForEvent('download')
  await page.getByRole('button', { name: 'OPML 내보내기' }).click()
  const download = await downloading

  expect(download.suggestedFilename()).toBe('news-aggregator-20261210.opml')
  expect(await readFile(await download.path(), 'utf8')).toBe(opml)
  await expect(
    page.getByText('HTML 소스 1개는 OPML로 나타낼 수 없어 빠졌습니다.', { exact: false }),
  ).toBeVisible()
})
