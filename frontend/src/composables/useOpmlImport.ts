import { onScopeDispose, ref, shallowRef, type Ref } from 'vue'
import { isAbortError } from '@/api/client'
import { importOpml } from '@/api/sources'
import type { OpmlImportResponse } from '@/api/types'
import { checkOpmlFile, toOpmlReadFailure, type OpmlReadFailure } from '@/utils/opml'

/**
 * OPML 파일을 서버에 보내 후보를 받는다 (저장하지 않음). 피드 찾기(useFeedDiscovery)와 같은 방식이다.
 *
 * - 한 번에 하나만: 다른 파일을 고르면 이전 요청을 취소하고, 늦게 도착한 이전 응답은 버린다
 * - 새로 읽으면 이전 결과를 지운다
 * - 1MB를 넘는 파일은 보내지 않고 바로 실패로 (서버도 413으로 막는다)
 * - 화면을 떠나면 기다리던 요청을 취소한다
 */
export function useOpmlImport() {
  const loading = ref(false)
  const result = shallowRef<OpmlImportResponse | null>(null)
  const failure = shallowRef<OpmlReadFailure | null>(null)
  let controller: AbortController | null = null

  async function read(file: Blob): Promise<void> {
    controller?.abort()
    controller = null
    result.value = null
    failure.value = null
    const tooLarge = checkOpmlFile(file)
    if (tooLarge) {
      loading.value = false
      failure.value = tooLarge
      return
    }
    const current = new AbortController()
    controller = current
    loading.value = true
    try {
      const response = await importOpml(file, current.signal)
      if (controller !== current) return
      result.value = response
    } catch (e) {
      if (controller !== current || isAbortError(e)) return
      failure.value = toOpmlReadFailure(e)
    } finally {
      if (controller === current) {
        loading.value = false
        controller = null
      }
    }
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
    read,
  }
}
