<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref, watch } from 'vue'
import type { SourceType } from '@/api/types'
import { formatInterval } from '@/utils/formatInterval'
import {
  MAX_FETCH_INTERVAL,
  MAX_NAME_LENGTH,
  MIN_FETCH_INTERVAL,
  SOURCE_FORM_FIELDS,
  normalizeFormValues,
  type SourceFieldErrors,
  type SourceFormErrors,
  type SourceFormField,
  type SourceFormValues,
} from '@/utils/sourceForm'
import { safeHttpUrl } from '@/utils/url'

/**
 * 소스 등록/수정 폼. 입력과 표시만 맡고, 저장(API)과 이동은 화면(SourceFormView)이 한다.
 * 수정 모드에서는 유형을 바꿀 수 없다 (수정 API에 유형이 없음).
 */
const props = defineProps<{
  mode: 'create' | 'edit'
  initial: SourceFormValues
  /** 서버가 돌려준 오류 (칸별 + 위쪽 문구) */
  errors: SourceFormErrors
  submitting: boolean
}>()

const emit = defineEmits<{ submit: [values: SourceFormValues] }>()

/** 지금은 RSS만 등록할 수 있다. HTML은 선택자 입력 칸이 생기는 다음 단계에서 연다 */
const TYPE_OPTIONS: { value: SourceType; label: string; disabled: boolean }[] = [
  { value: 'RSS', label: 'RSS / Atom 피드', disabled: false },
  { value: 'HTML', label: 'HTML 페이지 (다음 단계에서 지원)', disabled: true },
  { value: 'API', label: 'API (준비 중)', disabled: true },
]

// v-model.number는 칸을 비우면 ''를 넣는다. 그래서 주기는 number | ''로 받는다 (required가 빈 값 제출을 막는다).
const values = reactive<
  Omit<SourceFormValues, 'fetchIntervalMinutes'> & {
    fetchIntervalMinutes: number | ''
  }
>({ ...props.initial })

const formEl = ref<HTMLFormElement>()
const fieldEls: Partial<Record<SourceFormField, HTMLElement | null>> = {}
function bindField(field: SourceFormField) {
  return (el: unknown) => {
    fieldEls[field] = el instanceof HTMLElement ? el : null
  }
}

// 서버 오류는 받은 그대로 보여 주고, 사용자가 그 칸을 고치면 그 칸의 오류만 지운다.
const fieldErrors = ref<SourceFieldErrors>({})
watch(
  () => props.errors,
  async (errors) => {
    fieldErrors.value = { ...errors.fields }
    // 첫 번째 틀린 칸으로 포커스를 옮긴다. 키보드·화면 낭독기 사용자가 어디를 고칠지 바로 알 수 있다.
    const first = SOURCE_FORM_FIELDS.find((field) => errors.fields[field] && fieldEls[field])
    if (first) {
      await nextTick()
      fieldEls[first]?.focus()
    }
  },
)
function clearError(field: SourceFormField) {
  if (fieldErrors.value[field]) {
    const rest = { ...fieldErrors.value }
    delete rest[field]
    fieldErrors.value = rest
  }
}

/**
 * 브라우저 기본 검증(required, maxlength, type=url, min/max)으로 못 잡는 규칙은 setCustomValidity로 더한다.
 * - 공백만 있는 이름 (required는 공백도 값으로 본다)
 * - http/https가 아닌 주소 (type=url은 ftp:// 등도 통과시킨다)
 * 최종 판단은 서버가 한다. 여기서는 보내기 전에 알려 주는 것뿐이다.
 */
const nameValidity = computed(() =>
  values.name !== '' && values.name.trim() === '' ? '공백만으로 된 이름은 쓸 수 없습니다' : '',
)
const urlValidity = computed(() => {
  const trimmed = values.url.trim()
  return trimmed !== '' && safeHttpUrl(trimmed) === null
    ? 'http 또는 https로 시작하는 주소를 입력해 주세요'
    : ''
})
function applyValidity() {
  ;(fieldEls.name as HTMLInputElement | undefined)?.setCustomValidity(nameValidity.value)
  ;(fieldEls.url as HTMLInputElement | undefined)?.setCustomValidity(urlValidity.value)
}
// 입력 칸은 화면에 그려진 뒤에 생기므로 처음 한 번은 onMounted에서, 이후에는 값이 바뀔 때마다.
onMounted(applyValidity)
watch([nameValidity, urlValidity], applyValidity, { flush: 'post' })

