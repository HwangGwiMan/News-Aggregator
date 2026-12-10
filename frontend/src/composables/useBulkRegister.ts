import { onScopeDispose, ref, shallowRef, type Ref } from 'vue'
import { ApiError, isAbortError, NetworkError } from '@/api/client'
import { createSource } from '@/api/sources'
import type { OpmlFeed } from '@/api/types'
import {
  registerFailureMessage,
  registerSummary,
  toCreateRequest,
  type RegisterState,
} from '@/utils/opml'

export type { RegisterState }

/**
 * 고른 OPML 후보를 등록 API(POST /api/sources)로 **하나씩 차례로** 보낸다.
 *
 * - 차례로 보내는 이유: DB 저장뿐이라 수백 개도 몇 초면 끝나고, 결과가 목록 순서대로 쌓이며, 멈추기가 쉽다
 * - 상태는 후보 주소(응답에서 겹치지 않음)별로 남긴다. 실패한 후보는 다시 보낼 수 있다
 * - stop(): 지금 보낸 요청은 끝까지 기다리고 그다음부터 보내지 않는다. 보낸 요청을 취소하면 서버가 저장했는지 알 수 없다
 * - 401(세션이 끝남, 로그인 화면으로 감)이나 서버에 닿지 못하면 남은 것도 실패할 것이므로 멈춘다
 * - 화면을 떠나면 기다리던 요청을 취소하고 멈춘다 (이미 등록한 것은 소스 목록에 있다)
 */
export function useBulkRegister() {
  const states = shallowRef<ReadonlyMap<string, RegisterState>>(new Map())
  const running = ref(false)
  /** 이번 등록에서 끝낸 수와 보낼 수 */
  const progress = ref({ done: 0, total: 0 })
  /** 끝난 뒤 요약. 시작하면 지운다 */
  const summary = ref<string | null>(null)
  let stopRequested = false
  let controller: AbortController | null = null

  function setState(url: string, state: RegisterState | null): void {
    const next = new Map(states.value)
    if (state === null) next.delete(url)
    else next.set(url, state)
    states.value = next
  }

  async function run(feeds: readonly OpmlFeed[]): Promise<void> {
    if (running.value || feeds.length === 0) return
    running.value = true
    stopRequested = false
    summary.value = null
    progress.value = { done: 0, total: feeds.length }
    let registered = 0
    let failed = 0
    const current = new AbortController()
    controller = current
    try {
      for (const feed of feeds) {
        if (stopRequested) break
        setState(feed.url, { status: 'registering' })
        try {
          const source = await createSource(toCreateRequest(feed), current.signal)
          setState(feed.url, { status: 'registered', sourceId: source.id })
          registered++
        } catch (e) {
          if (isAbortError(e)) {
            setState(feed.url, null)
            return
          }
          setState(feed.url, { status: 'failed', message: registerFailureMessage(e) })
          failed++
          if ((e instanceof ApiError && e.status === 401) || e instanceof NetworkError) {
            stopRequested = true
          }
        }
        progress.value = { done: progress.value.done + 1, total: feeds.length }
      }
      summary.value = registerSummary({
        registered,
        failed,
        remaining: feeds.length - progress.value.done,
      })
    } finally {
      if (controller === current) controller = null
      running.value = false
    }
  }

  /** 지금 보낸 요청이 끝나면 멈춘다 */
  function stop(): void {
    stopRequested = true
  }

  /** 다른 파일을 읽었을 때 지난 결과를 치운다 (등록 중에는 하지 않음) */
  function reset(): void {
    if (running.value) return
    states.value = new Map()
    summary.value = null
    progress.value = { done: 0, total: 0 }
  }

  // 취소된 요청은 AbortError로 끝나고 run이 거기서 멈춘다
  onScopeDispose(() => {
    controller?.abort()
    controller = null
  })

  const readOnly = <T>(r: Ref<T>): Readonly<Ref<T>> => r
  return {
    states: readOnly(states),
    running: readOnly(running),
    progress: readOnly(progress),
    summary: readOnly(summary),
    run,
    stop,
    reset,
  }
}
