<script setup lang="ts">
import { computed } from 'vue'
import type { ItemResponse } from '@/api/types'
import { describeError } from '@/api/client'
import ItemCard from './ItemCard.vue'

const props = withDefaults(
  defineProps<{
    items: ItemResponse[]
    loading: boolean
    error: unknown
    loaded: boolean
    hasMore: boolean
    /** 검색 단어 (기사 카드에서 강조) */
    highlight?: readonly string[]
    /** 기사가 하나도 없을 때 문구. 검색 중이면 "맞는 기사가 없다"고 바꿔 보여 준다 */
    emptyMessage?: string
    /** 소스 id → 그 소스의 라벨. 기사 카드에 소스 이름과 함께 보여 준다 */
    labelsBySource?: ReadonlyMap<number, readonly string[]>
    /** 별 버튼에 보일 값 (`useBookmarks.isBookmarked`). 없으면 기사의 값 */
    isBookmarked?: (item: ItemResponse) => boolean
    /** 즐겨찾기를 바꾸지 못한 기사 (id → 안내) */
    bookmarkErrors?: ReadonlyMap<number, string>
  }>(),
  {
    highlight: () => [],
    emptyMessage: '아직 수집한 기사가 없습니다.',
    labelsBySource: () => new Map(),
    isBookmarked: (item: ItemResponse) => item.bookmarked,
    bookmarkErrors: () => new Map(),
  },
)

const emit = defineEmits<{
  loadMore: []
  retry: []
  toggleBookmark: [item: ItemResponse]
}>()

const errorMessage = computed(() => (props.error ? describeError(props.error) : null))
const isEmpty = computed(() => props.loaded && props.items.length === 0 && !props.error)
</script>

<template>
  <section class="item-list" :aria-busy="loading">
    <ItemCard
      v-for="item in items"
      :key="item.id"
      :item="item"
      :highlight="highlight"
      :labels="labelsBySource.get(item.source.id)"
      :bookmarked="isBookmarked(item)"
      :bookmark-error="bookmarkErrors.get(item.id) ?? null"
      @toggle-bookmark="emit('toggleBookmark', item)"
    />

    <!-- 상태 문구는 화면 낭독기가 바뀔 때마다 읽어 준다(aria-live). -->
    <div class="status" aria-live="polite">
      <div v-if="errorMessage" class="error" role="alert">
        <p>{{ errorMessage }}</p>
        <button type="button" :disabled="loading" @click="emit('retry')">다시 시도</button>
      </div>
      <p v-else-if="loading && items.length === 0">불러오는 중…</p>
      <p v-else-if="isEmpty">{{ emptyMessage }}</p>
      <button
        v-else-if="hasMore"
        type="button"
        class="more"
        :disabled="loading"
        @click="emit('loadMore')"
      >
        {{ loading ? '불러오는 중…' : '더 보기' }}
      </button>
      <p v-else-if="items.length > 0" class="end">마지막 기사입니다.</p>
    </div>
  </section>
</template>

<style scoped>
.status {
  padding: 1.25rem 0;
  text-align: center;
  color: var(--color-muted);
}

.status p {
  margin: 0 0 0.5rem;
}

.error {
  color: var(--color-error);
}

button {
  padding: 0.45rem 1.25rem;
  font: inherit;
  color: inherit;
  background: var(--color-surface);
  border: 1px solid var(--color-border);
  border-radius: 6px;
  cursor: pointer;
}

button:hover:not(:disabled) {
  border-color: var(--color-accent);
}

button:disabled {
  cursor: default;
  opacity: 0.6;
}
</style>
