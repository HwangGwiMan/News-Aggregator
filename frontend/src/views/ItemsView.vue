<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter, type LocationQuery } from 'vue-router'
import { useBookmarks } from '@/composables/useBookmarks'
import { useItems, type ItemFilter } from '@/composables/useItems'
import { useLabels } from '@/composables/useLabels'
import { useNewItemsCheck } from '@/composables/useNewItemsCheck'
import { useSources } from '@/composables/useSources'
import { emptyItemsMessage, readLabelQuery } from '@/utils/labels'
import { parseFlag, parsePositiveInt } from '@/utils/query'
import { normalizeSearchQuery, queryText, searchQueryError, searchWords } from '@/utils/searchQuery'
import BookmarkFilter from '@/components/BookmarkFilter.vue'
import ItemList from '@/components/ItemList.vue'
import LabelFilter from '@/components/LabelFilter.vue'
import SearchBox from '@/components/SearchBox.vue'
import SourceFilter from '@/components/SourceFilter.vue'

const route = useRoute()
const router = useRouter()

/**
 * 목록 조건(선택한 소스 ?sourceId=, 검색어 ?q=, 라벨 ?label=, 즐겨찾기만 ?bookmarked=true)은 주소가 기준이다. 새로 고치거나 링크를 공유해도 같은 목록이 보이고,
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

/** 주소의 라벨 조건. 서버가 400으로 거절할 값(31자 이상, 제어 문자)이면 error가 있고 요청하지 않는다 */
const labelQuery = computed(() => readLabelQuery(queryText(route.query.label)))
const labelInvalid = computed(() => labelQuery.value.error !== null)
const label = computed<string | null>({
  get: () => labelQuery.value.label,
  set: (value) => pushQuery({ label: value ?? undefined }),
})

/** "즐겨찾기만" (?bookmarked=true). 끄면 주소에서 지운다 */
const bookmarked = computed<boolean>({
  get: () => parseFlag(route.query.bookmarked),
  set: (on) => pushQuery({ bookmarked: on ? 'true' : undefined }),
})

/**
 * 주소를 정리한다. 뒤로 가기 기록은 남기지 않는다(replace).
 * - 잘못된 sourceId(?sourceId=abc)는 "전체"로 보고 지운다
 * - 검색어는 정리한 모양으로 바꾼다(?q=경제%20%20금리 → 경제 금리, 공백뿐이면 지움).
 *   한도를 넘은 검색어는 사용자가 고칠 수 있게 그대로 둔다
 * - 라벨도 서버와 같이 정리한다(?label=%20AI%20 → AI, 공백뿐이면 지움). 쓸 수 없는 라벨은 그대로 둔다
 * - 즐겨찾기는 "true"만 켜짐이고 그 밖의 값(?bookmarked=false, abc)은 지운다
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
  if (query.label !== undefined) {
    const { label: normalized, error } = readLabelQuery(queryText(query.label))
    if (error === null && normalized !== query.label) {
      if (normalized === null) delete cleaned.label
      else cleaned.label = normalized
      changed = true
    }
  }
  if (query.bookmarked !== undefined && !parseFlag(query.bookmarked)) {
    delete cleaned.bookmarked
    changed = true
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
  searchInvalid.value || labelInvalid.value
    ? null
    : {
        sourceId: sourceId.value,
        q: search.value,
        label: label.value,
        bookmarked: bookmarked.value,
      },
)
const { items, loading, error, loaded, hasMore, loadMore, retry, reload, setBookmarked } =
  useItems(filter)
// 별 버튼: 누르면 바로 바뀌고, 서버가 받아들이면 목록의 기사 값도 고친다
const bookmarks = useBookmarks(setBookmarked)
/**
 * 열어 둔 동안 새 기사가 들어왔는지 확인한다. 목록은 저절로 바꾸지 않는다(읽던 위치가 밀리지 않게).
 * "즐겨찾기만"에서는 확인하지 않는다: 그 목록에 새로 들어오는 기사는 내가 별을 누른 기사뿐이고,
 * 확인하면 오래된 기사에 별을 눌렀을 때 엉뚱하게 알림이 뜰 수 있다
 */
const newItemsFilter = computed(() => (filter.value?.bookmarked ? null : filter.value))
const { hasNew } = useNewItemsCheck(newItemsFilter, items, loaded)
const heading = ref<HTMLElement>()

/**
 * 새 기사 보기: 첫 페이지부터 다시 불러오고 맨 위로 올린다. 누른 버튼이 사라지므로 포커스는 목록 제목으로 옮긴다
 * (화면 낭독기가 목록 처음부터 읽게)
 */
