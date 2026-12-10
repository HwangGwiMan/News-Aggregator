<script setup lang="ts">
import { computed } from 'vue'
import type { DiscoveredFeed, FeedDiscoveryResponse } from '@/api/types'
import { toDisplayUrl } from '@/utils/displayUrl'
import { feedLabel, feedTypeLabel } from '@/utils/feedDiscovery'

/**
 * 피드 찾기 결과(후보 목록)를 보여 주기만 한다. 요청과 칸 채우기는 폼(SourceForm)이 한다.
 * 제목·주소는 남의 페이지에서 꺼낸 글이므로 {{ }}로만 출력한다 (v-html 금지).
 */
const props = defineProps<{
  result: FeedDiscoveryResponse
  /** 이 결과를 찾은 주소. 후보를 고르면 주소 칸이 바뀌므로 따로 받는다 */
  searchedUrl: string
  /** 지금 주소 칸의 값 (앞뒤 공백 제거). 같은 후보에 "주소 칸에 넣음"을 붙인다 */
  currentUrl: string
}>()

const emit = defineEmits<{ pick: [feed: DiscoveredFeed] }>()

/** 주소는 다른 소스 주소처럼 한글 도메인을 한글로 보여 준다. 주소 칸에 넣는 값도 이 모양이다 */
const searched = computed(() => toDisplayUrl(props.searchedUrl))
const finalUrl = computed(() =>
  props.result.finalUrl ? toDisplayUrl(props.result.finalUrl) : null,
)
const inField = (feed: DiscoveredFeed) => toDisplayUrl(feed.url) === props.currentUrl
</script>

<!--
  고르기는 후보마다 버튼이다. 라디오 묶음으로 만들지 않는 이유: 화살표 키로 옮기기만 해도 고른 것이 되어
  주소·이름 칸이 계속 바뀐다. 이미 등록된 후보는 등록하면 409라 버튼 대신 그 소스로 가는 링크를 둔다.
-->
<template>
  <section class="discovery-result" aria-labelledby="feed-discovery-heading">
    <h3 id="feed-discovery-heading">
      <span class="url">{{ searched }}</span>에서 찾은 피드
      <span v-if="finalUrl" class="moved"
        >(<span class="url">{{ finalUrl }}</span
        >(으)로 이동한 페이지)</span
      >
    </h3>
    <ul v-if="result.feeds.length > 0">
      <li v-for="feed in result.feeds" :key="feed.url">
        <div class="head">
          <span class="title">{{ feedLabel(feed) }}</span>
          <span class="type">{{ feedTypeLabel(feed.type) }}</span>
        </div>
        <span class="url">{{ toDisplayUrl(feed.url) }}</span>
        <div class="pick">
          <template v-if="feed.registeredSourceId !== null">
            <span class="registered">이미 등록됨</span>
            <RouterLink
              :to="{ name: 'source-edit', params: { id: feed.registeredSourceId } }"
              :aria-label="`'${feedLabel(feed)}' 등록된 소스 보기`"
              >등록된 소스 보기</RouterLink
            >
          </template>
          <template v-else>
            <button
              type="button"
              :aria-label="`'${feedLabel(feed)}' 피드 쓰기`"
              @click="emit('pick', feed)"
            >
              이 피드 쓰기
            </button>
            <span v-if="inField(feed)" class="chosen">✓ 주소 칸에 넣음</span>
          </template>
        </div>
      </li>
    </ul>
  </section>
</template>

<style scoped>
.discovery-result {
  display: grid;
  gap: 0.5rem;
}

h3 {
  margin: 0;
  font-size: 0.95rem;
  font-weight: 600;
  overflow-wrap: anywhere;
}

.moved {
  font-weight: 400;
  font-size: 0.85rem;
  color: var(--color-muted);
}

ul {
  display: grid;
  gap: 0.6rem;
  margin: 0;
  padding: 0;
  list-style: none;
}

li {
  display: grid;
  gap: 0.25rem;
  padding: 0.5rem 0.6rem;
  border: 1px solid var(--color-border);
  border-radius: 6px;
}

.head {
  display: flex;
  align-items: baseline;
  gap: 0.5rem;
}

.title {
  font-weight: 600;
  word-break: keep-all;
  overflow-wrap: anywhere;
}

.type {
  flex-shrink: 0;
  font-size: 0.75rem;
  color: var(--color-muted);
  padding: 0 0.35rem;
  border: 1px solid var(--color-border);
  border-radius: 4px;
}

.url {
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 0.8rem;
  color: var(--color-muted);
  overflow-wrap: anywhere;
}

h3 .url {
  font-size: 0.85rem;
  color: inherit;
}

.pick {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.5rem;
  font-size: 0.85rem;
}

/* 폼의 버튼과 같은 모양, 후보 카드 안이라 조금 작게 */
button {
  padding: 0.3rem 0.9rem;
  font: inherit;
  color: inherit;
  background: var(--color-surface);
  border: 1px solid var(--color-border);
  border-radius: 6px;
  cursor: pointer;
}

.registered {
  color: var(--color-muted);
}

.chosen {
  color: var(--color-accent);
  font-weight: 600;
}
</style>
