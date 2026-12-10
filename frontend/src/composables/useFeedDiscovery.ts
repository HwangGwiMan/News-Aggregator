import { onScopeDispose, ref, shallowRef, type Ref } from 'vue'
import { isAbortError } from '@/api/client'
import { discoverFeeds } from '@/api/sources'
import type { FeedDiscoveryResponse } from '@/api/types'
import { toDiscoveryFailure, type DiscoveryFailure } from '@/utils/feedDiscovery'

/**
 * 사이트 주소로 피드 찾기 요청과 상태(진행 중, 결과, 실패). 미리보기(`useHtmlPreview`)와 같은 방식이다.
 *
 * - 한 번에 하나만: 다시 부르면 이전 요청을 취소하고, 늦게 도착한 이전 응답은 버린다
 * - 새로 찾으면 이전 결과를 지운다
 * - `searchedUrl`은 지금 보이는 결과(또는 실패)를 만든 주소다. 후보를 고르면 주소 칸이 바뀌므로
 *   화면은 이것으로 "어느 주소에서 찾은 결과인지"를 보여 준다
 * - 화면을 떠나면 기다리던 요청을 취소한다 (서버는 상대 사이트를 기다리는 중일 수 있다)
 */
export function useFeedDiscovery() {
  const loading = ref(false)
  const result = shallowRef<FeedDiscoveryResponse | null>(null)
  const failure = shallowRef<DiscoveryFailure | null>(null)
  const searchedUrl = ref<string | null>(null)
  let controller: AbortController | null = null

  async function run(url: string): Promise<void> {
    controller?.abort()
    const current = new AbortController()
    controller = current
    loading.value = true
    result.value = null
    failure.value = null
    searchedUrl.value = null
    try {
      const response = await discoverFeeds({ url }, current.signal)
      if (controller !== current) return
      result.value = response
    } catch (e) {
      if (controller !== current || isAbortError(e)) return
      failure.value = toDiscoveryFailure(e)
    } finally {
      if (controller === current) {
        searchedUrl.value = url
        loading.value = false
        controller = null
      }
    }
  }

  /** 결과를 치운다 (유형을 RSS가 아닌 것으로 바꿨을 때). 진행 중인 요청도 취소한다 */
  function clear(): void {
    controller?.abort()
    controller = null
    loading.value = false
    result.value = null
    failure.value = null
    searchedUrl.value = null
  }

  onScopeDispose(() => {
    controller?.abort()
    controller = null
  })

  // 밖에서는 읽기만 한다 (useHtmlPreview와 같은 이유로 readonly() 대신 타입으로 막는다)
  const readOnly = <T>(r: Ref<T>): Readonly<Ref<T>> => r
  return {
    loading: readOnly(loading),
    result: readOnly(result),
    failure: readOnly(failure),
    searchedUrl: readOnly(searchedUrl),
    run,
    clear,
  }
}
