import { computed, onScopeDispose, reactive } from 'vue'
import { describeError, isAbortError } from '@/api/client'
import { requestFetchNow, updateSource } from '@/api/sources'
import type { SourceResponse } from '@/api/types'

export type SourceAction = 'toggle' | 'fetchNow'

/** 소스 한 행의 버튼 상태 */
export interface SourceRowState {
  /** 진행 중인 요청. 있으면 그 행의 버튼을 모두 막는다 (두 번 누르기, 요청끼리 엇갈림 방지) */
  busy: SourceAction | null
  error: string | null
  /** 성공 안내 ("1분 안에 수집됩니다." 등) */
  notice: string | null
}

const IDLE: Readonly<SourceRowState> = Object.freeze({ busy: null, error: null, notice: null })

/**
 * 소스 관리 화면의 행별 동작(켜기/끄기, 지금 수집).
 *
 * - 화면은 **서버 응답으로만** 바꾼다(onUpdated). 미리 바꿨다가 실패하면 되돌리는 낙관적 갱신은 하지 않는다.
 *   버튼 하나 누르고 결과를 기다리는 화면이라 단순한 쪽이 낫고, 서버가 정한 값(다음 수집 시각 등)을 그대로 보여 줄 수 있다.
 * - 상태는 행(소스 id)마다 따로 둔다. 한 행이 처리 중이어도 다른 소스는 계속 조작할 수 있다.
 */
export function useSourceActions(onUpdated: (source: SourceResponse) => void) {
  const rows = reactive(new Map<number, SourceRowState>())
  const controllers = new Set<AbortController>()

  /** 어느 행이든 처리 중인지. 이때는 목록 새로 고침을 막는다 (늦게 온 목록이 방금 바꾼 행을 덮지 않게) */
  const busy = computed(() => [...rows.values()].some((row) => row.busy !== null))

  function stateOf(id: number): Readonly<SourceRowState> {
    return rows.get(id) ?? IDLE
  }

  async function run(
    id: number,
    action: SourceAction,
    call: (signal: AbortSignal) => Promise<SourceResponse>,
    notice: (updated: SourceResponse) => string,
  ): Promise<void> {
    if (stateOf(id).busy !== null) return
    const controller = new AbortController()
    controllers.add(controller)
    rows.set(id, { busy: action, error: null, notice: null })
    try {
      const updated = await call(controller.signal)
      onUpdated(updated)
      rows.set(id, { busy: null, error: null, notice: notice(updated) })
    } catch (e) {
      // 화면을 떠나 취소된 요청은 보여 줄 곳이 없다.
      if (isAbortError(e)) return
      rows.set(id, { busy: null, error: describeError(e), notice: null })
    } finally {
      controllers.delete(controller)
    }
  }

  function toggleEnabled(source: SourceResponse): Promise<void> {
    return run(
      source.id,
      'toggle',
      (signal) => updateSource(source.id, { enabled: !source.enabled }, signal),
      (updated) => (updated.enabled ? '수집을 켰습니다.' : '수집을 껐습니다.'),
    )
  }

  function fetchNow(source: SourceResponse): Promise<void> {
    return run(
      source.id,
      'fetchNow',
      (signal) => requestFetchNow(source.id, signal),
      () => '1분 안에 수집됩니다. 결과를 자동으로 확인합니다.',
    )
  }

  /** 행 안내를 바꾼다 (수집 결과 등). 처리 중인 행은 그 요청의 결과가 곧 덮으므로 건드리지 않는다 */
  function notify(id: number, notice: string): void {
    if (stateOf(id).busy !== null) return
    rows.set(id, { busy: null, error: null, notice })
  }

  /** 안내와 오류를 지운다. 목록을 새로 받으면 이전 결과 문구는 맞지 않을 수 있다 */
  function clearMessages(): void {
    for (const [id, row] of rows) {
      if (row.busy === null) rows.delete(id)
    }
  }

  // 화면을 떠나면 응답을 기다리지 않는다. 요청은 이미 서버에 갔을 수 있으므로 취소는 "응답을 버린다"는 뜻이다.
  onScopeDispose(() => {
    for (const controller of controllers) controller.abort()
  })

  return { busy, stateOf, toggleEnabled, fetchNow, notify, clearMessages }
}
