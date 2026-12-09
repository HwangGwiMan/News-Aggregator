import { onScopeDispose, watch, type Ref } from 'vue'

export interface PollingOptions {
  /** 한 번 실행이 끝난 뒤 다음 실행까지 기다릴 시간(밀리초) */
  intervalMs: number
  /** false면 기다리던 실행을 지우고 진행 중인 실행을 취소한다. true가 되면 intervalMs 뒤에 처음 실행한다 */
  enabled: Readonly<Ref<boolean>>
}

/**
 * 탭이 보이는 동안만 일정 간격으로 task를 실행한다. 화면을 열어 둔 채 서버 상태를 다시 확인할 때 쓴다.
 *
 * - 다음 실행은 앞 실행이 **끝난 뒤** 예약한다(setInterval이 아니라 setTimeout을 이어 건다). 응답이 늦어도 요청이 겹치지 않는다
 * - 탭이 가려지면(visibilitychange) 기다리던 실행을 지우고 진행 중인 실행을 취소한다. 보이지 않는 탭이 요청을 계속 보내지 않게
 * - 다시 보이면 마지막 실행에서 intervalMs가 지났으면 바로, 아니면 남은 시간만큼 기다린다. 탭을 자주 오가도 요청이 몰리지 않는다
 * - task가 던진 오류는 무시하고 다음 주기에 다시 실행한다. 화면에 알릴지는 task가 정한다
 * - 컴포넌트가 사라지면(scope dispose) 모두 멈춘다
 *
 * task는 받은 signal을 요청에 넘겨야 취소된다.
 */
export function usePolling(
  task: (signal: AbortSignal) => Promise<void>,
  { intervalMs, enabled }: PollingOptions,
) {
  let timer: ReturnType<typeof setTimeout> | null = null
  let inFlight: AbortController | null = null
  /** 마지막으로 실행을 마친(또는 시작 기준으로 삼은) 시각. 다시 보일 때 남은 시간을 셈한다 */
  let lastRunAt = 0

  const visible = () => document.visibilityState !== 'hidden'

  function stop(): void {
    if (timer !== null) clearTimeout(timer)
    timer = null
    inFlight?.abort()
    inFlight = null
  }

  function schedule(delay: number): void {
    if (timer !== null) clearTimeout(timer)
    timer = setTimeout(() => {
      timer = null
      void run()
    }, delay)
  }

  async function run(): Promise<void> {
    const request = new AbortController()
    inFlight = request
    try {
      await task(request.signal)
    } catch {
      // 실패는 다음 주기에 다시 확인한다
    }
    // 취소됐으면(가려짐, 꺼짐) 예약은 다시 보일 때·켜질 때 한다
    if (request.signal.aborted) return
    inFlight = null
    lastRunAt = Date.now()
    if (enabled.value && visible()) schedule(intervalMs)
  }

  watch(
    enabled,
    (on) => {
      stop()
      if (!on) return
      // 켜진 순간을 "방금 확인함"으로 본다 (예: 목록을 막 불러옴)
      lastRunAt = Date.now()
      if (visible()) schedule(intervalMs)
    },
    { immediate: true },
  )

  function onVisibilityChange(): void {
    if (!enabled.value) return
    if (!visible()) {
      stop()
      return
    }
    if (timer !== null || inFlight !== null) return
    const elapsed = Date.now() - lastRunAt
    if (elapsed >= intervalMs) void run()
    else schedule(intervalMs - elapsed)
  }

  document.addEventListener('visibilitychange', onVisibilityChange)
  onScopeDispose(() => {
    document.removeEventListener('visibilitychange', onVisibilityChange)
    stop()
  })
}
