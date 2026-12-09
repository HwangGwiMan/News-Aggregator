import { getJson } from './client'
import type { LabelResponse } from './types'

/**
 * GET /api/labels: 소스에 붙은 라벨 전체와 각각의 소스 수. 이름순.
 * 화면의 라벨 필터 칩과 입력 제안용이다. 라벨을 만들고 고치는 것은 소스 API(labels 필드)로 한다.
 */
export function fetchLabels(signal?: AbortSignal): Promise<LabelResponse[]> {
  return getJson<LabelResponse[]>('/api/labels', {}, signal)
}
