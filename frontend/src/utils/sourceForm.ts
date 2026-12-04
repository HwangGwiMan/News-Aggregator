import { ApiError, describeError } from '@/api/client'
import type {
  SourceCreateRequest,
  SourceResponse,
  SourceType,
  SourceUpdateRequest,
} from '@/api/types'

/** 백엔드 Source의 제한과 같은 값 (Source.MAX_NAME_LENGTH, MIN/MAX/DEFAULT_FETCH_INTERVAL_MINUTES) */
export const MAX_NAME_LENGTH = 100
export const MIN_FETCH_INTERVAL = 5
export const MAX_FETCH_INTERVAL = 1440
export const DEFAULT_FETCH_INTERVAL = 30

/** 폼에서 고치는 값. 유형은 등록할 때만 고를 수 있다 (수정 API에 유형이 없음) */
export interface SourceFormValues {
  name: string
  type: SourceType
  url: string
  fetchIntervalMinutes: number
}

export type SourceFormField = keyof SourceFormValues

/** 폼 칸 순서. 서버 오류가 나면 이 순서로 첫 번째 틀린 칸에 포커스를 옮긴다 */
export const SOURCE_FORM_FIELDS: readonly SourceFormField[] = [
  'name',
  'type',
  'url',
  'fetchIntervalMinutes',
]

/** 폼의 처음 값: 등록이면 기본값, 수정이면 그 소스의 값 */
export function initialFormValues(source?: SourceResponse): SourceFormValues {
  if (!source) {
    return { name: '', type: 'RSS', url: '', fetchIntervalMinutes: DEFAULT_FETCH_INTERVAL }
  }
  return {
    name: source.name,
    type: source.type,
    url: source.url,
    fetchIntervalMinutes: source.fetchIntervalMinutes,
  }
}

/**
 * 보내기 전 정리: 이름과 URL의 앞뒤 공백을 지운다.
 * 서버도 지우지만, URL 검증(@HttpUrl)은 공백을 지우기 전에 돌아서 " https://..."를 400으로 거절한다.
 */
export function normalizeFormValues(values: SourceFormValues): SourceFormValues {
  return { ...values, name: values.name.trim(), url: values.url.trim() }
}

export function buildCreateRequest(values: SourceFormValues): SourceCreateRequest {
  const v = normalizeFormValues(values)
  return { name: v.name, type: v.type, url: v.url, fetchIntervalMinutes: v.fetchIntervalMinutes }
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
  if (v.url !== original.url) patch.url = v.url
  if (v.fetchIntervalMinutes !== original.fetchIntervalMinutes) {
    patch.fetchIntervalMinutes = v.fetchIntervalMinutes
  }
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
 * - 검증 실패(errors): 폼에 있는 칸이면 그 칸 아래에. 폼에 없는 필드(html 등)는 위쪽 문구에 덧붙인다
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
