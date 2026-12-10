import { ApiError, describeError } from '@/api/client'
import { toFormErrors, type SourceFieldErrors } from './sourceForm'

/**
 * 서버가 요청 안에서 상대 사이트를 읽는 API(선택자 미리보기, 피드 찾기)의 실패를 화면에 보여 줄 모양으로.
 * **상태 코드로만** 나누고 서버 문구(detail)를 보고 분기하지 않는다.
 * 문구는 백엔드가 다듬을 수 있지만, 상태 코드의 뜻(422 = 입력을 고쳐야 함, 502 = 상대 사이트 문제)은 API 계약이다.
 *
 * - fields: 검증 실패(400 + errors). 칸 아래에 보여 준다 (등록과 같은 toFormErrors)
 * - input: 422. 맞는 요소 없음, 피드도 HTML도 아님, robots.txt 금지, 내부 주소 등
 * - remote: 본문(ProblemDetail)이 있는 502. 상대 사이트에서 받지 못함 (404, 시간 초과 등)
 *   본문 없는 502는 앞단 프록시가 우리 서버에 닿지 못한 것이라 other("서버에 연결할 수 없음")로 둔다
 * - other: 그 밖 (네트워크, 500 등)
 */
export type RemoteFailure =
  | { kind: 'fields'; fields: SourceFieldErrors; title: string; detail: null }
  | { kind: 'input' | 'remote' | 'other'; title: string; detail: string | null }

/** 기능마다 다른 안내 문구. 서버의 이유(detail)는 그 아래 그대로 덧붙는다 */
export interface RemoteFailureTitles {
  input: string
  remote: string
}

export function toRemoteFailure(error: unknown, titles: RemoteFailureTitles): RemoteFailure {
  if (error instanceof ApiError) {
    if (error.status === 400 && error.errors.length > 0) {
      const { fields, message } = toFormErrors(error)
      return { kind: 'fields', fields, title: message ?? '입력값을 확인해 주세요.', detail: null }
    }
    if (error.status === 422) {
      return { kind: 'input', title: titles.input, detail: error.message }
    }
    if (error.status === 502 && error.problem !== null) {
      return { kind: 'remote', title: titles.remote, detail: error.message }
    }
  }
  return { kind: 'other', title: describeError(error), detail: null }
}
