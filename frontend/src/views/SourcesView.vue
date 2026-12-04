<script setup lang="ts">
import { computed } from 'vue'
import { describeError } from '@/api/client'
import { useSourceActions } from '@/composables/useSourceActions'
import { useSources } from '@/composables/useSources'
import SourceCard from '@/components/SourceCard.vue'

const { sources, loading, error, loaded, reload, replace } = useSources()
// 버튼 요청의 응답(바뀐 소스)으로 그 행만 바꾼다.
const actions = useSourceActions(replace)

function refresh(): void {
  actions.clearMessages()
  void reload()
}

// 기사 화면의 필터와 같은 순서(이름순)로 보여 준다.
const sortedSources = computed(() =>
  [...sources.value].sort((a, b) => a.name.localeCompare(b.name, 'ko')),
)
const errorMessage = computed(() => (error.value ? describeError(error.value) : null))
</script>

<template>
  <div class="toolbar">
    <h2>소스 관리</h2>
    <button type="button" :disabled="loading || actions.busy.value" @click="refresh">
      {{ loading ? '불러오는 중…' : '새로 고침' }}
    </button>
  </div>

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
