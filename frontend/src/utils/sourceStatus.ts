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

/**
 * 켜져 있고 다음 수집 시각이 이미 지났는지. 백엔드 Dispatcher가 1분마다 이런 소스를 골라 수집한다.
 * "지금 수집" 직후나 오래 꺼 두었다 다시 켠 소스가 여기에 해당한다. 지난 시각을 그대로 보여 주면 헷갈리므로 "곧"으로 표시한다.
 */
export function isFetchDue(source: SourceResponse, now: number = Date.now()): boolean {
  return source.enabled && Date.parse(source.nextFetchAt) <= now
}
