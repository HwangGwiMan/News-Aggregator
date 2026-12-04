<script setup lang="ts">
import { computed } from 'vue'
import type { SourceResponse } from '@/api/types'
import { formatDateTime } from '@/utils/formatTime'
import { formatInterval } from '@/utils/formatInterval'
import { sourceStatus, sourceStatusLabel } from '@/utils/sourceStatus'
import { safeHttpUrl } from '@/utils/url'

const props = defineProps<{ source: SourceResponse }>()

const status = computed(() => sourceStatus(props.source))
const statusLabel = computed(() => sourceStatusLabel(props.source))
const feedHref = computed(() => safeHttpUrl(props.source.url))
</script>

<!-- 서버에서 온 문자열(이름, URL, 오류 메시지)은 {{ }}로만 출력한다. -->
<template>
  <article class="source-card">
    <header>
      <h3>
        <RouterLink :to="{ name: 'items', query: { sourceId: String(source.id) } }">{{
          source.name
        }}</RouterLink>
      </h3>
      <span class="status" :class="status">{{ statusLabel }}</span>
    </header>

    <dl>
      <dt>유형</dt>
      <dd>{{ source.type }}</dd>
      <dt>주소</dt>
      <dd class="url">
        <a v-if="feedHref" :href="feedHref" target="_blank" rel="noopener noreferrer">{{
          source.url
        }}</a>
        <template v-else>{{ source.url }}</template>
      </dd>
      <dt>수집 주기</dt>
      <dd>{{ formatInterval(source.fetchIntervalMinutes) }}</dd>
      <dt>마지막 수집</dt>
      <dd>
        <time v-if="source.lastFetchedAt" :datetime="source.lastFetchedAt">{{
          formatDateTime(source.lastFetchedAt)
        }}</time>
        <template v-else>아직 없음</template>
      </dd>
      <dt>다음 수집</dt>
      <dd>
        <!-- 꺼진 소스는 수집하지 않으므로 예정 시각이 의미 없다. -->
        <time v-if="source.enabled" :datetime="source.nextFetchAt">{{
          formatDateTime(source.nextFetchAt)
        }}</time>
        <template v-else>꺼져 있음</template>
      </dd>
    </dl>

    <p v-if="source.lastError" class="last-error">
      <span class="label">마지막 오류</span>
      {{ source.lastError }}
    </p>
  </article>
</template>

<style scoped>
.source-card {
  padding: 1rem 0;
  border-bottom: 1px solid var(--color-border);
}

header {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.5rem 0.75rem;
  margin-bottom: 0.5rem;
}

h3 {
  margin: 0;
  font-size: 1.05rem;
  word-break: keep-all;
  overflow-wrap: anywhere;
}

h3 a {
  color: inherit;
  text-decoration: none;
}

h3 a:hover,
h3 a:focus-visible {
  color: var(--color-accent);
  text-decoration: underline;
}

.status {
  padding: 0 0.45rem;
  border: 1px solid var(--color-border);
  border-radius: 4px;
  font-size: 0.8rem;
}

.status.ok {
  color: var(--color-success);
  border-color: currentColor;
}

.status.failing {
  color: var(--color-error);
  border-color: currentColor;
}

.status.disabled,
.status.pending {
  color: var(--color-muted);
}

dl {
  display: grid;
  grid-template-columns: max-content 1fr;
  gap: 0.15rem 1rem;
  margin: 0;
  font-size: 0.875rem;
}

dt {
  color: var(--color-muted);
}

dd {
  margin: 0;
  min-width: 0;
}

.url {
  overflow-wrap: anywhere;
}

.url a {
  color: inherit;
}

.last-error {
  margin: 0.5rem 0 0;
  padding: 0.4rem 0.6rem;
  font-size: 0.85rem;
  color: var(--color-error);
  border-left: 3px solid var(--color-error);
  overflow-wrap: anywhere;
}

.last-error .label {
  font-weight: 600;
  margin-right: 0.4rem;
}
</style>