const intervalPreview = computed(() => {
  const minutes = values.fetchIntervalMinutes
  return typeof minutes === 'number' &&
    Number.isInteger(minutes) &&
    minutes >= MIN_FETCH_INTERVAL &&
    minutes <= MAX_FETCH_INTERVAL
    ? formatInterval(minutes)
    : null
})

const urlChanged = computed(
  () => props.mode === 'edit' && values.url.trim() !== props.initial.url.trim(),
)

/** 수정 모드에서는 바뀐 것이 있어야 저장할 수 있다 (PATCH에 보낼 것이 없음) */
const changed = computed(() => {
  const now = normalizeFormValues({
    ...values,
    fetchIntervalMinutes: Number(values.fetchIntervalMinutes),
  })
  const before = normalizeFormValues(props.initial)
  return (
    values.fetchIntervalMinutes === '' ||
    now.name !== before.name ||
    now.url !== before.url ||
    now.fetchIntervalMinutes !== before.fetchIntervalMinutes
  )
})
const canSubmit = computed(() => !props.submitting && (props.mode === 'create' || changed.value))
const submitLabel = computed(() => {
  if (props.submitting) return '저장 중…'
  return props.mode === 'create' ? '등록' : '저장'
})

function describedBy(field: SourceFormField, hintId?: string): string | undefined {
  const ids = [hintId, fieldErrors.value[field] ? `source-${field}-error` : undefined].filter(
    Boolean,
  )
  return ids.length > 0 ? ids.join(' ') : undefined
}

function onSubmit() {
  // 브라우저는 검증에 실패하면 submit 이벤트를 보내지 않지만, 한 번 더 확인해 둔다 (테스트 환경 등).
  if (!canSubmit.value || formEl.value?.reportValidity() === false) return
  emit('submit', {
    ...normalizeFormValues({
      ...values,
      fetchIntervalMinutes: Number(values.fetchIntervalMinutes),
    }),
  })
}
</script>

