<script setup lang="ts">
import { computed, watch } from 'vue'
import { useRoute, useRouter, type LocationQuery } from 'vue-router'
import { useItems, type ItemFilter } from '@/composables/useItems'
import { useSources } from '@/composables/useSources'
import { parsePositiveInt } from '@/utils/query'
import { normalizeSearchQuery, queryText, searchQueryError, searchWords } from '@/utils/searchQuery'
import ItemList from '@/components/ItemList.vue'
import SearchBox from '@/components/SearchBox.vue'
import SourceFilter from '@/components/SourceFilter.vue'

const route = useRoute()
const router = useRouter()

/**
 * 목록 조건(선택한 소스 ?sourceId=, 검색어 ?q=)은 주소가 기준이다. 새로 고치거나 링크를 공유해도 같은 목록이 보이고,
 * 바꿀 때마다 주소가 바뀌므로(push) 브라우저 뒤로 가기로 이전 조건으로 돌아갈 수 있다.
 * 다른 쿼리 값은 건드리지 않고 그대로 둔다.
 */
function pushQuery(changes: Record<string, string | undefined>): void {
  void router.push({ query: { ...route.query, ...changes } })
}

const sourceId = computed<number | null>({
  get: () => parsePositiveInt(route.query.sourceId),
  set: (id) => pushQuery({ sourceId: id === null ? undefined : String(id) }),
})

/** 주소에 적힌 검색어 그대로 (입력 칸에 보여 줄 값) */
const rawQuery = computed(() => queryText(route.query.q))
/** 서버 한도를 넘은 검색어면 요청하지 않는다. 보내 봐야 400이고 "다시 시도"해도 계속 실패하기 때문 */
const searchInvalid = computed(() => searchQueryError(rawQuery.value) !== null)
/** 실제로 검색하는 검색어. 없거나 공백뿐이면 null */
const search = computed(() => (searchInvalid.value ? null : normalizeSearchQuery(rawQuery.value)))
const words = computed(() => (search.value ? searchWords(search.value) : []))

function setSearch(query: string | null): void {
  pushQuery({ q: query ?? undefined })
}

/**
 * 주소를 정리한다. 뒤로 가기 기록은 남기지 않는다(replace).
 * - 잘못된 sourceId(?sourceId=abc)는 "전체"로 보고 지운다
 * - 검색어는 정리한 모양으로 바꾼다(?q=경제%20%20금리 → 경제 금리, 공백뿐이면 지움).
 *   한도를 넘은 검색어는 사용자가 고칠 수 있게 그대로 둔다
 * 한 번에 고친다: 따로 replace하면 둘 다 같은 옛 주소에서 시작해 한쪽 수정이 덮인다.
 */
function cleanQuery(query: LocationQuery): LocationQuery | null {
  const cleaned = { ...query }
  let changed = false
  if (query.sourceId !== undefined && parsePositiveInt(query.sourceId) === null) {
    delete cleaned.sourceId
    changed = true
  }
  if (query.q !== undefined) {
    const text = queryText(query.q)
    const normalized = normalizeSearchQuery(text)
    if (searchQueryError(text) === null && normalized !== query.q) {
      if (normalized === null) delete cleaned.q
      else cleaned.q = normalized
      changed = true
    }
  }
  return changed ? cleaned : null
}

watch(
  () => route.query,
  (query) => {
    const cleaned = cleanQuery(query)
    if (cleaned) void router.replace({ query: cleaned })
  },
  { immediate: true },
)

const filter = computed<ItemFilter | null>(() =>
  searchInvalid.value ? null : { sourceId: sourceId.value, q: search.value },
)
const { items, loading, error, loaded, hasMore, loadMore, retry } = useItems(filter)
// 소스 목록은 필터에만 쓴다. 불러오지 못해도 기사 목록은 그대로 볼 수 있다.
const { sources, error: sourcesError } = useSources()

const emptyMessage = computed(() => {
  if (!search.value) return undefined
  const where = sourceId.value === null ? '' : '선택한 소스에서 '
  return `${where}'${search.value}'에 맞는 기사가 없습니다.`
})
</script>

<template>
  <div class="toolbar">
    <SearchBox :query="rawQuery" @search="setSearch" />
    <SourceFilter v-model="sourceId" :sources="sources" :unavailable="sourcesError !== null" />
  </div>
  <!-- 검색 중임을 알리는 영역. 화면 낭독기가 바뀐 검색어를 읽도록 영역은 늘 두고 내용만 바꾼다. -->
  <div class="search-status" :class="{ active: search }">
    <p aria-live="polite">{{ search ? `'${search}' 검색 결과` : '' }}</p>
    <button v-if="search" type="button" @click="setSearch(null)">검색 지우기</button>
  </div>
  <p v-if="searchInvalid" class="status">검색어를 고친 뒤 다시 검색해 주세요.</p>
  <ItemList
    v-else
    :items="items"
    :loading="loading"
    :error="error"
    :loaded="loaded"
    :has-more="hasMore"
    :highlight="words"
    :empty-message="emptyMessage"
    @load-more="loadMore"
    @retry="retry"
  />
</template>

<style scoped>
.toolbar {
  display: flex;
  flex-direction: column;
  gap: 0.6rem;
  padding: 0.75rem 0;
  border-bottom: 1px solid var(--color-border);
}

.search-status {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.75rem;
}

.search-status.active {
  padding: 0.6rem 0;
  border-bottom: 1px solid var(--color-border);
}

.search-status p {
  margin: 0;
  font-weight: 600;
  overflow-wrap: anywhere;
}

.search-status button {
  flex-shrink: 0;
  padding: 0.2rem 0.7rem;
  font: inherit;
  font-size: 0.875rem;
  color: inherit;
  background: var(--color-surface);
  border: 1px solid var(--color-border);
  border-radius: 6px;
  cursor: pointer;
}

.status {
  padding: 1.25rem 0;
  text-align: center;
  color: var(--color-muted);
}
</style>
