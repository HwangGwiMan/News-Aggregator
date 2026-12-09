import { ApiError, describeError } from '@/api/client'
import type {
  SourceCreateRequest,
  SourceResponse,
  SourceType,
  SourceUpdateRequest,
} from '@/api/types'
import { toDisplayUrl } from './displayUrl'
import {
  HTML_SELECTOR_FIELDS,
  emptyHtmlFormValues,
  sameHtmlSelectors,
  toHtmlFormValues,
  toHtmlSelectors,
  type HtmlFormValues,
  type HtmlSelectorKey,
} from './htmlSelectors'
import { normalizeLabels, sameLabels } from './labels'

/** 백엔드 Source의 제한과 같은 값 (Source.MAX_NAME_LENGTH, MIN/MAX/DEFAULT_FETCH_INTERVAL_MINUTES) */
export const MAX_NAME_LENGTH = 100
export const MIN_FETCH_INTERVAL = 5
export const MAX_FETCH_INTERVAL = 1440
export const DEFAULT_FETCH_INTERVAL = 30

/**
 * 폼에서 고치는 값. 유형은 등록할 때만 고를 수 있다 (수정 API에 유형이 없음).
 * html은 유형이 HTML일 때만 쓴다. 다른 유형을 골라도 입력해 둔 값은 지우지 않고, 보내지만 않는다.
 */
export interface SourceFormValues {
  name: string
  type: SourceType
  url: string
  fetchIntervalMinutes: number
  /** 붙인 라벨 (붙인 순서). 유형과 상관없이 쓴다 */
  labels: string[]
  html: HtmlFormValues
}

/** 오류를 붙일 수 있는 칸. 선택자 칸은 서버 errors의 필드 이름과 같은 `html.itemSelector` 모양 */
export type SourceFormField =
  'name' | 'type' | 'url' | 'fetchIntervalMinutes' | 'labels' | `html.${HtmlSelectorKey}`

/** 폼 칸 순서. 서버 오류가 나면 이 순서로 첫 번째 틀린 칸에 포커스를 옮긴다 */
export const SOURCE_FORM_FIELDS: readonly SourceFormField[] = [
  'name',
  'type',
  'url',
  'fetchIntervalMinutes',
  'labels',
  ...HTML_SELECTOR_FIELDS.map(({ key }) => `html.${key}` as const),
]

/** 칸의 HTML id (`html.itemSelector` → `source-html-itemSelector`). 오류·안내 문구 id도 여기서 만든다 */
export function fieldId(field: SourceFormField): string {
  return `source-${field.replace('.', '-')}`
}

/**
 * 폼의 처음 값: 등록이면 기본값, 수정이면 그 소스의 값.
 * 주소는 한글 도메인을 한글로 보여 준다(`toDisplayUrl`). 그대로 보내도 서버가 같은 punycode로 바꾼다.
 */
export function initialFormValues(source?: SourceResponse): SourceFormValues {
  if (!source) {
    return {
      name: '',
      type: 'RSS',
      url: '',
      fetchIntervalMinutes: DEFAULT_FETCH_INTERVAL,
      labels: [],
      html: emptyHtmlFormValues(),
    }
  }
  return {
    name: source.name,
    type: source.type,
    url: toDisplayUrl(source.url),
    fetchIntervalMinutes: source.fetchIntervalMinutes,
    labels: [...source.labels],
    html: toHtmlFormValues(source.html),
  }
}

/**
 * 보내기 전 정리: 이름과 URL의 앞뒤 공백을 지운다. 라벨은 서버와 같이 정리하고 같은 이름을 하나로.
 * 서버도 지우지만, URL 검증(@HttpUrl)은 공백을 지우기 전에 돌아서 " https://..."를 400으로 거절한다.
 */
export function normalizeFormValues(values: SourceFormValues): SourceFormValues {
  return {
    ...values,
    name: values.name.trim(),
    url: values.url.trim(),
    labels: normalizeLabels(values.labels),
    html: { ...values.html },
  }
}

/** HTML 소스면 선택자 설정을 담고, 다른 유형이면 html을 보내지 않는다 (보내면 서버가 400) */
export function buildCreateRequest(values: SourceFormValues): SourceCreateRequest {
  const v = normalizeFormValues(values)
  const request: SourceCreateRequest = {
    name: v.name,
    type: v.type,
    url: v.url,
    fetchIntervalMinutes: v.fetchIntervalMinutes,
  }
  if (v.type === 'HTML') request.html = toHtmlSelectors(v.html)
  // 라벨은 선택이다. 없으면 보내지 않는다 (생략 = 없음)
  if (v.labels.length > 0) request.labels = v.labels
  return request
}

