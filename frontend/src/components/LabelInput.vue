<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import {
  MAX_LABELS_PER_SOURCE,
  MAX_LABEL_LENGTH,
  caseVariantOf,
  labelError,
  normalizeLabel,
} from '@/utils/labels'

/**
 * 라벨 입력: 글자 칸에 쓰고 Enter나 "추가"로 붙이면 칩으로 보이고, 칩의 버튼으로 뺀다.
 * 서버와 같은 규칙(utils/labels.ts)으로 붙이기 전에 확인한다. 최종 판단은 서버(오류는 serverError로 받음).
 * 라벨은 사용자가 쓴 글이지만 다른 서버 문자열처럼 {{ }}로만 출력한다.
 */
const props = withDefaults(
  defineProps<{
    /** 입력 칸의 id. 안내·오류 문구의 id도 이것으로 만든다 */
    id: string
    /** 이미 있는 라벨 이름 (GET /api/labels). 입력 제안과 대소문자 안내에 쓴다 */
    suggestions?: readonly string[]
    /** 서버가 돌려준 labels 오류 */
    serverError?: string
  }>(),
  { suggestions: () => [], serverError: undefined },
)

/** 붙인 라벨 (정리한 값, 붙인 순서) */
const labels = defineModel<string[]>({ required: true })

/** 사용자가 라벨을 붙이거나 뺐을 때. 폼이 이 칸의 서버 오류를 지운다 */
const emit = defineEmits<{ edit: [] }>()

const draft = ref('')
const localError = ref<string | null>(null)
/** 화면 낭독기용 안내 ("'AI' 라벨을 붙였습니다."). 칩이 생기는 것은 눈으로만 보이므로 따로 알린다 */
const announcement = ref('')
const inputEl = ref<HTMLInputElement>()

const full = computed(() => labels.value.length >= MAX_LABELS_PER_SOURCE)
const normalizedDraft = computed(() => normalizeLabel(draft.value))
/** 아직 붙이지 않은 이미 있는 라벨만 제안한다 */
const available = computed(() => props.suggestions.filter((name) => !labels.value.includes(name)))
/** 대소문자만 다른 이미 있는 라벨 (붙인 라벨 포함). 같은 뜻의 이름이 둘로 갈리지 않게 알린다 */
const caseVariant = computed(() =>
  normalizedDraft.value === ''
    ? null
    : caseVariantOf(normalizedDraft.value, [...props.suggestions, ...labels.value]),
)

/**
 * 입력만 하고 붙이지 않은 글자가 남아 있으면 폼 저장을 막는다(setCustomValidity → 브라우저가 이 칸을 알려 줌).
 * 저장할 때 몰래 붙이거나 버리면 사용자가 생각한 라벨과 저장된 라벨이 달라진다.
 */
watch(
  [draft, inputEl],
  ([text, el]) =>
    el?.setCustomValidity(
      text.trim() === '' ? '' : '입력한 라벨을 "추가"로 붙이거나 칸을 비워 주세요.',
    ),
  { flush: 'post' },
)

function attach(label: string): void {
  labels.value = [...labels.value, label]
  draft.value = ''
  localError.value = null
  announcement.value = `'${label}' 라벨을 붙였습니다.`
  emit('edit')
}

function add(): void {
  const label = normalizedDraft.value
  if (label === '') {
    draft.value = ''
    return
  }
  const problem = labelError(label)
  if (problem) {
    localError.value = problem
    return
  }
  if (labels.value.includes(label)) {
    draft.value = ''
    localError.value = null
    announcement.value = `'${label}' 라벨은 이미 붙어 있습니다.`
    return
  }
  if (full.value) return
  attach(label)
}

function useVariant(): void {
  const existing = caseVariant.value
  if (existing === null) return
  if (labels.value.includes(existing)) {
    draft.value = ''
    announcement.value = `'${existing}' 라벨은 이미 붙어 있습니다.`
  } else if (!full.value) {
    attach(existing)
  }
  inputEl.value?.focus()
}

/**
 * Enter는 폼을 보내지 않고 라벨을 붙인다.
 * 한글 입력 중(조합 중)에 누른 Enter는 글자를 확정하는 키라 건너뛴다. 막으면 마지막 글자가 빠지거나 두 번 붙을 수 있다.
 */
function onEnter(event: KeyboardEvent): void {
  if (event.isComposing || event.keyCode === 229) return
  event.preventDefault()
  add()
}

function remove(label: string): void {
  labels.value = labels.value.filter((l) => l !== label)
  announcement.value = `'${label}' 라벨을 뺐습니다.`
  emit('edit')
  // 누른 빼기 버튼이 사라지므로 입력 칸으로 포커스를 옮긴다 (문서 맨 앞으로 돌아가지 않게).
  inputEl.value?.focus()
}

