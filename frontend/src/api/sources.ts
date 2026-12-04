import { getJson } from './client'
import type { SourceResponse } from './types'

/** GET /api/sources: 전체 소스 목록 (꺼진 소스 포함) */
export function fetchSources(signal?: AbortSignal): Promise<SourceResponse[]> {
  return getJson<SourceResponse[]>('/api/sources', {}, signal)
}
