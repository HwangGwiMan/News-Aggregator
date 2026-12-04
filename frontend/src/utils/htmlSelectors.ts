import type { HtmlSelectors } from '@/api/types'

/** 선택자 하나의 최대 길이 (백엔드 HtmlSelectors.MAX_SELECTOR_LENGTH) */
export const MAX_SELECTOR_LENGTH = 500

export type HtmlSelectorKey = keyof HtmlSelectors

/** 폼에서 고치는 선택자 값. 입력 칸은 늘 문자열이라 null 대신 ''로 둔다 */
export type HtmlFormValues = Record<HtmlSelectorKey, string>

/**
 * 선택자 칸의 이름과 설명. 폼과 소스 카드가 같은 이름을 쓴다.
 * 설명은 백엔드 HtmlAdapter의 동작(비웠을 때 무엇을 쓰는지)을 그대로 옮긴 것이다.
 */
export const HTML_SELECTOR_FIELDS: readonly {
  key: HtmlSelectorKey
  label: string
  hint: string
  placeholder?: string
  required?: boolean
}[] = [
  {
    key: 'itemSelector',
    label: '기사 요소',
    hint: '기사 하나를 감싸는 요소. 나머지 선택자는 이 요소 안에서 찾습니다.',
    placeholder: 'ul.news > li',
    required: true,
  },
  {
    key: 'linkSelector',
    label: '링크',
    hint: '비우면 기사 요소 안의 첫 링크(a[href])를 씁니다.',
    placeholder: 'a.headline',
  },
  { key: 'titleSelector', label: '제목', hint: '비우면 링크의 글자를 씁니다.', placeholder: 'h3' },
  {
    key: 'summarySelector',
    label: '요약',
    hint: '비우면 요약 없이 저장합니다.',
    placeholder: 'p.lead',
  },
  {
    key: 'publishedAtSelector',
    label: '발행 시각',
    hint: 'datetime·content 속성이나 글자의 ISO-8601 값만 읽습니다("3시간 전" 등은 무시). 비우면 수집 시각으로 표시합니다.',
    placeholder: 'time',
  },
  {
    key: 'timeZone',
    label: '시간대',
    hint: '발행 시각에 시간대가 없을 때(2026-12-04 10:00) 쓸 시간대. 비우면 그런 시각은 버립니다.',
    placeholder: 'Asia/Seoul',
  },
]

export function emptyHtmlFormValues(): HtmlFormValues {
  return {
    itemSelector: '',
    linkSelector: '',
    titleSelector: '',
    summarySelector: '',
    publishedAtSelector: '',
    timeZone: '',
  }
}

/** 서버 값(null = 기본값)을 입력 칸 값('')으로 */
export function toHtmlFormValues(selectors: HtmlSelectors | null): HtmlFormValues {
  const values = emptyHtmlFormValues()
  if (selectors) {
    for (const { key } of HTML_SELECTOR_FIELDS) values[key] = selectors[key] ?? ''
  }
  return values
}

/**
 * 입력 칸 값을 보낼 모양으로: 앞뒤 공백을 지우고 빈 칸은 null("기본값 사용").
 * 서버(HtmlSelectors 생성자)와 같은 정리라서, 정리한 값끼리 비교하면 "실제로 바뀌었는지" 알 수 있다.
 */
export function toHtmlSelectors(values: HtmlFormValues): HtmlSelectors {
  const clean = (value: string) => {
    const trimmed = value.trim()
    return trimmed === '' ? null : trimmed
  }
  return {
    itemSelector: values.itemSelector.trim(),
    linkSelector: clean(values.linkSelector),
    titleSelector: clean(values.titleSelector),
    summarySelector: clean(values.summarySelector),
    publishedAtSelector: clean(values.publishedAtSelector),
    timeZone: clean(values.timeZone),
  }
}

export function sameHtmlSelectors(a: HtmlSelectors | null, b: HtmlSelectors | null): boolean {
  if (a === null || b === null) return a === b
  return HTML_SELECTOR_FIELDS.every(({ key }) => (a[key] ?? null) === (b[key] ?? null))
}

/**
 * 시간대 입력 칸의 추천 목록. 브라우저가 아는 IANA 이름(Intl)에 자주 쓰는 것을 앞에 둔다.
 * 추천일 뿐이라 목록에 없는 값(+09:00 등)도 넣을 수 있고, 판단은 서버(Java ZoneId)가 한다.
 */
export function timeZoneSuggestions(): string[] {
  const common = ['Asia/Seoul', 'UTC']
  // Intl.supportedValuesOf는 ES2022 기능이라 이 프로젝트의 TypeScript lib 설정에는 타입이 없다.
  // 없는 브라우저도 있으므로 있는지 확인하고 부른다 (없으면 자주 쓰는 것만).
  const intl = Intl as unknown as { supportedValuesOf?: (key: 'timeZone') => string[] }
  let all: string[] = []
  try {
    all = intl.supportedValuesOf?.('timeZone') ?? []
  } catch {
    all = []
  }
  return [...common, ...all.filter((zone) => !common.includes(zone))]
}
