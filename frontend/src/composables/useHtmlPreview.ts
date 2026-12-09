import { onScopeDispose, ref, shallowRef, type Ref } from 'vue'
import { isAbortError } from '@/api/client'
import { previewHtml } from '@/api/sources'
import type { HtmlPreviewRequest, HtmlPreviewResponse } from '@/api/types'
import { toDisplayUrl } from '@/utils/displayUrl'
import { toPreviewFailure, type PreviewFailure } from '@/utils/htmlPreview'

/**
 * HTML 선택자 미리보기 요청과 상태(진행 중, 결과, 실패).
 *
 * - 한 번에 하나만: 다시 부르면 이전 요청을 취소하고, 늦게 도착한 이전 응답은 버린다
 * - 새로 미리보면 이전 결과를 지운다. 이전 결과가 남아 있으면 어느 입력의 결과인지 헷갈린다
 * - `request`는 지금 보이는 결과(또는 실패)를 만든 요청이다. 화면은 이것과 지금 입력을 비교해
 *   "입력이 바뀌었으니 다시 미리보라"고 알린다
 * - 화면을 떠나면 기다리던 요청을 취소한다 (서버는 상대 사이트를 기다리는 중일 수 있다)
 */
export function useHtmlPreview() {
  const loading = ref(false)
  const result = shallowRef<HtmlPreviewResponse | null>(null)
  const failure = shallowRef<PreviewFailure | null>(null)
  const request = shallowRef<HtmlPreviewRequest | null>(null)
  let controller: AbortController | null = null

  async function run(next: HtmlPreviewRequest): Promise<void> {
    controller?.abort()
    const current = new AbortController()
    controller = current
    loading.value = true
    result.value = null
    failure.value = null
    request.value = null
    try {
      const response = await previewHtml(next, current.signal)
      if (controller !== current) return
      result.value = response
    } catch (e) {
      if (controller !== current || isAbortError(e)) return
      failure.value = toPreviewFailure(e)
    } finally {
      if (controller === current) {
        request.value = next
        loading.value = false
        controller = null
      }
    }
  }

  /**
   * 사용자가 리다이렉트된 최종 주소(finalUrl)를 주소 칸에 넣었을 때 부른다.
   * 결과는 이미 그 주소에서 받은 페이지의 것이므로, 결과를 지우지 않고 "그 주소로 미리본 결과"로 바꿔 둔다.
   * finalUrl은 지운다: 이제 입력한 주소가 곧 최종 주소다.
   * 돌려주는 주소는 주소 칸에 넣을 모양(한글 도메인은 한글, `toDisplayUrl`)이다. 요청 기록도 같은 모양이라야
   * "미리본 뒤 주소를 고쳤는지" 비교가 맞는다.
   */
  function adoptFinalUrl(): string | null {
    const current = result.value
    if (!current?.finalUrl || !request.value) return null
    const url = toDisplayUrl(current.finalUrl)
    request.value = { ...request.value, url }
    result.value = { ...current, finalUrl: null }
    return url
  }

  onScopeDispose(() => {
    controller?.abort()
    controller = null
  })

  // 밖에서는 읽기만 한다. readonly()는 값의 타입까지 깊게 읽기 전용(DeepReadonly)으로 바꿔
  // 결과를 컴포넌트 prop(HtmlPreviewResponse)으로 넘길 수 없으므로 .value 대입만 타입으로 막는다.
  const readOnly = <T>(r: Ref<T>): Readonly<Ref<T>> => r
  return {
    loading: readOnly(loading),
    result: readOnly(result),
    failure: readOnly(failure),
    request: readOnly(request),
    run,
    adoptFinalUrl,
  }
}
