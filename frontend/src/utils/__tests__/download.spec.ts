import { afterEach, describe, expect, it, vi } from 'vitest'
import { filenameFromContentDisposition, saveBlob } from '../download'

afterEach(() => {
  vi.restoreAllMocks()
  vi.useRealTimers()
})

describe('filenameFromContentDisposition', () => {
  it.each([
    [
      '서버(Spring)가 보내는 모양',
      'attachment; filename="news-aggregator-20261210.opml"',
      'news-aggregator-20261210.opml',
    ],
    ['따옴표 없음', 'attachment; filename=subs.opml', 'subs.opml'],
    ['따옴표 안의 이스케이프', 'attachment; filename="a\\"b.opml"', 'a"b.opml'],
    [
      'filename*가 있으면 그것 (퍼센트 인코딩)',
      `attachment; filename="x.opml"; filename*=UTF-8''%EA%B5%AC%EB%8F%85.opml`,
      '구독.opml',
    ],
  ])('%s', (_name, header, expected) => {
    expect(filenameFromContentDisposition(header)).toBe(expected)
  })

  it('잘못된 filename*은 일반 filename으로', () => {
    expect(
      filenameFromContentDisposition(`attachment; filename="x.opml"; filename*=UTF-8''%E0%A4%A`),
    ).toBe('x.opml')
  })

  it('없거나 비었거나 경로가 든 이름은 쓰지 않는다', () => {
    expect(filenameFromContentDisposition(null)).toBeNull()
    expect(filenameFromContentDisposition('attachment')).toBeNull()
    expect(filenameFromContentDisposition('attachment; filename=""')).toBeNull()
    expect(filenameFromContentDisposition('attachment; filename="../etc/passwd"')).toBeNull()
    expect(filenameFromContentDisposition('attachment; filename="a\\\\b.opml"')).toBeNull()
  })
})

describe('saveBlob', () => {
  it('임시 주소의 <a download>를 눌러 내려받고, 링크는 지우며 주소는 다음 작업에서 해제한다', () => {
    vi.useFakeTimers({ toFake: ['setTimeout'] })
    // jsdom은 object URL을 구현하지 않는다
    const create = vi.fn<(obj: Blob) => string>(() => 'blob:fake-1')
    const revoke = vi.fn<(url: string) => void>()
    Object.assign(URL, { createObjectURL: create, revokeObjectURL: revoke })
    const clicked: { href: string; download: string; inDocument: boolean }[] = []
    vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(function (
      this: HTMLAnchorElement,
    ) {
      clicked.push({ href: this.href, download: this.download, inDocument: this.isConnected })
    })
    const blob = new Blob(['<opml/>'])

    saveBlob(blob, 'subs.opml')

    expect(create).toHaveBeenCalledWith(blob)
    expect(clicked).toEqual([{ href: 'blob:fake-1', download: 'subs.opml', inDocument: true }])
    expect(document.querySelector('a[download]')).toBeNull()
    expect(revoke).not.toHaveBeenCalled()
    vi.runAllTimers()
    expect(revoke).toHaveBeenCalledWith('blob:fake-1')
  })
})
