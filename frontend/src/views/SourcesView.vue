<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { takeFlash } from '@/composables/flash'
import { describeError } from '@/api/client'
import { useCollectionWatch } from '@/composables/useCollectionWatch'
import { useSourceActions } from '@/composables/useSourceActions'
import { useSources } from '@/composables/useSources'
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
const errorMessage = computed(() => (error.value ? describeError(error.value) : null))
</script>

<template>
  <div class="toolbar">
    <h2 tabindex="-1">소스 관리</h2>
    <div class="toolbar-actions">
      <RouterLink :to="{ name: 'source-new' }" class="add">소스 추가</RouterLink>
      <button type="button" :disabled="loading || actions.busy.value" @click="refresh">
        {{ loading ? '불러오는 중…' : '새로 고침' }}
      </button>
    </div>
  </div>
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
  align-items: center;
  gap: 1rem;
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
