import type { SourceResponse } from '@/api/types'

export type SourceStatus = 'disabled' | 'failing' | 'pending' | 'ok'

/**
 * 소스의 수집 상태. 화면에 배지 하나로 보여 준다.
 * - disabled: 꺼져 있어 수집하지 않음 (실패 기록이 있어도 꺼진 것이 먼저)
 * - failing: 최근 수집이 연속으로 실패 중 (백엔드가 실패할 때마다 다음 수집을 늦춘다)
 * - pending: 아직 한 번도 수집하지 않음 (등록 직후)
 * - ok: 마지막 수집 성공
 */
export function sourceStatus(source: SourceResponse): SourceStatus {
  if (!source.enabled) return 'disabled'
  if (source.consecutiveFailures > 0) return 'failing'
  if (source.lastFetchedAt === null) return 'pending'
  return 'ok'
}

export function sourceStatusLabel(source: SourceResponse): string {
  switch (sourceStatus(source)) {
    case 'disabled':
      return '꺼짐'
    case 'failing':
      return `실패 중 (${source.consecutiveFailures}회 연속)`
    case 'pending':
      return '수집 대기'
    case 'ok':
      return '정상'
  }
}
