import type { HtmlPreviewRequest, HtmlPreviewResponse } from '@/api/types'
import { sameHtmlSelectors, toHtmlSelectors, type HtmlFormValues } from './htmlSelectors'
import { toRemoteFailure, type RemoteFailure } from './remoteFailure'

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

/** 미리보기 실패. 나누는 기준은 피드 찾기와 같다 (`toRemoteFailure`) */
export type PreviewFailure = RemoteFailure

export function toPreviewFailure(error: unknown): PreviewFailure {
  return toRemoteFailure(error, {
    input: '주소나 선택자를 확인해 주세요.',
    remote: '상대 사이트에서 페이지를 받지 못했습니다. 잠시 후 다시 시도해 주세요.',
  })
}

/** 결과 한 줄 요약. 화면 낭독기가 읽는 안내 영역에 넣는다 */
export function previewSummary(result: HtmlPreviewResponse): string {
  const parts = [`맞은 요소 ${result.matchedCount}개`, `저장될 기사 ${result.articleCount}개`]
  if (result.skippedCount > 0) parts.push(`건너뛸 기사 ${result.skippedCount}개`)
  return `미리보기 결과: ${parts.join(', ')}`
}
