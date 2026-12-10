import { computed, onScopeDispose, ref, watch, type Ref } from 'vue'
import { fetchItems } from '@/api/items'
import type { ItemResponse } from '@/api/types'

/** 목록 조건. 둘 다 null이면 전체 */
export interface ItemFilter {
  sourceId: number | null
  q: string | null
  /** 이 라벨이 붙은 소스의 기사. 없으면(undefined·null) 라벨로 거르지 않는다 */
  label?: string | null
  /** true면 즐겨찾기한 기사만. 없으면(undefined·false) 거르지 않는다 */
  bookmarked?: boolean
}

const sameFilter = (a: ItemFilter | null | undefined, b: ItemFilter | null | undefined) =>
  a === b ||
  (!!a &&
    !!b &&
    a.sourceId === b.sourceId &&
    a.q === b.q &&
    (a.label ?? null) === (b.label ?? null) &&
    (a.bookmarked ?? false) === (b.bookmarked ?? false))

/**
 * 기사 목록 상태와 페이지 불러오기. 화면 컴포넌트는 이 상태를 보여 주기만 한다.
 *
 * - 조건(filter)이 바뀌면 목록을 비우고 첫 페이지부터 다시 불러온다 (처음에도 바로 불러온다).
 *   조건 객체가 새로 만들어져도 값이 같으면 다시 불러오지 않는다 (주소의 다른 쿼리만 바뀐 경우 등)
 * - filter가 null이면 불러오지 않고 목록을 비운다 (화면이 요청을 보내면 안 된다고 판단한 경우. 예: 한도를 넘은 검색어)
 * - 새 요청을 보내면 진행 중인 이전 요청은 취소(AbortController)한다.
 *   조건을 빠르게 바꿀 때 먼저 보낸 요청의 응답이 늦게 도착해 새 목록을 덮어쓰는 것을 막는다
 */
export function useItems(filter: Readonly<Ref<ItemFilter | null>>, pageSize = 20) {
  const items = ref<ItemResponse[]>([])
  const nextCursor = ref<string | null>(null)
  const loading = ref(false)
  const error = ref<unknown>(null)
  /** 현재 필터로 첫 페이지를 한 번이라도 받았는지. "아직 모름"과 "기사 없음"을 구분한다 */
  const loaded = ref(false)

  let inFlight: AbortController | null = null

  async function load(reset: boolean): Promise<void> {
    inFlight?.abort()
    const current = filter.value
    if (current === null) {
      inFlight = null
      items.value = []
      nextCursor.value = null
      loaded.value = false
      loading.value = false
      error.value = null
      return
    }
    const request = new AbortController()
    inFlight = request

    if (reset) {
      items.value = []
      nextCursor.value = null
      loaded.value = false
    }
    loading.value = true
    error.value = null

    try {
      const page = await fetchItems(
        {
          sourceId: current.sourceId,
          q: current.q,
          label: current.label,
          bookmarked: current.bookmarked,
          cursor: nextCursor.value,
          size: pageSize,
        },
        request.signal,
      )
      // 취소됐는데 응답이 이미 와 있던 경우까지 확실히 버린다.
      if (request.signal.aborted) return

      // 서버는 같은 기사를 두 번 주지 않지만(keyset), 혹시 겹쳐도 화면 key(id)가 중복되지 않게 걸러 둔다.
      const seen = new Set(items.value.map((item) => item.id))
      items.value = [...items.value, ...page.items.filter((item) => !seen.has(item.id))]
      nextCursor.value = page.nextCursor
      loaded.value = true
    } catch (e) {
      if (request.signal.aborted) return
      error.value = e
    } finally {
      // 뒤에 보낸 요청이 이미 진행 중이면 그 요청의 로딩 상태를 건드리지 않는다.
      if (inFlight === request) {
        loading.value = false
        inFlight = null
      }
    }
  }

  const hasMore = computed(() => nextCursor.value !== null)

  /** 다음 페이지. 불러오는 중이거나 더 없으면 아무것도 하지 않는다 */
  function loadMore(): Promise<void> {
    if (loading.value || !hasMore.value) return Promise.resolve()
    return load(false)
  }

  /** 실패한 요청을 다시 보낸다. 첫 페이지가 실패했으면 첫 페이지, 아니면 실패한 다음 페이지 */
  function retry(): Promise<void> {
    return load(!loaded.value)
  }

  /** 목록을 비우고 첫 페이지부터 다시 불러온다 (새 기사 보기). "더 보기"로 받은 기사는 버린다 */
  function reload(): Promise<void> {
    return load(true)
  }

  /**
   * 받아 둔 기사의 즐겨찾기 값을 바꾼다 (서버가 받아들인 뒤에 부른다, `useBookmarks`).
   * 목록을 다시 받지 않아도 "더 보기"·새 기사 확인과 맞게 보이도록. 목록에 없으면 아무것도 하지 않는다
   */
  function setBookmarked(id: number, bookmarked: boolean): void {
    const item = items.value.find((i) => i.id === id)
    if (item) item.bookmarked = bookmarked
  }

  watch(
    filter,
    (now, before) => {
      if (before === undefined || !sameFilter(now, before)) void load(true)
    },
    { immediate: true },
  )
  // 이 상태를 쓰는 컴포넌트가 사라지면 진행 중인 요청도 취소한다.
  onScopeDispose(() => inFlight?.abort())

  return { items, loading, error, loaded, hasMore, loadMore, retry, reload, setBookmarked }
}
