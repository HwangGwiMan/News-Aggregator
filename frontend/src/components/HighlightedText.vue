<script setup lang="ts">
import { computed } from 'vue'
import { highlightParts } from '@/utils/highlight'

const props = defineProps<{
  text: string
  /** 표시할 단어. 비었으면 글 그대로 */
  words: readonly string[]
}>()

const parts = computed(() => highlightParts(props.text, props.words))
</script>

<!--
  글을 조각으로 나눠 맞은 조각만 <mark>로 감싼다. 조각은 모두 {{ }}로 출력한다(v-html 금지).
  태그 사이에 공백이 끼지 않게 닫는 꺾쇠를 다음 줄에 붙여 쓴다.
-->
<template>
  <template v-for="(part, i) in parts" :key="i"
    ><mark v-if="part.match">{{ part.text }}</mark
    ><template v-else>{{ part.text }}</template></template
  >
</template>

<style scoped>
mark {
  padding: 0 0.1em;
  color: inherit;
  background: var(--color-mark);
  border-radius: 2px;
}
</style>
