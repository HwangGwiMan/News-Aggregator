import { ApiError, describeError } from '@/api/client'
import type { HtmlPreviewRequest, HtmlPreviewResponse } from '@/api/types'
import { sameHtmlSelectors, toHtmlSelectors, type HtmlFormValues } from './htmlSelectors'
import { toFormErrors, type SourceFieldErrors } from './sourceForm'

/**
 * 폼 입력을 미리보기 요청으로. 등록 요청과 같은 정리(주소 앞뒤 공백 제거, 빈 선택자 = null)를 한다.
 * 서버의 URL 검증(@HttpUrl)은 공백을 지우기 전에 돌아서, 지우지 않고 보내면 400이 된다.
 */
export function toPreviewRequest(url: string, html: HtmlFormValues): HtmlPreviewRequest {
  return { url: url.trim(), html: toHtmlSelectors(html) }
}

/** 두 미리보기 요청이 같은 입력인지. 미리본 뒤 입력을 고쳤는지 알 때 쓴다 (공백만 다르면 같음) */
export function samePreviewRequest(a: HtmlPreviewRequest, b: HtmlPreviewRequest): boolean {
  return a.url === b.url && sameHtmlSelectors(a.html, b.html)
}

/**
 * 미리보기 실패를 화면에 보여 줄 모양으로. **상태 코드로만** 나누고 서버 문구(detail)를 보고 분기하지 않는다.
 * 문구는 백엔드가 다듬을 수 있지만, 상태 코드의 뜻(422 = 입력을 고쳐야 함, 502 = 상대 사이트 문제)은 API 계약이다.
 *
 * - fields: 검증 실패(400 + errors). 칸 아래에 보여 준다 (등록과 같은 toFormErrors)
 * - input: 422. 선택자에 맞는 요소 없음, robots.txt 금지, 내부 주소 등
 * - remote: 본문(ProblemDetail)이 있는 502. 상대 사이트에서 받지 못함 (404, 시간 초과 등)
 *   본문 없는 502는 앞단 프록시가 우리 서버에 닿지 못한 것이라 other("서버에 연결할 수 없음")로 둔다
 * - other: 그 밖 (네트워크, 500 등)
 */
export type PreviewFailure =
  | { kind: 'fields'; fields: SourceFieldErrors; title: string; detail: null }
  | { kind: 'input' | 'remote' | 'other'; title: string; detail: string | null }

export function toPreviewFailure(error: unknown): PreviewFailure {
  if (error instanceof ApiError) {
    if (error.status === 400 && error.errors.length > 0) {
      const { fields, message } = toFormErrors(error)
      return { kind: 'fields', fields, title: message ?? '입력값을 확인해 주세요.', detail: null }
    }
    if (error.status === 422) {
      return { kind: 'input', title: '주소나 선택자를 확인해 주세요.', detail: error.message }
    }
    if (error.status === 502 && error.problem !== null) {
      return {
        kind: 'remote',
        title: '상대 사이트에서 페이지를 받지 못했습니다. 잠시 후 다시 시도해 주세요.',
        detail: error.message,
      }
    }
  }
  return { kind: 'other', title: describeError(error), detail: null }
}

/** 결과 한 줄 요약. 화면 낭독기가 읽는 안내 영역에 넣는다 */
export function previewSummary(result: HtmlPreviewResponse): string {
  const parts = [`맞은 요소 ${result.matchedCount}개`, `저장될 기사 ${result.articleCount}개`]
  if (result.skippedCount > 0) parts.push(`건너뛸 기사 ${result.skippedCount}개`)
  return `미리보기 결과: ${parts.join(', ')}`
}
