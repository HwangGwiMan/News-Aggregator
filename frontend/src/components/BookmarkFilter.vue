<script setup lang="ts">
/** "즐겨찾기만" 켜짐. 기준은 주소(?bookmarked=true)이고 화면(ItemsView)이 바꾼다 */
const only = defineModel<boolean>({ required: true })
</script>

<!--
  켜고 끄는 조건 하나라 토글 버튼(aria-pressed)이다. 라벨 칩과 같은 모양(.label-chip)으로 필터 줄에 둔다.
  눌린 상태는 색과 함께 굵기·별 모양(☆ → ★)도 바꾼다. 별은 이름이 아니므로 화면 낭독기에서 숨긴다
-->
<template>
  <div class="bookmark-filter">
    <button type="button" class="label-chip" :aria-pressed="only" @click="only = !only">
      <span aria-hidden="true">{{ only ? '★' : '☆' }}</span> 즐겨찾기만
    </button>
  </div>
</template>

<style scoped>
button {
  font: inherit;
  font-size: 0.85rem;
  cursor: pointer;
}

button:hover {
  border-color: var(--color-accent);
}

/* 라벨 필터의 고른 칩과 같은 모양 */
button[aria-pressed='true'] {
  color: var(--color-surface);
  background: var(--color-accent);
  border-color: var(--color-accent);
  font-weight: 600;
}
</style>
