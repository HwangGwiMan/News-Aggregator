<script setup lang="ts">
import { computed } from 'vue'

const props = defineProps<{
  /** 고를 수 있는 라벨 이름 (서버가 이름순으로 준다) */
  labels: readonly string[]
  /** 라벨 목록을 불러오지 못했으면 true. 고른 라벨은 그대로 보여 준다 */
  unavailable?: boolean
  /** 주소의 라벨 조건을 쓸 수 없으면 true. 어느 버튼도 눌린 상태로 보이지 않게 한다 ("전체"도 아님) */
  invalid?: boolean
}>()

/** 고른 라벨. null이면 전체 */
const selected = defineModel<string | null>({ required: true })

// 주소(?label=없는라벨)로 고른 라벨이 목록에 없으면(지운 라벨, 목록을 아직 못 받음) 따로 보여 준다.
// 선택이 말없이 "전체"로 바뀌어 보이지 않게 (소스 필터의 "소스 #id"와 같은 이유)
const choices = computed(() =>
  selected.value !== null && !props.labels.includes(selected.value)
    ? [selected.value, ...props.labels]
    : props.labels,
)

/** 서버가 라벨 하나만 받으므로 하나만 고른다. 고른 칩을 다시 누르면 해제(= 전체) */
function toggle(label: string): void {
  selected.value = selected.value === label ? null : label
}
</script>

<!--
  칩은 토글 버튼(aria-pressed)이다. 라디오 버튼 묶음으로 만들지 않은 이유: 고른 칩을 다시 눌러 해제하는 동작이
  라디오와 맞지 않고, 화살표 키 대신 Tab으로 칩마다 옮겨 가는 편이 칩 줄의 생김새와 맞는다.
  라벨이 하나도 없고 고른 것도 없으면 아무것도 그리지 않는다 (아직 라벨을 쓰지 않는 사용자에게 빈 줄이 보이지 않게).
-->
<template>
  <div
    v-if="choices.length > 0 || unavailable"
    class="label-filter"
    role="group"
    aria-labelledby="label-filter-title"
  >
    <span id="label-filter-title">라벨</span>
    <button
      type="button"
      class="label-chip"
      :aria-pressed="!invalid && selected === null"
      @click="selected = null"
    >
      전체
    </button>
    <button
      v-for="label in choices"
      :key="label"
      type="button"
      class="label-chip"
      :aria-pressed="!invalid && selected === label"
      @click="toggle(label)"
    >
      {{ label }}
    </button>
    <span v-if="unavailable" class="hint" role="status">라벨 목록을 불러오지 못했습니다.</span>
  </div>
</template>

<style scoped>
.label-filter {
  display: flex;
  align-items: center;
  gap: 0.4rem;
  flex-wrap: wrap;
}

#label-filter-title {
  margin-right: 0.1rem;
}

button {
  font: inherit;
  font-size: 0.85rem;
  cursor: pointer;
  /* 라벨은 30자까지라 한 칩이 화면보다 넓을 수 있다 */
  max-width: 100%;
  overflow-wrap: anywhere;
}

button:hover {
  border-color: var(--color-accent);
}

/* 고른 칩은 색으로만 구분하지 않고 굵기도 바꾼다 (색을 구분하기 어려운 사용자) */
button[aria-pressed='true'] {
  color: var(--color-surface);
  background: var(--color-accent);
  border-color: var(--color-accent);
  font-weight: 600;
}

.hint {
  color: var(--color-muted);
  font-size: 0.875rem;
}
</style>
