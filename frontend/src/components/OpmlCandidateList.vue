<script setup lang="ts">
import type { OpmlFeed } from '@/api/types'
import { toDisplayUrl } from '@/utils/displayUrl'
import { candidateName, isSelectable, type RegisterState } from '@/utils/opml'

/**
 * OPML 후보 목록과 고르기(체크박스). 요청은 화면(SourceImportView)이 한다.
 * 이름·주소·라벨은 남이 만든 파일에서 온 글이므로 {{ }}로만 출력한다 (v-html 금지).
 */
const props = defineProps<{
  feeds: readonly OpmlFeed[]
  /** 후보 주소별 등록 상태 (보내지 않은 후보는 없음) */
  states: ReadonlyMap<string, RegisterState>
  /** 등록 중에는 고르기를 막는다 */
  disabled: boolean
}>()

/** 고른 후보의 주소. 고를 수 없게 된 후보(등록됨)는 들어 있어도 고르지 않은 것으로 본다 */
const selected = defineModel<ReadonlySet<string>>('selected', { required: true })

const selectable = (feed: OpmlFeed) => isSelectable(feed, props.states.get(feed.url))
const checked = (feed: OpmlFeed) => selectable(feed) && selected.value.has(feed.url)

const stateOf = (feed: OpmlFeed) => props.states.get(feed.url)
/** 이번에 등록한 소스 id (등록하지 않았으면 null) */
function registeredIdOf(feed: OpmlFeed): number | null {
  const state = stateOf(feed)
  return state?.status === 'registered' ? state.sourceId : null
}
function failureOf(feed: OpmlFeed): string | null {
  const state = stateOf(feed)
  return state?.status === 'failed' ? state.message : null
}

function toggle(feed: OpmlFeed, on: boolean): void {
  const next = new Set(selected.value)
  if (on) next.add(feed.url)
  else next.delete(feed.url)
  selected.value = next
}
</script>

<template>
  <ul class="candidates">
    <li v-for="(feed, index) in feeds" :key="feed.url" :class="{ done: !selectable(feed) }">
      <div class="head">
        <input
          :id="`opml-feed-${index}`"
          type="checkbox"
          :checked="checked(feed)"
          :disabled="disabled || !selectable(feed)"
          @change="toggle(feed, ($event.target as HTMLInputElement).checked)"
        />
        <label :for="`opml-feed-${index}`" class="name">{{ candidateName(feed) }}</label>
      </div>
      <span class="url">{{ toDisplayUrl(feed.url) }}</span>
      <p v-if="feed.labels.length > 0" class="labels">
        <span class="visually-hidden">라벨:</span>
        <span v-for="label in feed.labels" :key="label" class="label-chip">{{ label }}</span>
      </p>
      <p v-if="feed.registeredSourceId !== null" class="state muted">
        이미 등록됨 ·
        <RouterLink
          :to="{ name: 'source-edit', params: { id: feed.registeredSourceId } }"
          :aria-label="`'${candidateName(feed)}' 등록된 소스 보기`"
          >등록된 소스 보기</RouterLink
        >
      </p>
      <p v-else-if="stateOf(feed)?.status === 'registering'" class="state muted">등록 중…</p>
      <p v-else-if="registeredIdOf(feed) !== null" class="state ok">
        ✓ 등록함 ·
        <RouterLink
          :to="{ name: 'source-edit', params: { id: registeredIdOf(feed)! } }"
          :aria-label="`'${candidateName(feed)}' 등록한 소스 보기`"
          >등록한 소스 보기</RouterLink
        >
      </p>
      <p v-else-if="failureOf(feed) !== null" class="state error">
        등록하지 못함: {{ failureOf(feed) }}
      </p>
    </li>
  </ul>
</template>

<style scoped>
.candidates {
  display: grid;
  gap: 0.5rem;
  margin: 0;
  padding: 0;
  list-style: none;
}

li {
  display: grid;
  gap: 0.2rem;
  padding: 0.5rem 0.6rem;
  border: 1px solid var(--color-border);
  border-radius: 6px;
}

.head {
  display: flex;
  align-items: center;
  gap: 0.5rem;
}

input[type='checkbox'] {
  width: 1.1rem;
  height: 1.1rem;
  margin: 0;
  flex-shrink: 0;
}

.name {
  font-weight: 600;
  word-break: keep-all;
  overflow-wrap: anywhere;
}

li.done .name {
  color: var(--color-muted);
}

.url {
  padding-left: 1.6rem;
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 0.8rem;
  color: var(--color-muted);
  overflow-wrap: anywhere;
}

.labels {
  display: flex;
  flex-wrap: wrap;
  gap: 0.3rem;
  margin: 0;
  padding-left: 1.6rem;
}

.state {
  margin: 0;
  padding-left: 1.6rem;
  font-size: 0.85rem;
}

.muted {
  color: var(--color-muted);
}

.ok {
  color: var(--color-success);
  font-weight: 600;
}

.error {
  color: var(--color-error);
}
</style>