<!-- 서버에서 온 문자열(오류 메시지)은 {{ }}로만 출력한다. -->
<template>
  <form ref="formEl" class="source-form" @submit.prevent="onSubmit">
    <div v-if="errors.message" class="form-error" role="alert">{{ errors.message }}</div>

    <div class="field">
      <label for="source-name">이름</label>
      <input
        id="source-name"
        :ref="bindField('name')"
        v-model="values.name"
        type="text"
        required
        :maxlength="MAX_NAME_LENGTH"
        autocomplete="off"
        :aria-invalid="fieldErrors.name ? 'true' : undefined"
        :aria-describedby="describedBy('name')"
        @input="clearError('name')"
      />
      <p v-if="fieldErrors.name" id="source-name-error" class="field-error">
        {{ fieldErrors.name }}
      </p>
    </div>

    <div class="field">
      <label :for="mode === 'create' ? 'source-type' : undefined">유형</label>
      <select
        v-if="mode === 'create'"
        id="source-type"
        :ref="bindField('type')"
        v-model="values.type"
        :aria-invalid="fieldErrors.type ? 'true' : undefined"
        :aria-describedby="describedBy('type')"
        @change="clearError('type')"
      >
        <option
          v-for="option in TYPE_OPTIONS"
          :key="option.value"
          :value="option.value"
          :disabled="option.disabled"
        >
          {{ option.label }}
        </option>
      </select>
      <p v-else class="static">
        {{ values.type }}
        <span class="hint">유형은 바꿀 수 없습니다.</span>
        <span v-if="values.type === 'HTML'" class="hint">
          선택자 설정은 다음 단계에서 이 화면에 추가됩니다.
        </span>
      </p>
      <p v-if="fieldErrors.type" id="source-type-error" class="field-error">
        {{ fieldErrors.type }}
      </p>
    </div>

    <div class="field">
      <label for="source-url">주소 (피드 URL)</label>
      <input
        id="source-url"
        :ref="bindField('url')"
        v-model="values.url"
        type="url"
        required
        inputmode="url"
        autocomplete="off"
        placeholder="https://example.com/rss.xml"
        :aria-invalid="fieldErrors.url ? 'true' : undefined"
        :aria-describedby="describedBy('url', urlChanged ? 'source-url-warning' : undefined)"
        @input="clearError('url')"
      />
      <p v-if="urlChanged" id="source-url-warning" class="warning">
        주소를 바꾸면 수집 기록(실패 횟수, 캐시 정보)이 초기화되고 바로 다시 수집합니다. 이미 모은
        기사는 그대로 남습니다.
      </p>
      <p v-if="fieldErrors.url" id="source-url-error" class="field-error">
        {{ fieldErrors.url }}
      </p>
    </div>

    <div class="field">
      <label for="source-fetchIntervalMinutes">수집 주기 (분)</label>
      <div class="inline">
        <input
          id="source-fetchIntervalMinutes"
          :ref="bindField('fetchIntervalMinutes')"
          v-model.number="values.fetchIntervalMinutes"
          type="number"
          required
          :min="MIN_FETCH_INTERVAL"
          :max="MAX_FETCH_INTERVAL"
          step="1"
          :aria-invalid="fieldErrors.fetchIntervalMinutes ? 'true' : undefined"
          :aria-describedby="describedBy('fetchIntervalMinutes', 'source-interval-hint')"
          @input="clearError('fetchIntervalMinutes')"
        />
        <span v-if="intervalPreview" class="preview">= {{ intervalPreview }}</span>
      </div>
      <p id="source-interval-hint" class="hint">
        {{ MIN_FETCH_INTERVAL }}분 ~ {{ MAX_FETCH_INTERVAL }}분(1일)
      </p>
      <p
        v-if="fieldErrors.fetchIntervalMinutes"
        id="source-fetchIntervalMinutes-error"
        class="field-error"
      >
        {{ fieldErrors.fetchIntervalMinutes }}
      </p>
    </div>

    <div class="actions">
      <button type="submit" class="primary" :disabled="!canSubmit">{{ submitLabel }}</button>
      <RouterLink :to="{ name: 'sources' }">취소</RouterLink>
      <span v-if="mode === 'edit' && !changed" class="hint">바뀐 내용이 없습니다.</span>
    </div>
  </form>
</template>

<style scoped>
.source-form {
  display: grid;
  gap: 1rem;
  max-width: 36rem;
  padding: 1rem 0;
}

.field {
  display: grid;
  gap: 0.3rem;
}

label {
  font-weight: 600;
  font-size: 0.9rem;
}

input,
select {
  width: 100%;
  padding: 0.45rem 0.6rem;
  font: inherit;
  color: inherit;
  background: var(--color-surface);
  border: 1px solid var(--color-border);
  border-radius: 6px;
}

input:focus-visible,
select:focus-visible {
  outline: 2px solid var(--color-accent);
  outline-offset: 1px;
}

input[aria-invalid='true'],
select[aria-invalid='true'] {
  border-color: var(--color-error);
}

.inline {
  display: flex;
  align-items: center;
  gap: 0.75rem;
}

.inline input {
  width: 8rem;
}

.static {
  margin: 0;
  display: flex;
  flex-wrap: wrap;
  gap: 0.25rem 0.75rem;
  align-items: baseline;
}

p {
  margin: 0;
}

.hint,
.preview {
  font-size: 0.8rem;
  color: var(--color-muted);
}

.warning {
  font-size: 0.85rem;
  padding: 0.4rem 0.6rem;
  border-left: 3px solid var(--color-accent);
  word-break: keep-all;
}

.field-error {
  font-size: 0.85rem;
  color: var(--color-error);
  overflow-wrap: anywhere;
}

.form-error {
  padding: 0.5rem 0.75rem;
  color: var(--color-error);
  border: 1px solid var(--color-error);
  border-radius: 6px;
  overflow-wrap: anywhere;
}

.actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 1rem;
}

button {
  padding: 0.45rem 1.25rem;
  font: inherit;
  color: inherit;
  background: var(--color-surface);
  border: 1px solid var(--color-border);
  border-radius: 6px;
  cursor: pointer;
}

button.primary {
  color: #fff;
  background: var(--color-accent);
  border-color: var(--color-accent);
}

button:disabled {
  cursor: default;
  opacity: 0.6;
}

.actions a {
  color: var(--color-muted);
}
</style>
