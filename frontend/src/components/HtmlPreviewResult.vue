<script setup lang="ts">
import { computed } from 'vue'
import type { HtmlPreviewResponse } from '@/api/types'
import { toDisplayUrl } from '@/utils/displayUrl'
import { formatDateTime } from '@/utils/formatTime'
import { safeHttpUrl } from '@/utils/url'

/**
 * HTML 선택자 미리보기 결과(저장될 기사, 건너뛸 기사)를 보여 주기만 한다. 요청은 폼(SourceForm)이 한다.
 * 제목·요약·링크는 남의 페이지에서 꺼낸 글이므로 {{ }}로만 출력한다 (v-html 금지).
 */
const props = defineProps<{ result: HtmlPreviewResponse }>()

const emit = defineEmits<{ useFinalUrl: [] }>()

/** 맞은 요소가 한 페이지 한도를 넘으면 실제 수집은 앞의 maxItems개만 한다 */
const overLimit = computed(() => props.result.matchedCount > props.result.maxItems)
const moreArticles = computed(() => props.result.articleCount > props.result.articles.length)
const moreSkipped = computed(() => props.result.skippedCount > props.result.skipped.length)
/** 이동한 주소. 주소 칸과 같이 한글 도메인은 한글로 ("이 주소로 바꾸기"도 이 모양으로 넣는다) */
const finalUrl = computed(() =>
  props.result.finalUrl ? toDisplayUrl(props.result.finalUrl) : null,
)
</script>

<template>
  <div class="preview-result">
    <div v-if="finalUrl" class="note">
      <p>
        입력한 주소는 <span class="url">{{ finalUrl }}</span>(으)로 이동합니다. 아래 결과는 이동한
        주소에서 받은 페이지입니다.
      </p>
      <p>등록한 주소는 이동해도 바뀌지 않아, 수집할 때마다 한 번 더 요청하게 됩니다.</p>
      <button type="button" @click="emit('useFinalUrl')">이 주소로 바꾸기</button>
    </div>
    <p v-if="overLimit" class="note">
      맞은 요소가 {{ result.matchedCount }}개라 실제 수집은 앞의 {{ result.maxItems }}개만 합니다.
      기사 요소 선택자가 기사가 아닌 요소까지 고르지 않는지 확인하세요.
    </p>

    <section aria-labelledby="preview-articles-heading">
      <h3 id="preview-articles-heading">저장될 기사 {{ result.articleCount }}개</h3>
      <p v-if="result.articles.length === 0" class="empty">
        저장될 기사가 없습니다. 아래 건너뛰는 이유를 보고 링크·제목 선택자를 확인하세요.
      </p>
      <ol v-else class="articles">
        <li v-for="article in result.articles" :key="article.position">
          <span class="position">{{ article.position }}번째</span>
          <a
            v-if="safeHttpUrl(article.url)"
            class="title"
            :href="article.url"
            target="_blank"
            rel="noopener noreferrer"
            >{{ article.title }}</a
          >
          <span v-else class="title">{{ article.title }}</span>
          <span class="url">{{ article.url }}</span>
          <p v-if="article.summary" class="summary">{{ article.summary }}</p>
          <p class="time">
            <template v-if="article.publishedAt">
              <time :datetime="article.publishedAt">{{ formatDateTime(article.publishedAt) }}</time>
            </template>
            <template v-else>발행 시각 없음 (수집 시각으로 표시됩니다)</template>
          </p>
        </li>
      </ol>
      <p v-if="moreArticles" class="hint">앞의 {{ result.articles.length }}개만 보여 줍니다.</p>
    </section>

    <section v-if="result.skippedCount > 0" aria-labelledby="preview-skipped-heading">
      <h3 id="preview-skipped-heading">건너뛸 기사 {{ result.skippedCount }}개</h3>
      <ol class="skipped">
        <li v-for="item in result.skipped" :key="item.position">
          <span class="position">{{ item.position }}번째</span>
          <span class="reason">{{ item.reason }}</span>
          <span v-if="item.url" class="url">{{ item.url }}</span>
        </li>
      </ol>
      <p v-if="moreSkipped" class="hint">앞의 {{ result.skipped.length }}개만 보여 줍니다.</p>
    </section>
  </div>
</template>

<style scoped>
.preview-result {
  display: grid;
  gap: 1rem;
}

h3 {
  margin: 0 0 0.5rem;
  font-size: 0.95rem;
}

p {
  margin: 0;
}

ol {
  display: grid;
  gap: 0.6rem;
  margin: 0;
  padding: 0;
  list-style: none;
}

li {
  display: grid;
  gap: 0.15rem;
  padding: 0.5rem 0.6rem;
  border: 1px solid var(--color-border);
  border-radius: 6px;
}

.position {
  font-size: 0.75rem;
  color: var(--color-muted);
}

.title {
  font-weight: 600;
  word-break: keep-all;
  overflow-wrap: anywhere;
}

/* 링크 선택자가 맞는지 보려면 주소 전체가 보여야 한다 */
.url {
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 0.8rem;
  color: var(--color-muted);
  overflow-wrap: anywhere;
}

.summary {
  font-size: 0.85rem;
  display: -webkit-box;
  -webkit-line-clamp: 3;
  line-clamp: 3;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.time,
.hint,
.empty {
  font-size: 0.8rem;
  color: var(--color-muted);
}

.reason {
  font-size: 0.9rem;
}

.note {
  display: grid;
  gap: 0.35rem;
  justify-items: start;
  font-size: 0.85rem;
  padding: 0.4rem 0.6rem;
  border-left: 3px solid var(--color-accent);
  word-break: keep-all;
}

.note .url {
  word-break: normal;
}

button {
  padding: 0.3rem 0.9rem;
  font: inherit;
  color: inherit;
  background: var(--color-surface);
  border: 1px solid var(--color-border);
  border-radius: 6px;
  cursor: pointer;
}
</style>
