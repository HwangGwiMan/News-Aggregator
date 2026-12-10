<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { takeFlash } from '@/composables/flash'
import { describeError } from '@/api/client'
import { useCollectionWatch } from '@/composables/useCollectionWatch'
import { useSourceActions } from '@/composables/useSourceActions'
import { useSources } from '@/composables/useSources'
import { useOpmlExport } from '@/composables/useOpmlExport'
import { exportMessage } from '@/utils/opml'
import SourceCard from '@/components/SourceCard.vue'

const { sources, loading, error, loaded, reload, replace, replaceAll } = useSources()
// 버튼 요청의 응답(바뀐 소스)으로 그 행만 바꾼다. 그 소스의 수집 결과를 기다리고 있었으면 한도를 다시 센다
const actions = useSourceActions((updated) => {
  replace(updated)
  collection.restart(updated.id)
})

// 지금 수집·등록·수정 뒤 수집 결과가 나올 때까지 목록을 조용히 다시 받는다.
// 행 버튼이 처리 중이거나 직접 새로 고치는 중에는 멈춘다(늦게 온 목록이 방금 바꾼 행을 덮지 않게)
const collection = useCollectionWatch({
  sources,
  loaded,
  paused: computed(() => loading.value || actions.busy.value),
  apply: replaceAll,
  onCollected: (source, ok) =>
    actions.notify(source.id, ok ? '수집했습니다.' : '수집하지 못했습니다.'),
})

// 등록/수정 화면에서 저장하고 넘어왔으면 그 결과 안내를 한 번 보여 준다.
const flash = takeFlash()
const flashEl = ref<HTMLElement>()
// 화면이 바뀌어도 포커스는 그대로라서, 안내로 옮겨 화면 낭독기가 결과를 읽게 한다.
onMounted(() => flashEl.value?.focus())

function refresh(): void {
  actions.clearMessages()
  collection.restart()
  void reload()
}

// 기사 화면의 필터와 같은 순서(이름순)로 보여 준다.
const sortedSources = computed(() =>
  [...sources.value].sort((a, b) => a.name.localeCompare(b.name, 'ko')),
)
// OPML 내보내기 (RSS 소스만, 꺼진 소스 포함). 안내에 빠진 HTML 소스 수를 넣는다
const opmlExport = useOpmlExport()
const exportStatus = computed(() => {
  const name = opmlExport.savedAs.value
  if (opmlExport.loading.value) return 'OPML 파일을 받는 중…'
  if (name === null) return ''
  return exportMessage(name, sources.value.filter((s) => s.type === 'HTML').length)
})

const errorMessage = computed(() => (error.value ? describeError(error.value) : null))
</script>

<template>
  <div class="toolbar">
    <h2 tabindex="-1">소스 관리</h2>
    <div class="toolbar-actions">
      <RouterLink :to="{ name: 'source-new' }" class="add">소스 추가</RouterLink>
      <RouterLink :to="{ name: 'source-import' }" class="add">OPML 가져오기</RouterLink>
      <button type="button" :disabled="opmlExport.loading.value" @click="opmlExport.download()">
        {{ opmlExport.loading.value ? '내보내는 중…' : 'OPML 내보내기' }}
      </button>
      <button
        type="button"
        class="refresh"
        :disabled="loading || actions.busy.value"
        @click="refresh"
      >
        {{ loading ? '불러오는 중…' : '새로 고침' }}
      </button>
    </div>
  </div>
  <!-- 내보내기 결과. 안내 영역은 늘 두고 내용만 바꾼다 -->
  <p class="export-status" aria-live="polite">{{ exportStatus }}</p>
  <p v-if="opmlExport.error.value" class="export-error" role="alert">
    OPML 파일을 내보내지 못했습니다. {{ opmlExport.error.value }}
  </p>
  <p v-if="flash" ref="flashEl" class="flash" role="status" tabindex="-1">{{ flash }}</p>

  <section :aria-busy="loading">
    <SourceCard
      v-for="source in sortedSources"
      :key="source.id"
      :source="source"
      :state="actions.stateOf(source.id)"
      :locked="loading"
      @toggle-enabled="actions.toggleEnabled(source)"
      @fetch-now="actions.fetchNow(source)"
    />

    <div class="status" aria-live="polite">
      <div v-if="errorMessage" class="error" role="alert">
        <p>{{ errorMessage }}</p>
        <button type="button" :disabled="loading" @click="refresh">다시 시도</button>
      </div>
      <p v-else-if="loading && !loaded">불러오는 중…</p>
      <p v-else-if="loaded && sources.length === 0">등록된 소스가 없습니다.</p>
    </div>
  </section>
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

.toolbar-actions {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  align-items: center;
  gap: 0.5rem 1rem;
}

.export-status {
  margin: 0.5rem 0 0;
  font-size: 0.85rem;
  color: var(--color-muted);
}

.export-status:empty {
  display: none;
}

.export-error {
  margin: 0.5rem 0 0;
  padding: 0.5rem 0.75rem;
  color: var(--color-error);
  border: 1px solid currentColor;
  border-radius: 6px;
}

.add {
  color: var(--color-accent);
}

.flash {
  margin: 0.75rem 0 0;
  padding: 0.5rem 0.75rem;
  color: var(--color-success);
  border: 1px solid currentColor;
  border-radius: 6px;
}

h2 {
  margin: 0;
  font-size: 1.1rem;
}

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
  padding: 0.4rem 1rem;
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
