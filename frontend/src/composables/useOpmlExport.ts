import { onScopeDispose, ref, type Ref } from 'vue'
import { describeError, isAbortError } from '@/api/client'
import { exportOpml } from '@/api/sources'
import { filenameFromContentDisposition, saveBlob } from '@/utils/download'

/** 서버가 파일 이름을 알려 주지 않을 때 */
export const DEFAULT_OPML_FILENAME = 'news-aggregator.opml'

/**
 * OPML 내보내기: 파일을 fetch로 받아 내려받게 한다.
 * 링크(`<a href download>`)로 받지 않는 이유: 세션이 끝났거나 서버 오류면 오류 응답(JSON)이 파일로 저장되고
 * 화면은 모른다. fetch로 받으면 401은 다른 요청처럼 로그인 화면으로, 오류는 화면에 알린다.
 */
export function useOpmlExport() {
  const loading = ref(false)
  const error = ref<string | null>(null)
  /** 마지막으로 내려받은 파일 이름 (성공 안내에 씀) */
  const savedAs = ref<string | null>(null)
  let controller: AbortController | null = null

  async function download(): Promise<void> {
    if (loading.value) return
    const current = new AbortController()
    controller = current
    loading.value = true
    error.value = null
    savedAs.value = null
    try {
      const file = await exportOpml(current.signal)
      const name =
        filenameFromContentDisposition(file.headers.get('Content-Disposition')) ??
        DEFAULT_OPML_FILENAME
      saveBlob(file.blob, name)
      savedAs.value = name
    } catch (e) {
      if (!isAbortError(e)) error.value = describeError(e)
    } finally {
      if (controller === current) controller = null
      loading.value = false
    }
  }

  onScopeDispose(() => {
    controller?.abort()
    controller = null
  })

  const readOnly = <T>(r: Ref<T>): Readonly<Ref<T>> => r
  return {
    loading: readOnly(loading),
    error: readOnly(error),
    savedAs: readOnly(savedAs),
    download,
  }
}
