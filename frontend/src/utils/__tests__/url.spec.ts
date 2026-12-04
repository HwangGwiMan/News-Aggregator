import { describe, expect, it } from 'vitest'
import { safeHttpUrl } from '../url'

describe('safeHttpUrl', () => {
  it('http/https 주소는 그대로 둔다', () => {
    expect(safeHttpUrl('https://news.example.com/a?utm_source=rss')).toBe(
      'https://news.example.com/a?utm_source=rss',
    )
    expect(safeHttpUrl('http://news.example.com/a')).toBe('http://news.example.com/a')
  })

  it.each([
    'javascript:alert(1)',
    'JavaScript:alert(1)',
    'data:text/html,<script>alert(1)</script>',
    'vbscript:msgbox',
    '/relative/path',
    'not a url',
    '',
  ])('링크로 쓰면 안 되는 주소는 null: %s', (url) => {
    expect(safeHttpUrl(url)).toBeNull()
  })
})
