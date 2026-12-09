import { computed, reactive, watch, type Ref } from 'vue'
import { fetchSources } from '@/api/sources'
import type { SourceResponse } from '@/api/types'
import { isFetchDue } from '@/utils/sourceStatus'
import { usePolling } from './usePolling'

/** 결과를 기다리는 동안 목록을 다시 받는 간격. 서버 수집기는 1분마다 돌고 수집에 몇 초 걸린다 */
export const COLLECTION_CHECK_INTERVAL_MS = 15_000
/** 이만큼 지나도 결과가 없으면 그 소스는 그만 기다린다 (수집기가 멈췄거나 밀린 경우 끝없이 요청하지 않게) */
export const COLLECTION_WAIT_LIMIT_MS = 5 * 60_000

interface Waiting {
  /** 기다리기 시작할 때의 마지막 수집 시각. 이 값이 바뀌면 수집 결과가 기록된 것이다 */
  lastFetchedAt: string | null
  /** 기다리기 시작한 시각 (한도 계산) */
  since: number
  /** 한도를 넘어 더 확인하지 않음. 결과가 나중에 보이면(새로 고침 등) 그대로 알린다 */
  expired: boolean
}

export interface CollectionWatchOptions {
  sources: Readonly<Ref<readonly SourceResponse[]>>
  /** 목록을 한 번이라도 받았는지 */
  loaded: Readonly<Ref<boolean>>
  /**
   * true면 확인을 멈추고 진행 중인 요청을 버린다: 행 버튼이 처리 중이거나 직접 새로 고치는 중.
   * 늦게 온 목록이 방금 바꾼 행을 옛 값으로 덮지 않게 (행 버튼과 새로 고침이 서로를 막는 것과 같은 이유)
   */
  paused: Readonly<Ref<boolean>>
  /** 다시 받은 목록으로 화면을 바꾼다. "불러오는 중" 상태는 쓰지 않는다(행 버튼을 막지 않게) */
  apply: (list: SourceResponse[]) => void
  /** 기다리던 소스의 수집 결과가 기록됐을 때. ok는 성공 여부 */
  onCollected: (source: SourceResponse, ok: boolean) => void
}

/**
 * 소스 관리 화면에서 수집 결과를 기다리는 소스가 있는 동안 목록을 조용히 다시 받는다 (#89).
 *
 * - 기다리기 시작: 받은 목록에 켜져 있고 다음 수집 시각이 지난 소스("곧 수집")가 있으면.
 *   지금 수집, 새 소스, 주소·선택자 변경, 다시 켬이 모두 이 상태라 누른 버튼을 따로 기억하지 않는다
 * - 결과: 마지막 수집 시각(lastFetchedAt)이 바뀌면 기록된 것이다(실패해도 바뀐다). 성공 여부는 연속 실패 횟수로.
 *   다음 수집 시각으로 판단하지 않는다: 서버는 수집을 **시작할 때** 다음 수집 시각부터 미루고 결과는 끝난 뒤 적는다
 * - 끄면 기다리지 않는다. 5분이 지나도 결과가 없으면 그만 확인한다(restart로 다시)
 * - 확인은 탭이 보일 때만, 15초마다(usePolling). 실패는 알리지 않고 다음 주기에 다시
 */
export function useCollectionWatch(options: CollectionWatchOptions) {
  const { sources, loaded, paused, apply, onCollected } = options
  const waiting = reactive(new Map<number, Waiting>())

  watch(
    sources,
    (list) => {
      // 소스는 지울 수 없어(끄기로 대신) 목록에서 사라지는 경우는 따로 다루지 않는다
      const now = Date.now()
      for (const source of list) {
        const entry = waiting.get(source.id)
        if (entry) {
          if (!source.enabled) {
            waiting.delete(source.id)
          } else if (source.lastFetchedAt !== entry.lastFetchedAt) {
            waiting.delete(source.id)
            onCollected(source, source.consecutiveFailures === 0)
          }
          continue
        }
        if (isFetchDue(source, now)) {
          waiting.set(source.id, {
            lastFetchedAt: source.lastFetchedAt,
            since: now,
            expired: false,
          })
        }
      }
    },
    { immediate: true },
  )

  /** 한도를 넘은 것은 확인 대상에서 뺀다 */
  function expireOld(): void {
    const now = Date.now()
    for (const entry of waiting.values()) {
      if (!entry.expired && now - entry.since >= COLLECTION_WAIT_LIMIT_MS) entry.expired = true
    }
  }

  const active = computed(() => [...waiting.values()].some((entry) => !entry.expired))
  const enabled = computed(() => loaded.value && !paused.value && active.value)

  usePolling(
    async (signal) => {
      expireOld()
      if (!active.value) return
      const list = await fetchSources(signal)
      // 멈추면(paused) usePolling이 요청을 취소하므로, 취소된 응답만 버리면 된다
      if (signal.aborted) return
      apply(list)
    },
    { intervalMs: COLLECTION_CHECK_INTERVAL_MS, enabled },
  )

  /**
   * 기다림의 한도를 처음부터 다시 센다. id가 없으면 기다리는 모든 소스.
   * 사용자가 그 소스에 버튼을 눌렀거나 직접 새로 고쳤으면 다시 볼 만하다
   */
  function restart(id?: number): void {
    const now = Date.now()
    for (const [key, entry] of waiting) {
      if (id === undefined || key === id) Object.assign(entry, { since: now, expired: false })
    }
  }

  return { restart }
}
