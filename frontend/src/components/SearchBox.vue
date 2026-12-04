<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { normalizeSearchQuery, searchQueryError } from '@/utils/searchQuery'

const props = defineProps<{
  /** 지금 적용된 검색어(주소의 ?q=). 뒤로 가기 등으로 바뀌면 입력 칸도 따라간다 */
  query: string
}>()

const emit = defineEmits<{
  /** 정리한 검색어. 비웠으면 null(= 검색 지우기) */
  search: [query: string | null]
}>()

const text = ref(props.query)
watch(
  () => props.query,
  (query) => {
    text.value = query
  },
)

/**
 * 서버 한도(5단어, 100자)를 넘으면 보내기 전에 알린다. 글자 수를 서버처럼 세야 해서 maxlength 대신 setCustomValidity.
 * 칠 때마다 아래 문구로도 보여 준다(지금 몇 단어·몇 자인지). 입력하는 동안 나오는 문구라 role="alert" 대신 aria-live.
 */
const error = computed(() => searchQueryError(text.value))
const input = ref<HTMLInputElement | null>(null)
const applyValidity = () => input.value?.setCustomValidity(error.value ?? '')
onMounted(applyValidity)
watch(error, applyValidity, { flush: 'post' })

function submit(): void {
  // 브라우저는 틀린 칸이 있으면 submit 자체를 막지만, 코드로 보낸 submit(테스트 등)도 같은 규칙을 따르게 한다.
  if (error.value !== null) {
    input.value?.reportValidity()
    return
  }
  emit('search', normalizeSearchQuery(text.value))
}
</script>

<!-- 입력할 때마다 검색하지 않고 Enter·버튼으로 보낸다: 요청이 글자마다 나가지 않고, 뒤로 가기 기록도 검색 단위로 남는다. -->
<template>
  <form class="search-box" role="search" @submit.prevent="submit">
    <label for="item-search">검색</label>
    <input
      id="item-search"
      ref="input"
      v-model="text"
      type="search"
      name="q"
      placeholder="제목·요약에서 찾기"
      enterkeyhint="search"
      :aria-invalid="error !== null || undefined"
      aria-describedby="item-search-message"
    />
    <button type="submit">검색</button>
    <p id="item-search-message" class="message" aria-live="polite">{{ error }}</p>
  </form>
</template>

<style scoped>
.search-box {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.5rem;
}

input {
  flex: 1 1 12rem;
  min-width: 0;
  padding: 0.35rem 0.5rem;
  font: inherit;
  color: inherit;
  background: var(--color-surface);
  border: 1px solid var(--color-border);
  border-radius: 6px;
}

input[aria-invalid='true'] {
  border-color: var(--color-error);
}

button {
  padding: 0.35rem 0.9rem;
  font: inherit;
  color: inherit;
  background: var(--color-surface);
  border: 1px solid var(--color-border);
  border-radius: 6px;
  cursor: pointer;
}

/* 문구가 없으면 자리를 차지하지 않는다. 영역 자체는 늘 둬야 화면 낭독기가 바뀐 내용을 읽는다. */
.message {
  flex-basis: 100%;
  margin: 0;
  color: var(--color-error);
  font-size: 0.875rem;
}

.message:empty {
  display: none;
}
</style>
