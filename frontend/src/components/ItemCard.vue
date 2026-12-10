<script setup lang="ts">
import { computed } from 'vue'
import type { ItemResponse } from '@/api/types'
import { formatDateTime } from '@/utils/formatTime'
import { safeHttpUrl } from '@/utils/url'
import HighlightedText from './HighlightedText.vue'

const props = withDefaults(
  defineProps<{
    item: ItemResponse
    /** 검색 단어. 제목과 요약에서 맞은 부분을 <mark>로 표시한다 */
    highlight?: readonly string[]
    /** 이 기사를 가져온 소스의 라벨 (기사에는 라벨이 없고 소스를 따라간다) */
    labels?: readonly string[]
    /** 별 버튼에 보일 값. 누른 뒤 서버 응답 전에도 바로 바뀐다(`useBookmarks`). 없으면 기사의 값 */
    bookmarked?: boolean
    /** 즐겨찾기를 바꾸지 못했을 때 안내 */
    bookmarkError?: string | null
  }>(),
  { highlight: () => [], labels: () => [], bookmarked: undefined, bookmarkError: null },
)

const emit = defineEmits<{ toggleBookmark: [] }>()

const href = computed(() => safeHttpUrl(props.item.url))
const pressed = computed(() => props.bookmarked ?? props.item.bookmarked)
const displayTime = computed(() => formatDateTime(props.item.displayAt))
</script>

<!--
  서버에서 온 문자열은 모두 {{ }}로 출력한다(v-html 금지). 수집한 외부 글이라 <script> 등이 섞여 있어도 글자로만 보인다.
  검색어 강조(HighlightedText)도 HTML 문자열을 만들지 않고, 글을 조각으로 나눠 맞은 조각만 <mark>로 감싼다.
  원문 링크는 새 탭으로 열고 rel="noopener noreferrer": 열린 페이지가 window.opener로 이 화면을 조작하지 못하게 한다.
-->
<template>
  <article class="item-card">
    <div class="heading">
      <h3 class="title">
        <a v-if="href" :href="href" target="_blank" rel="noopener noreferrer">
          <HighlightedText :text="item.title" :words="highlight" />
        </a>
        <span v-else><HighlightedText :text="item.title" :words="highlight" /></span>
      </h3>
      <!--
        즐겨찾기는 토글 버튼(aria-pressed). 같은 버튼이 기사마다 있으므로 이름에 제목을 넣는다("○○ 즐겨찾기").
        눌린 상태는 색만이 아니라 모양(☆ → ★)도 바뀐다. 별 글자는 이름이 아니므로 화면 낭독기에서 숨긴다
      -->
      <button
        type="button"
        class="bookmark"
        :aria-pressed="pressed"
        :aria-label="`${item.title} 즐겨찾기`"
        :title="pressed ? '즐겨찾기에서 빼기' : '즐겨찾기에 넣기'"
        @click="emit('toggleBookmark')"
      >
        <span aria-hidden="true">{{ pressed ? '★' : '☆' }}</span>
      </button>
    </div>
    <p v-if="bookmarkError" class="bookmark-error" role="alert">{{ bookmarkError }}</p>
    <p class="meta">
      <span class="source">{{ item.source.name }}</span>
      <span v-if="labels.length > 0" class="labels">
        <span class="visually-hidden">라벨:</span>
        <span v-for="label in labels" :key="label" class="label-chip">{{ label }}</span>
      </span>
      <time :datetime="item.displayAt">{{ displayTime }}</time>
      <span
        v-if="item.publishedAt === null"
        class="badge"
        title="발행 시각이 없어 수집한 시각을 표시합니다"
        >수집</span
      >
      <span v-if="item.author" class="author">{{ item.author }}</span>
    </p>
    <p v-if="item.summary" class="summary">
      <HighlightedText :text="item.summary" :words="highlight" />
    </p>
  </article>
</template>

<style scoped>
.item-card {
  padding: 1rem 0;
  border-bottom: 1px solid var(--color-border);
}

.heading {
  display: flex;
  align-items: flex-start;
  gap: 0.5rem;
  margin: 0 0 0.35rem;
}

.title {
  flex: 1;
  min-width: 0;
  margin: 0;
  font-size: 1.05rem;
  font-weight: 600;
  line-height: 1.4;
  /* 한국어 단어 중간에서 줄이 바뀌지 않게 하고, 공백 없이 긴 문자열(URL 등)은 어디서든 끊는다. */
  word-break: keep-all;
  overflow-wrap: anywhere;
}

.title a {
  color: inherit;
  text-decoration: none;
}

.title a:hover,
.title a:focus-visible {
  color: var(--color-accent);
  text-decoration: underline;
}

.meta {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.25rem 0.75rem;
  margin: 0 0 0.35rem;
  color: var(--color-muted);
  font-size: 0.85rem;
}

.source {
  font-weight: 600;
}

.labels {
  display: inline-flex;
  flex-wrap: wrap;
  gap: 0.25rem;
}

.labels .label-chip {
  font-size: 0.75rem;
  color: var(--color-muted);
}

.badge {
  padding: 0 0.4rem;
  border: 1px solid var(--color-border);
  border-radius: 4px;
  font-size: 0.75rem;
}

/* 누르는 크기는 24px 이상(WCAG 2.2 AA "Target Size"). 제목 첫 줄과 높이를 맞춘다 */
.bookmark {
  flex-shrink: 0;
  min-width: 1.75rem;
  min-height: 1.75rem;
  padding: 0;
  font: inherit;
  font-size: 1.2rem;
  line-height: 1;
  color: var(--color-muted);
  background: none;
  border: 1px solid transparent;
  border-radius: 6px;
  cursor: pointer;
}

.bookmark:hover {
  border-color: var(--color-border);
}

.bookmark[aria-pressed='true'] {
  color: var(--color-accent);
}

.bookmark-error {
  margin: 0 0 0.35rem;
  color: var(--color-error);
  font-size: 0.85rem;
}

/* 요약은 길이 제한 없이 오므로 화면에서 3줄까지만 보여 준다. */
.summary {
  margin: 0;
  display: -webkit-box;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 3;
  line-clamp: 3;
  overflow: hidden;
  line-height: 1.55;
  overflow-wrap: anywhere;
}
</style>
