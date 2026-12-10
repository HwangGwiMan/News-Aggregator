<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue'
import type { OpmlFeed } from '@/api/types'
import OpmlCandidateList from '@/components/OpmlCandidateList.vue'
import { useBulkRegister } from '@/composables/useBulkRegister'
import { useOpmlImport } from '@/composables/useOpmlImport'
import { importSummary, isSelectable } from '@/utils/opml'

/**
 * OPML 가져오기 (#104): 파일을 고르면 서버가 후보를 읽어 주고(저장하지 않음), 고른 후보만
 * 등록 API로 하나씩 등록한다. 등록 규칙(검증, 409, 라벨)은 등록 API 하나에서만 정해진다.
 */
const importer = useOpmlImport()
const { loading: reading, result, failure } = importer
const bulk = useBulkRegister()
const { states, running, progress, summary } = bulk

const feeds = computed<readonly OpmlFeed[]>(() => result.value?.feeds ?? [])
const skipped = computed(() => result.value?.skipped ?? [])

/**
 * 고른 후보의 주소. 새 결과가 오면 모두 고른다. 고를 수 없는 후보(이미 등록됨, 이번에 등록함)는 들어 있어도
 * 고르지 않은 것으로 센다(selectedFeeds) — 등록한 뒤 묶음에서 빼지 않아도 되게
 */
const selected = ref<ReadonlySet<string>>(new Set())
watch(result, (value) => {
  selected.value = new Set((value?.feeds ?? []).map((f) => f.url))
})
const selectable = computed(() =>
  feeds.value.filter((f) => isSelectable(f, states.value.get(f.url))),
)
const selectedFeeds = computed(() => selectable.value.filter((f) => selected.value.has(f.url)))

const readStatus = computed(() => {
  if (reading.value) return '파일을 읽는 중…'
  return result.value ? importSummary(result.value) : ''
})

function onFile(event: Event): void {
  const file = (event.target as HTMLInputElement).files?.[0]
  if (!file) return
  bulk.reset()
  void importer.read(file)
}

function selectAll(on: boolean): void {
  selected.value = new Set(on ? feeds.value.map((f) => f.url) : [])
}

const progressEl = ref<HTMLElement>()
const summaryEl = ref<HTMLElement>()
const stopping = ref(false)

async function onRegister(): Promise<void> {
  const targets = selectedFeeds.value
  if (targets.length === 0) return
  stopping.value = false
  const done = bulk.run(targets)
  // 누른 버튼이 진행 표시로 바뀌므로 그리로 포커스를 옮긴다 (문서 맨 앞으로 돌아가지 않게)
  await nextTick()
  progressEl.value?.focus()
  await done
  // 끝나면 진행 표시가 사라지므로 결과 요약으로. 화면을 떠났으면 요소가 없다
  await nextTick()
  summaryEl.value?.focus()
}

function onStop(): void {
  stopping.value = true
  bulk.stop()
}
</script>

