import { onScopeDispose, ref } from 'vue'
import { fetchLabels } from '@/api/labels'
import type { LabelResponse } from '@/api/types'

/**
 * 라벨 목록(GET /api/labels). 기사 화면(라벨 필터 칩)과 소스 폼(입력 제안)이 화면마다 따로 불러온다.
 * 화면을 떠나면 요청을 취소한다.
 * 불러오지 못해도 화면의 본 기능은 그대로 쓸 수 있어야 하므로 오류는 알리기만 한다 (필터를 숨기거나 제안을 빼고 진행).
 *
 * @param immediate false면 load()를 부를 때 처음 불러온다. 소스 폼은 폼을 그릴 때만 필요하다
 *                  (주소의 id가 잘못된 수정 화면 등에서는 요청하지 않는다)
 */
export function useLabels(options: { immediate?: boolean } = {}) {
  const labels = ref<LabelResponse[]>([])
  const error = ref<unknown>(null)
  const request = new AbortController()
  let started = false

  /** 처음 한 번만 불러온다. 다시 불러도 요청하지 않는다 */
  async function load(): Promise<void> {
    if (started) return
    started = true
    try {
      const result = await fetchLabels(request.signal)
      if (!request.signal.aborted) labels.value = result
    } catch (e) {
      if (!request.signal.aborted) error.value = e
    }
  }

  if (options.immediate ?? true) void load()
  onScopeDispose(() => request.abort())

  return { labels, error, load }
}
