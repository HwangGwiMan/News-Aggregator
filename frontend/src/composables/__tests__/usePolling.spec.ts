import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { effectScope, nextTick, ref } from 'vue'
import { flushPromises } from '@vue/test-utils'
import { usePolling } from '../usePolling'

const INTERVAL = 60_000

let visibility: DocumentVisibilityState = 'visible'

/** 탭을 가리거나 보이게 한다. jsdom은 늘 visible이라 값을 바꾸고 이벤트를 직접 보낸다 */
function setVisibility(state: DocumentVisibilityState): void {
  visibility = state
  document.dispatchEvent(new Event('visibilitychange'))
}

beforeEach(() => {
  // Date도 바꿔야 "마지막 확인에서 지난 시간"이 타이머와 함께 흐른다. flushPromises가 쓰는 setImmediate는 그대로 둔다
  vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout', 'Date'] })
  visibility = 'visible'
  vi.spyOn(document, 'visibilityState', 'get').mockImplementation(() => visibility)
})

afterEach(() => {
  vi.useRealTimers()
  vi.restoreAllMocks()
})

/** 실행할 때마다 끝내지 않은 약속을 돌려주는 task. 테스트가 finish로 끝낸다 */
function setup(enabledAtStart = true) {
  const runs: { signal: AbortSignal; finish: (error?: unknown) => void }[] = []
  const task = vi.fn<(signal: AbortSignal) => Promise<void>>(
    (signal) =>
      new Promise<void>((resolve, reject) => {
        runs.push({ signal, finish: (error) => (error ? reject(error) : resolve()) })
      }),
  )
  const enabled = ref(enabledAtStart)
  const scope = effectScope()
  scope.run(() => usePolling(task, { intervalMs: INTERVAL, enabled }))
  return { task, runs, enabled, scope }
}

async function advance(ms: number): Promise<void> {
  await vi.advanceTimersByTimeAsync(ms)
}

describe('usePolling', () => {
  it('켜진 뒤 한 주기가 지나야 처음 실행하고, 끝난 뒤 다시 한 주기를 기다린다', async () => {
    const { task, runs, scope } = setup()

    await advance(INTERVAL - 1)
    expect(task).not.toHaveBeenCalled()
    await advance(1)
    expect(task).toHaveBeenCalledTimes(1)

    // 끝나지 않은 동안은 다음 실행을 예약하지 않는다 (겹치지 않음)
    await advance(INTERVAL * 3)
    expect(task).toHaveBeenCalledTimes(1)

    runs[0]!.finish()
    await flushPromises()
    await advance(INTERVAL - 1)
    expect(task).toHaveBeenCalledTimes(1)
    await advance(1)
    expect(task).toHaveBeenCalledTimes(2)
    scope.stop()
  })

  it('실패해도 다음 주기에 다시 실행한다', async () => {
    const { task, runs, scope } = setup()
    await advance(INTERVAL)
    runs[0]!.finish(new Error('실패'))
    await flushPromises()

    await advance(INTERVAL)
    expect(task).toHaveBeenCalledTimes(2)
    scope.stop()
  })

  it('꺼져 있으면 실행하지 않고, 끄면 진행 중인 실행을 취소하고 예약도 지운다', async () => {
    const { task, runs, enabled, scope } = setup(false)
    await advance(INTERVAL * 2)
    expect(task).not.toHaveBeenCalled()

    enabled.value = true
    await nextTick()
    await advance(INTERVAL)
    expect(task).toHaveBeenCalledTimes(1)

    enabled.value = false
    await nextTick()
    expect(runs[0]!.signal.aborted).toBe(true)
    runs[0]!.finish()
    await flushPromises()
    await advance(INTERVAL * 2)
    expect(task).toHaveBeenCalledTimes(1)

    // 다시 켜면 그때부터 한 주기
    enabled.value = true
    await nextTick()
    await advance(INTERVAL - 1)
    expect(task).toHaveBeenCalledTimes(1)
    await advance(1)
    expect(task).toHaveBeenCalledTimes(2)
    scope.stop()
  })

  it('탭이 가려진 동안은 실행하지 않고, 진행 중인 실행은 취소한다', async () => {
    const { task, runs, scope } = setup()
    await advance(INTERVAL)
    expect(task).toHaveBeenCalledTimes(1)

    setVisibility('hidden')
    expect(runs[0]!.signal.aborted).toBe(true)
    await advance(INTERVAL * 5)
    expect(task).toHaveBeenCalledTimes(1)
    scope.stop()
  })

  it('다시 보일 때 마지막 실행에서 한 주기가 지났으면 바로 실행한다', async () => {
    const { task, runs, scope } = setup()
    await advance(INTERVAL)
    runs[0]!.finish()
    await flushPromises()

    setVisibility('hidden')
    await advance(INTERVAL * 2)
    setVisibility('visible')
    expect(task).toHaveBeenCalledTimes(2)
    scope.stop()
  })

  it('다시 보일 때 한 주기가 지나지 않았으면 남은 시간만 기다린다', async () => {
    const { task, runs, scope } = setup()
    await advance(INTERVAL)
    runs[0]!.finish()
    await flushPromises()

    setVisibility('hidden')
    await advance(20_000)
    setVisibility('visible')
    expect(task).toHaveBeenCalledTimes(1)
    await advance(INTERVAL - 20_000 - 1)
    expect(task).toHaveBeenCalledTimes(1)
    await advance(1)
    expect(task).toHaveBeenCalledTimes(2)
    scope.stop()
  })

  it('가려진 동안 켜지면, 보일 때 켜진 시각에서 남은 시간만 기다린다', async () => {
    const { task, enabled, scope } = setup(false)
    setVisibility('hidden')
    enabled.value = true
    await nextTick()
    await advance(INTERVAL * 2)
    expect(task).not.toHaveBeenCalled()

    setVisibility('visible')
    expect(task).toHaveBeenCalledTimes(1)
    scope.stop()
  })

  it('실행 중에 visible 이벤트가 와도 겹쳐 실행하지 않는다', async () => {
    const { task, runs, scope } = setup()
    await advance(INTERVAL * 2) // 실행 중인 채로 한 주기가 더 지남
    expect(task).toHaveBeenCalledTimes(1)

    setVisibility('visible')
    expect(task).toHaveBeenCalledTimes(1)
    runs[0]!.finish()
    await flushPromises()
    await advance(INTERVAL)
    expect(task).toHaveBeenCalledTimes(2)
    scope.stop()
  })

  it('가려서 취소된 실행이 늦게 끝나도, 그 뒤에 시작한 실행을 놓치지 않는다', async () => {
    const { task, runs, scope } = setup()
    await advance(INTERVAL)
    setVisibility('hidden') // 첫 실행 취소
    setVisibility('visible') // 한 주기가 지났으므로 바로 두 번째 실행
    expect(task).toHaveBeenCalledTimes(2)

    runs[0]!.finish() // 취소된 첫 실행이 이제야 끝남
    await flushPromises()
    setVisibility('hidden')
    expect(runs[1]!.signal.aborted).toBe(true)
    await advance(INTERVAL * 3)
    expect(task).toHaveBeenCalledTimes(2)
    scope.stop()
  })

  it('사라지면(scope 정리) 진행 중인 실행을 취소하고 더 실행하지 않는다', async () => {
    const { task, runs, scope } = setup()
    await advance(INTERVAL)
    scope.stop()
    expect(runs[0]!.signal.aborted).toBe(true)

    setVisibility('hidden')
    setVisibility('visible')
    await advance(INTERVAL * 3)
    expect(task).toHaveBeenCalledTimes(1)
  })
})