/**
 * HTML 소스의 선택자가 실제로 바뀌었는지. 서버와 같은 정리(공백 제거, 빈 칸 = null)를 한 뒤 비교한다.
 * 바뀌면 서버가 수집 기록을 초기화하므로, 공백만 다른 값을 "바뀜"으로 보면 안 된다.
 */
export function htmlChanged(original: SourceResponse, values: SourceFormValues): boolean {
  return original.type === 'HTML' && !sameHtmlSelectors(original.html, toHtmlSelectors(values.html))
}

/**
 * 수정 요청(PATCH)에는 **바뀐 필드만** 담는다. 서버는 빠진 필드를 그대로 두므로,
 * 안 바뀐 URL을 보내 불필요한 일이 생기거나 다른 사람이 바꾼 값을 옛 값으로 덮는 일이 줄어든다.
 * 바뀐 것이 없으면 빈 객체.
 */
export function buildSourcePatch(
  original: SourceResponse,
  values: SourceFormValues,
): SourceUpdateRequest {
  const v = normalizeFormValues(values)
  const patch: SourceUpdateRequest = {}
  if (v.name !== original.name) patch.name = v.name
  // 폼은 주소를 한글로 보여 주므로 원래 주소도 같은 모양으로 바꿔 비교한다. 아니면 손대지 않은 한글 도메인 주소가 바뀐 것으로 잡힌다
  if (v.url !== toDisplayUrl(original.url)) patch.url = v.url
  if (v.fetchIntervalMinutes !== original.fetchIntervalMinutes) {
    patch.fetchIntervalMinutes = v.fetchIntervalMinutes
  }
  // html은 일부만 보낼 수 없다(서버가 설정 전체를 바꿈). 바뀌었으면 칸 6개를 모두 보낸다.
  if (htmlChanged(original, v)) patch.html = toHtmlSelectors(v.html)
  // labels도 보내면 전체를 바꾼다. 순서는 보지 않고(서버는 이름순) 바뀌었을 때만 목록 전체를, 모두 뺐으면 []를 보낸다.
  if (!sameLabels(original.labels, v.labels)) patch.labels = v.labels
  return patch
}

export type SourceFieldErrors = Partial<Record<SourceFormField, string>>

/** 저장 실패를 폼에 보여 줄 모양으로: 칸별 오류 + 폼 위쪽에 보여 줄 문구 */
export interface SourceFormErrors {
  fields: SourceFieldErrors
  message: string | null
}

export const NO_FORM_ERRORS: SourceFormErrors = Object.freeze({
  fields: Object.freeze({}),
  message: null,
})

const CHECK_FIELDS = '입력값을 확인해 주세요.'

function isFormField(field: string): field is SourceFormField {
  return (SOURCE_FORM_FIELDS as readonly string[]).includes(field)
}

/**
 * 서버 오류를 폼 오류로 바꾼다.
 * - 검증 실패(errors): 폼에 있는 칸(html.itemSelector 등 포함)이면 그 칸 아래에.
 *   폼에 칸이 없는 필드(html = 유형과 설정의 짝 오류 등)는 위쪽 문구에 덧붙인다
 * - 409: URL 중복이라 URL 칸에 서버 문구("이미 등록된 URL: ...")를 보여 준다 (서버가 errors 없이 detail만 준다)
 * - 그 밖(네트워크, 404, 500 등): 위쪽 문구만
 */
export function toFormErrors(error: unknown): SourceFormErrors {
  if (error instanceof ApiError && error.status === 409) {
    return { fields: { url: error.message }, message: CHECK_FIELDS }
  }
  if (error instanceof ApiError && error.errors.length > 0) {
    const fields: SourceFieldErrors = {}
    const others: string[] = []
    for (const { field, message } of error.errors) {
      if (isFormField(field)) {
        // 한 칸에 오류가 여럿이면(예: 비었음 + 형식) 이어서 보여 준다.
        fields[field] = fields[field] ? `${fields[field]}, ${message}` : message
      } else {
        others.push(`${field}: ${message}`)
      }
    }
    const message = others.length > 0 ? `${error.message} (${others.join(', ')})` : CHECK_FIELDS
    return { fields, message }
  }
  return { fields: {}, message: describeError(error) }
}
