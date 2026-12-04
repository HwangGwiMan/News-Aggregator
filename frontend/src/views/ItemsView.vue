<script setup lang="ts">
import { computed, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useItems } from '@/composables/useItems'
import { useSources } from '@/composables/useSources'
import { parsePositiveInt } from '@/utils/query'
import ItemList from '@/components/ItemList.vue'
import SourceFilter from '@/components/SourceFilter.vue'

const route = useRoute()
const router = useRouter()

/**
 * 선택한 소스는 주소(?sourceId=)가 기준이다. 새로 고치거나 링크를 공유해도 같은 목록이 보이고,
 * 고를 때마다 주소가 바뀌므로(push) 브라우저 뒤로 가기로 이전 필터로 돌아갈 수 있다.
 */
const sourceId = computed<number | null>({
  get: () => parsePositiveInt(route.query.sourceId),
  set: (id) => {
    void router.push({ query: { ...route.query, sourceId: id === null ? undefined : String(id) } })
  },
})

// 주소에 잘못된 값(?sourceId=abc)이 있으면 "전체"로 보고, 주소에서도 지운다. 뒤로 가기 기록은 남기지 않는다(replace).
watch(
  () => route.query.sourceId,
  (raw) => {
    if (raw !== undefined && parsePositiveInt(raw) === null) {
      const query = { ...route.query }
      delete query.sourceId
      void router.replace({ query })
    }
  },
  { immediate: true },
)

const { items, loading, error, loaded, hasMore, loadMore, retry } = useItems(sourceId)
// 소스 목록은 필터에만 쓴다. 불러오지 못해도 기사 목록은 그대로 볼 수 있다.
const { sources, error: sourcesError } = useSources()
</script>

<template>
  <div class="toolbar">
    <SourceFilter v-model="sourceId" :sources="sources" :unavailable="sourcesError !== null" />
  </div>
  <ItemList
    :items="items"
    :loading="loading"
    :error="error"
    :loaded="loaded"
    :has-more="hasMore"
    @load-more="loadMore"
    @retry="retry"
  />
</template>

<style scoped>
.toolbar {
  padding: 0.75rem 0;
  border-bottom: 1px solid var(--color-border);
}
</style>
