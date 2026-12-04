<script setup lang="ts">
import { computed } from 'vue'
import type { SourceResponse } from '@/api/types'

const props = defineProps<{
  sources: SourceResponse[]
  /** 소스 목록을 불러오지 못했으면 true. "전체"만 고를 수 있다 */
  unavailable?: boolean
}>()

/** 고른 소스 id. null이면 전체 */
const selected = defineModel<number | null>({ required: true })

// 이름순. 꺼진 소스도 그동안 수집한 기사가 있으므로 목록에 남기고 "(꺼짐)"으로 구분한다.
const sortedSources = computed(() =>
  [...props.sources].sort((a, b) => a.name.localeCompare(b.name, 'ko')),
)

// 주소(?sourceId=99)로 고른 소스가 목록에 없으면(없는 id, 목록을 아직 못 받음) select가 빈칸으로 보이지 않게 따로 보여 준다.
const unknownSelected = computed(() =>
  selected.value !== null && !props.sources.some((s) => s.id === selected.value)
    ? selected.value
    : null,
)
</script>

<template>
  <div class="source-filter">
    <label for="source-filter">소스</label>
    <select id="source-filter" v-model="selected">
      <option :value="null">전체</option>
      <option v-if="unknownSelected !== null" :value="unknownSelected">
        소스 #{{ unknownSelected }}
      </option>
      <option v-for="source in sortedSources" :key="source.id" :value="source.id">
        {{ source.name }}{{ source.enabled ? '' : ' (꺼짐)' }}
      </option>
    </select>
    <span v-if="unavailable" class="hint" role="status">소스 목록을 불러오지 못했습니다.</span>
  </div>
</template>

<style scoped>
.source-filter {
  display: flex;
  align-items: center;
  gap: 0.5rem;
  flex-wrap: wrap;
}

select {
  min-width: 12rem;
  padding: 0.35rem 0.5rem;
  font: inherit;
  color: inherit;
  background: var(--color-surface);
  border: 1px solid var(--color-border);
  border-radius: 6px;
}

.hint {
  color: var(--color-muted);
  font-size: 0.875rem;
}
</style>
