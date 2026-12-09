<script setup lang="ts">
import { computed } from 'vue'
import type { SourceResponse } from '@/api/types'
import type { SourceRowState } from '@/composables/useSourceActions'
import { toDisplayUrl } from '@/utils/displayUrl'
import { formatDateTime } from '@/utils/formatTime'
import { formatInterval } from '@/utils/formatInterval'
import { HTML_SELECTOR_FIELDS } from '@/utils/htmlSelectors'
import { isFetchDue, sourceStatus, sourceStatusLabel } from '@/utils/sourceStatus'
import { safeHttpUrl } from '@/utils/url'

const props = withDefaults(
  defineProps<{
    source: SourceResponse
    /** 이 행의 동작 상태 (진행 중, 오류, 안내) */
    state?: SourceRowState
    /** 목록을 다시 받는 중이면 버튼을 막는다 (받아 온 목록이 방금 바꾼 행을 덮지 않게) */
    locked?: boolean
  }>(),
  { state: () => ({ busy: null, error: null, notice: null }), locked: false },
)

const emit = defineEmits<{ 'toggle-enabled': []; 'fetch-now': [] }>()

const status = computed(() => sourceStatus(props.source))
const statusLabel = computed(() => sourceStatusLabel(props.source))
const feedHref = computed(() => safeHttpUrl(props.source.url))
// 한글 도메인은 서버가 punycode로 주므로 보이는 글자만 한글로. 링크는 저장된 주소 그대로
const displayUrl = computed(() => toDisplayUrl(props.source.url))
// 계산 시점의 현재 시각으로 판단한다. 소스가 바뀔 때(응답, 새로 고침) 다시 계산된다.
const fetchDue = computed(() => isFetchDue(props.source))

const buttonsDisabled = computed(() => props.locked || props.state.busy !== null)
const toggleLabel = computed(() => {
  if (props.state.busy === 'toggle') return '처리 중…'
  return props.source.enabled ? '끄기' : '켜기'
})
const fetchNowLabel = computed(() => (props.state.busy === 'fetchNow' ? '요청 중…' : '지금 수집'))
const hintId = computed(() => `source-${props.source.id}-fetch-hint`)

/** HTML 소스의 선택자 중 설정된 것만 (null = 기본값 사용이라 보여 줄 것이 없음) */
const selectorRows = computed(() => {
  const html = props.source.html
  if (!html) return []
  return HTML_SELECTOR_FIELDS.flatMap(({ key, label }) => {
    const value = html[key]
    return value ? [{ key, label, value }] : []
  })
})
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

    <!-- 라벨을 누르면 그 라벨이 붙은 소스들의 기사 목록으로 간다 (소스 이름이 그 소스의 기사 목록 링크인 것과 같이) -->
    <ul v-if="source.labels.length > 0" class="labels" aria-label="라벨">
      <li v-for="label in source.labels" :key="label">
        <RouterLink
          class="label-chip"
          :to="{ name: 'items', query: { label } }"
          :aria-label="`${label} 라벨의 기사 보기`"
          >{{ label }}</RouterLink
        >
      </li>
    </ul>

    <dl>
      <dt>유형</dt>
      <dd>{{ source.type }}</dd>
      <dt>주소</dt>
      <dd class="url">
        <a v-if="feedHref" :href="feedHref" target="_blank" rel="noopener noreferrer">{{
          displayUrl
        }}</a>
        <template v-else>{{ displayUrl }}</template>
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
        <template v-if="!source.enabled">꺼져 있음</template>
        <template v-else-if="fetchDue">곧 수집 (1분 안)</template>
        <time v-else :datetime="source.nextFetchAt">{{ formatDateTime(source.nextFetchAt) }}</time>
      </dd>
    </dl>

    <!-- 선택자는 길고 자주 볼 일이 없어 접어 둔다. 고칠 때는 "수정" 화면에서 -->
    <details v-if="selectorRows.length > 0" class="selectors">
      <summary>선택자 설정</summary>
      <dl>
        <template v-for="row in selectorRows" :key="row.key">
          <dt>{{ row.label }}</dt>
          <dd>
            <code>{{ row.value }}</code>
          </dd>
        </template>
      </dl>
    </details>

    <p v-if="source.lastError" class="last-error">
      <span class="label">마지막 오류</span>
      {{ source.lastError }}
    </p>

    <!--
      같은 글자의 버튼이 행마다 있으므로 aria-label에 소스 이름을 넣는다.
      스크린 리더로 버튼만 훑어도 "경향 끄기"처럼 어느 소스의 버튼인지 알 수 있다.
    -->
    <div class="actions">
      <button
        type="button"
        :disabled="buttonsDisabled"
        :aria-label="`${source.name} ${toggleLabel}`"
        @click="emit('toggle-enabled')"
      >
        {{ toggleLabel }}
      </button>
      <button
        type="button"
        :disabled="buttonsDisabled || !source.enabled"
        :aria-label="`${source.name} ${fetchNowLabel}`"
        :aria-describedby="source.enabled ? undefined : hintId"
        @click="emit('fetch-now')"
      >
        {{ fetchNowLabel }}
      </button>
      <RouterLink
        class="edit"
        :to="{ name: 'source-edit', params: { id: String(source.id) } }"
        :aria-label="`${source.name} 수정`"
        >수정</RouterLink
      >
      <span v-if="!source.enabled" :id="hintId" class="hint">꺼진 소스는 수집하지 않습니다</span>
    </div>

    <!-- 결과 안내 영역은 늘 두고 내용만 바꾼다. 처음부터 있어야 스크린 리더가 바뀐 내용을 읽어 준다. -->
    <div class="result" aria-live="polite">
      <p v-if="state.error" class="error" role="alert">{{ state.error }}</p>
      <p v-else-if="state.notice" class="notice">{{ state.notice }}</p>
    </div>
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

.labels {
  display: flex;
  flex-wrap: wrap;
  gap: 0.35rem;
  margin: 0 0 0.6rem;
  padding: 0;
  list-style: none;
}

.labels a:hover,
.labels a:focus-visible {
  border-color: var(--color-accent);
}

.url {
  overflow-wrap: anywhere;
}

.url a {
  color: inherit;
}

.selectors {
  margin-top: 0.5rem;
  font-size: 0.85rem;
}

.selectors summary {
  cursor: pointer;
  color: var(--color-muted);
}

.selectors dl {
  margin-top: 0.4rem;
}

.selectors code {
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  overflow-wrap: anywhere;
}

.last-error {
  margin: 0.5rem 0 0;
  padding: 0.4rem 0.6rem;
  font-size: 0.85rem;
  color: var(--color-error);
  border-left: 3px solid var(--color-error);
  overflow-wrap: anywhere;
}

.actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.5rem;
  margin-top: 0.75rem;
}

.actions button {
  padding: 0.3rem 0.8rem;
  font: inherit;
  font-size: 0.875rem;
  color: inherit;
  background: var(--color-surface);
  border: 1px solid var(--color-border);
  border-radius: 6px;
  cursor: pointer;
}

.actions button:hover:not(:disabled) {
  border-color: var(--color-accent);
}

.actions button:disabled {
  cursor: default;
  opacity: 0.6;
}

.actions .edit {
  font-size: 0.875rem;
  color: var(--color-accent);
}

.hint {
  font-size: 0.8rem;
  color: var(--color-muted);
}

.result p {
  margin: 0.5rem 0 0;
  font-size: 0.85rem;
}

.result .error {
  color: var(--color-error);
}

.result .notice {
  color: var(--color-success);
}

.last-error .label {
  font-weight: 600;
  margin-right: 0.4rem;
}
</style>
