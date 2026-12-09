import { onScopeDispose, ref } from 'vue'
import { fetchSources } from '@/api/sources'
import type { SourceResponse } from '@/api/types'

/**
 * 소스 목록 상태. 기사 화면(필터)과 소스 관리 화면이 함께 쓴다. 처음에 바로 불러온다.
 * 새로 고침을 연달아 누르면 앞 요청을 취소해서, 늦게 온 옛 응답이 새 목록을 덮어쓰지 않게 한다.
 */
export function useSources() {
  const sources = ref<SourceResponse[]>([])
  const loading = ref(false)
  const error = ref<unknown>(null)
  /** 한 번이라도 받았는지. "아직 모름"과 "소스 없음"을 구분한다 */
  const loaded = ref(false)

  let inFlight: AbortController | null = null

  async function reload(): Promise<void> {
    inFlight?.abort()
    const request = new AbortController()
    inFlight = request
    loading.value = true
    error.value = null
    try {
      const result = await fetchSources(request.signal)
      if (request.signal.aborted) return
      sources.value = result
      loaded.value = true
    } catch (e) {
      if (request.signal.aborted) return
      error.value = e
    } finally {
      if (inFlight === request) {
        loading.value = false
        inFlight = null
      }
    }
  }

  /** 수정 요청의 응답(바뀐 소스)으로 그 행만 바꾼다. 목록 전체를 다시 받지 않아도 된다 */
  function replace(updated: SourceResponse): void {
    sources.value = sources.value.map((s) => (s.id === updated.id ? updated : s))
  }

  /** 다른 곳에서 받은 목록으로 통째로 바꾼다 (수집 결과 자동 확인). 불러오는 중·오류 상태는 건드리지 않는다 */
  function replaceAll(list: SourceResponse[]): void {
    sources.value = list
  }

  void reload()
  onScopeDispose(() => inFlight?.abort())

  return { sources, loading, error, loaded, reload, replace, replaceAll }
}