function showNewItems(): void {
  void reload()
  window.scrollTo({ top: 0 })
  heading.value?.focus({ preventScroll: true })
}
// 소스 목록은 필터에만 쓴다. 불러오지 못해도 기사 목록은 그대로 볼 수 있다.
const { sources, error: sourcesError } = useSources()
// 라벨 목록도 필터에만 쓴다. 불러오지 못해도 주소의 라벨로 거른 목록은 그대로 볼 수 있다.
const { labels, error: labelsError } = useLabels()
const labelNames = computed(() => labels.value.map((l) => l.name))

/**
 * 기사 카드에 보여 줄 소스별 라벨. 기사 응답에는 라벨이 없어(소스를 따라감) 이미 불러온 소스 목록으로 잇는다.
 * 소스 목록을 못 불러오면 라벨 없이 보인다
 */
const labelsBySource = computed(
  () => new Map(sources.value.map((source) => [source.id, source.labels])),
)

const emptyMessage = computed(() =>
  emptyItemsMessage({
    search: search.value,
    label: label.value,
    sourceSelected: sourceId.value !== null,
    bookmarked: bookmarked.value,
  }),
)
</script>

<template>
  <!-- 보이는 제목은 없지만(상단 메뉴의 "기사"가 같은 뜻) 화면 낭독기의 제목 탐색과 화면 이동 포커스(App.vue)를 위해 둔다 -->
  <h2 ref="heading" class="visually-hidden" tabindex="-1">기사 목록</h2>
  <div class="toolbar">
    <SearchBox :query="rawQuery" @search="setSearch" />
    <SourceFilter v-model="sourceId" :sources="sources" :unavailable="sourcesError !== null" />
    <LabelFilter
      v-model="label"
      :labels="labelNames"
      :unavailable="labelsError !== null"
      :invalid="labelInvalid"
    />
    <BookmarkFilter v-model="bookmarked" />
  </div>
  <!-- 검색 중임을 알리는 영역. 화면 낭독기가 바뀐 검색어를 읽도록 영역은 늘 두고 내용만 바꾼다. -->
  <div class="search-status" :class="{ active: search }">
    <p aria-live="polite">{{ search ? `'${search}' 검색 결과` : '' }}</p>
    <button v-if="search" type="button" @click="setSearch(null)">검색 지우기</button>
  </div>
  <!-- 새 기사 안내. 화면 낭독기가 읽도록 영역은 늘 두고 글만 바꾼다. 버튼은 스크롤해도 보이게 위에 붙어 있다 -->
  <div class="new-items">
    <p class="visually-hidden" aria-live="polite">{{ hasNew ? '새 기사가 있습니다.' : '' }}</p>
    <button v-if="hasNew" type="button" @click="showNewItems">새 기사가 있습니다 · 보기</button>
  </div>
  <p v-if="searchInvalid" class="status">검색어를 고친 뒤 다시 검색해 주세요.</p>
  <div v-else-if="labelInvalid" class="status">
    <p>주소의 라벨 조건을 쓸 수 없습니다. {{ labelQuery.error }}</p>
    <button type="button" @click="label = null">라벨 조건 지우기</button>
  </div>
  <ItemList
    v-else
    :items="items"
    :loading="loading"
    :error="error"
    :loaded="loaded"
    :has-more="hasMore"
    :highlight="words"
    :empty-message="emptyMessage"
    :labels-by-source="labelsBySource"
    :is-bookmarked="bookmarks.isBookmarked"
    :bookmark-errors="bookmarks.errors"
    @load-more="loadMore"
    @retry="retry"
    @toggle-bookmark="bookmarks.toggle"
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

.new-items {
  position: sticky;
  top: 0.5rem;
  z-index: 1;
  display: flex;
  /* 높이 0인 줄에 붙여 두고 버튼만 목록 위에 띄운다(버튼이 생기고 사라질 때 목록이 밀리지 않게).
     위로 맞춰야 버튼이 줄 높이(0)로 줄어들지 않는다 */
  align-items: flex-start;
  justify-content: center;
  height: 0;
  overflow: visible;
}

.new-items button {
  margin-top: 0.5rem;
  padding: 0.35rem 1rem;
  font: inherit;
  font-size: 0.875rem;
  font-weight: 600;
  color: var(--color-accent);
  background: var(--color-surface);
  border: 1px solid var(--color-accent);
  border-radius: 999px;
  box-shadow: 0 2px 6px rgb(0 0 0 / 0.25);
  cursor: pointer;
}

.status {
  padding: 1.25rem 0;
  text-align: center;
  color: var(--color-muted);
  overflow-wrap: anywhere;
}

.status p {
  margin: 0 0 0.5rem;
}

.status button {
  padding: 0.3rem 0.9rem;
  font: inherit;
  color: inherit;
  background: var(--color-surface);
  border: 1px solid var(--color-border);
  border-radius: 6px;
  cursor: pointer;
}
</style>