function onInput(): void {
  localError.value = null
}

const describedBy = computed(() =>
  [
    `${props.id}-hint`,
    caseVariant.value ? `${props.id}-case` : null,
    localError.value ? `${props.id}-local-error` : null,
    props.serverError ? `${props.id}-error` : null,
  ]
    .filter(Boolean)
    .join(' '),
)

/** 폼이 서버 오류가 난 칸으로 포커스를 옮길 때 쓴다 */
defineExpose({ focus: () => inputEl.value?.focus() })
</script>

<template>
  <div class="label-input">
    <ul v-if="labels.length > 0" class="chips" aria-label="붙인 라벨">
      <li v-for="label in labels" :key="label" class="chip">
        <span>{{ label }}</span>
        <button type="button" :aria-label="`${label} 라벨 빼기`" @click="remove(label)">×</button>
      </li>
    </ul>
    <div class="entry">
      <input
        :id="id"
        ref="inputEl"
        v-model="draft"
        type="text"
        :list="`${id}-suggestions`"
        :disabled="full"
        autocomplete="off"
        :aria-invalid="localError || serverError ? 'true' : undefined"
        :aria-describedby="describedBy"
        @input="onInput"
        @keydown.enter="onEnter"
      />
      <button type="button" :disabled="full || draft.trim() === ''" @click="add">추가</button>
    </div>
    <datalist :id="`${id}-suggestions`">
      <option v-for="name in available" :key="name" :value="name" />
    </datalist>
    <p :id="`${id}-hint`" class="hint">
      <template v-if="full">라벨은 {{ MAX_LABELS_PER_SOURCE }}개까지 붙일 수 있습니다.</template>
      <template v-else>
        Enter나 "추가"로 붙입니다. 라벨 하나에 {{ MAX_LABEL_LENGTH }}자, 소스 하나에
        {{ MAX_LABELS_PER_SOURCE }}개까지. 대소문자를 구분합니다.
      </template>
    </p>
    <p v-if="caseVariant" :id="`${id}-case`" class="warning">
      이미 있는 라벨 '{{ caseVariant }}'와(과) 대소문자만 다릅니다. 같은 뜻이면 그 이름을 쓰세요.
      <button type="button" @click="useVariant">'{{ caseVariant }}' 붙이기</button>
    </p>
    <p v-if="localError" :id="`${id}-local-error`" class="field-error">{{ localError }}</p>
    <p v-if="serverError" :id="`${id}-error`" class="field-error">{{ serverError }}</p>
    <p class="visually-hidden" aria-live="polite">{{ announcement }}</p>
  </div>
</template>

<style scoped>
.label-input {
  display: grid;
  gap: 0.4rem;
}

.chips {
  display: flex;
  flex-wrap: wrap;
  gap: 0.35rem;
  margin: 0;
  padding: 0;
  list-style: none;
}

.chip {
  display: inline-flex;
  align-items: center;
  gap: 0.15rem;
  padding: 0.1rem 0.15rem 0.1rem 0.6rem;
  font-size: 0.85rem;
  border: 1px solid var(--color-border);
  border-radius: 999px;
}

.chip button {
  width: 1.5rem;
  height: 1.5rem;
  padding: 0;
  font: inherit;
  line-height: 1;
  color: var(--color-muted);
  background: none;
  border: none;
  border-radius: 999px;
  cursor: pointer;
}

.chip button:hover {
  color: var(--color-text);
}

.entry {
  display: flex;
  gap: 0.5rem;
}

input {
  flex: 1;
  min-width: 0;
  padding: 0.45rem 0.6rem;
  font: inherit;
  color: inherit;
  background: var(--color-surface);
  border: 1px solid var(--color-border);
  border-radius: 6px;
}

input:focus-visible,
button:focus-visible {
  outline: 2px solid var(--color-accent);
  outline-offset: 1px;
}

input[aria-invalid='true'] {
  border-color: var(--color-error);
}

.entry button,
.warning button {
  padding: 0.35rem 0.9rem;
  font: inherit;
  color: inherit;
  background: var(--color-surface);
  border: 1px solid var(--color-border);
  border-radius: 6px;
  cursor: pointer;
}

button:disabled {
  cursor: default;
  opacity: 0.6;
}

p {
  margin: 0;
}

.hint {
  font-size: 0.8rem;
  color: var(--color-muted);
  word-break: keep-all;
}

.warning {
  font-size: 0.85rem;
  padding: 0.4rem 0.6rem;
  border-left: 3px solid var(--color-accent);
  word-break: keep-all;
}

.warning button {
  margin-left: 0.25rem;
  padding: 0.15rem 0.6rem;
}

.field-error {
  font-size: 0.85rem;
  color: var(--color-error);
  overflow-wrap: anywhere;
}
</style>
