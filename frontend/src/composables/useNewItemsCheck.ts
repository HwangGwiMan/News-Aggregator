import { computed, ref, watch, type Ref } from 'vue'
import { fetchItems } from '@/api/items'
import type { ItemResponse } from '@/api/types'
import { compareItemOrder } from '@/utils/itemOrder'
import type { ItemFilter } from './useItems'
import { usePolling } from './usePolling'

/** 새 기사를 확인하는 간격. 서버가 1분마다 수집한다 */
export const NEW_ITEMS_CHECK_INTERVAL_MS = 60_000

/**
 * 보고 있는 기사 목록보다 새 기사가 들어왔는지 주기적으로 확인한다 (#32). 목록은 바꾸지 않고 hasNew만 알린다.
 *
 * - 같은 조건으로 첫 페이지의 맨 위 한 건(size=1)만 받아, 지금 목록의 맨 위 기사보다 앞(서버 정렬 순서)이면 새 기사.
 *   목록이 비어 있었으면 한 건이라도 오면 새 기사
 * - 첫 페이지를 받은 뒤부터 확인한다(loaded). 조건이 없거나(null) 못 받았으면 확인하지 않는다
 * - 새 기사를 찾으면 확인을 멈춘다(개수를 알려 주지 않으므로 더 물어볼 것이 없음). 목록을 다시 불러오거나
 *   조건이 바뀌면(loaded가 false가 됨) hasNew를 내리고 처음부터 다시 센다
 * - 확인 요청이 실패해도 알리지 않는다(다음 주기에 다시). 401이면 다른 요청처럼 로그인 화면으로 간다(client.ts)
 *
 * 한계: 발행 시각이 오래된 기사가 늦게 수집되면 목록 중간에 들어가 맨 위 비교로는 찾지 못한다.
 */
export function useNewItemsCheck(
  filter: Readonly<Ref<ItemFilter | null>>,
  items: Readonly<Ref<readonly ItemResponse[]>>,
  loaded: Readonly<Ref<boolean>>,
  intervalMs = NEW_ITEMS_CHECK_INTERVAL_MS,
) {
  const hasNew = ref(false)

  watch(loaded, (now) => {
    if (!now) hasNew.value = false
  })

  const enabled = computed(() => filter.value !== null && loaded.value && !hasNew.value)

  usePolling(
    async (signal) => {
      const current = filter.value
      if (current === null) return
      const page = await fetchItems(
        { sourceId: current.sourceId, q: current.q, label: current.label, size: 1 },
        signal,
      )
      if (signal.aborted) return
      const latest = page.items[0]
      const top = items.value[0]
      if (latest && (!top || compareItemOrder(latest, top) < 0)) hasNew.value = true
    },
    { intervalMs, enabled },
  )

  return { hasNew }
}