<template>
  <div class="toolbar">
    <h2 tabindex="-1">OPML 가져오기</h2>
    <RouterLink :to="{ name: 'sources' }">소스 목록으로</RouterLink>
  </div>

  <div class="import">
    <p class="intro">
      다른 피드 리더에서 내보낸 구독 목록(OPML 파일)으로 RSS 소스를 한꺼번에 등록합니다. 파일을
      고르면 후보를 보여 주고, 등록은 고른 것만 합니다.
    </p>

    <div class="field">
      <label for="opml-file">OPML 파일</label>
      <input
        id="opml-file"
        type="file"
        accept=".opml,.xml,text/x-opml,text/xml,application/xml"
        aria-describedby="opml-file-hint"
        :disabled="running"
        @change="onFile"
      />
      <p id="opml-file-hint" class="hint">
        최대 1MB. 폴더는 라벨로 가져옵니다. 고르기만 해서는 등록되지 않습니다.
      </p>
    </div>

    <!-- 안내 영역은 늘 두고 내용만 바꾼다 -->
    <p class="read-status" aria-live="polite">{{ readStatus }}</p>
    <div v-if="failure" class="form-error" role="alert">
      <p>{{ failure.title }}</p>
      <p v-if="failure.detail" class="detail">{{ failure.detail }}</p>
    </div>

    <section v-if="feeds.length > 0" class="candidates" aria-labelledby="opml-candidates-heading">
      <div class="list-head">
        <h3 id="opml-candidates-heading">후보 {{ feeds.length }}개</h3>
        <span class="count">{{ selectedFeeds.length }}개 고름</span>
        <button type="button" :disabled="running" @click="selectAll(true)">모두 고르기</button>
        <button type="button" :disabled="running" @click="selectAll(false)">모두 해제</button>
      </div>
      <OpmlCandidateList
        v-model:selected="selected"
        :feeds="feeds"
        :states="states"
        :disabled="running"
      />

      <div class="register">
        <p class="hint">
          등록한 소스는 바로 수집 대상이 됩니다. 한꺼번에 많이 등록하면 첫 수집까지 몇 분 걸릴 수
          있습니다.
        </p>
        <div
          v-if="running"
          ref="progressEl"
          class="progress"
          tabindex="-1"
          role="group"
          aria-labelledby="opml-progress-label"
        >
          <label id="opml-progress-label" for="opml-progress"
            >등록 중 {{ progress.done }} / {{ progress.total }}</label
          >
          <progress id="opml-progress" :max="progress.total" :value="progress.done" />
          <button type="button" :disabled="stopping" @click="onStop">
            {{ stopping ? '멈추는 중…' : '중지' }}
          </button>
        </div>
        <button
          v-else
          type="button"
          class="primary"
          :disabled="selectedFeeds.length === 0"
          @click="onRegister"
        >
          {{ selectedFeeds.length }}개 등록
        </button>
        <p v-if="summary" ref="summaryEl" class="summary" role="status" tabindex="-1">
          {{ summary }}
        </p>
      </div>
    </section>

    <details v-if="skipped.length > 0" class="skipped">
      <summary>건너뛴 항목 {{ skipped.length }}개</summary>
      <ul>
        <li v-for="(item, index) in skipped" :key="index">
          <span class="name">{{ item.title ?? '(이름 없음)' }}</span>
          <span class="url">{{ item.xmlUrl === '' ? '(주소 없음)' : item.xmlUrl }}</span>
          <span class="reason">{{ item.reason }}</span>
        </li>
      </ul>
    </details>
  </div>
</template>

<style scoped>
.toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.75rem;
  padding: 0.75rem 0;
  border-bottom: 1px solid var(--color-border);
}

h2 {
  margin: 0;
  font-size: 1.1rem;
}

.toolbar a {
  font-size: 0.9rem;
  color: var(--color-muted);
}

.import {
  display: grid;
  gap: 1rem;
  max-width: 36rem;
  padding: 1rem 0;
}

p {
  margin: 0;
}

.intro {
  word-break: keep-all;
}

.field {
  display: grid;
  gap: 0.35rem;
}

label {
  font-weight: 600;
}

.hint {
  font-size: 0.8rem;
  color: var(--color-muted);
  word-break: keep-all;
}

.read-status:empty {
  display: none;
}

.form-error {
  padding: 0.5rem 0.75rem;
  color: var(--color-error);
  border: 1px solid var(--color-error);
  border-radius: 6px;
  overflow-wrap: anywhere;
}

.form-error .detail {
  margin-top: 0.25rem;
  font-size: 0.85rem;
}

.candidates {
  display: grid;
  gap: 0.75rem;
}

.list-head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.5rem 0.75rem;
}

h3 {
  margin: 0;
  font-size: 1rem;
}

.count {
  margin-right: auto;
  font-size: 0.9rem;
  color: var(--color-muted);
}

.register {
  display: grid;
  gap: 0.6rem;
  justify-items: start;
  padding-top: 0.25rem;
}

.progress {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.5rem 0.75rem;
}

.progress label {
  font-weight: 400;
}

.summary {
  padding: 0.5rem 0.75rem;
  color: var(--color-success);
  border: 1px solid currentColor;
  border-radius: 6px;
}

.skipped summary {
  cursor: pointer;
}

.skipped ul {
  display: grid;
  gap: 0.5rem;
  margin: 0.5rem 0 0;
  padding: 0;
  list-style: none;
}

.skipped li {
  display: grid;
  gap: 0.15rem;
  padding: 0.4rem 0.6rem;
  border-left: 3px solid var(--color-border);
}

.skipped .name {
  font-weight: 600;
}

.url {
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 0.8rem;
  color: var(--color-muted);
  overflow-wrap: anywhere;
}

.reason {
  font-size: 0.85rem;
  color: var(--color-muted);
}

button {
  padding: 0.4rem 1rem;
  font: inherit;
  color: inherit;
  background: var(--color-surface);
  border: 1px solid var(--color-border);
  border-radius: 6px;
  cursor: pointer;
}

button.primary {
  color: #fff;
  background: var(--color-accent);
  border-color: var(--color-accent);
}

button:disabled {
  cursor: default;
  opacity: 0.6;
}
</style>
