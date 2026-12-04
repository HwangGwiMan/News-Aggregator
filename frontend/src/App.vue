<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { fetchSources } from '@/api/sources'
import type { SourceResponse } from '@/api/types'
import { useItems } from '@/composables/useItems'
import ItemList from '@/components/ItemList.vue'
import SourceFilter from '@/components/SourceFilter.vue'

const sourceId = ref<number | null>(null)
const { items, loading, error, loaded, hasMore, loadMore, retry } = useItems(sourceId)

// 소스 목록은 필터에만 쓴다. 불러오지 못해도 기사 목록("전체")은 그대로 볼 수 있게 한다.
const sources = ref<SourceResponse[]>([])
const sourcesUnavailable = ref(false)

onMounted(async () => {
  try {
    sources.value = await fetchSources()
  } catch {
    sourcesUnavailable.value = true
  }
})
</script>

<template>
  <header class="app-header">
    <h1>News Aggregator</h1>
    <SourceFilter v-model="sourceId" :sources="sources" :unavailable="sourcesUnavailable" />
  </header>
  <main>
    <ItemList
      :items="items"
      :loading="loading"
      :error="error"
      :loaded="loaded"
      :has-more="hasMore"
      @load-more="loadMore"
      @retry="retry"
    />
  </main>
</template>

<style scoped>
.app-header {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.75rem;
  padding: 1.25rem 0 0.75rem;
  border-bottom: 2px solid var(--color-border);
}

h1 {
  margin: 0;
  font-size: 1.4rem;
}
</style>
