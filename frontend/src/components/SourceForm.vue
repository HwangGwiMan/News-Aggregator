<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref, watch } from 'vue'
import type { DiscoveredFeed, SourceType } from '@/api/types'
import FeedDiscoveryResult from '@/components/FeedDiscoveryResult.vue'
import HtmlPreviewResult from '@/components/HtmlPreviewResult.vue'
import LabelInput from '@/components/LabelInput.vue'
import { useFeedDiscovery } from '@/composables/useFeedDiscovery'
import { useHtmlPreview } from '@/composables/useHtmlPreview'
import { discoverySummary, pickFeed, pickMessage } from '@/utils/feedDiscovery'
import { formatInterval } from '@/utils/formatInterval'
import { previewSummary, samePreviewRequest, toPreviewRequest } from '@/utils/htmlPreview'
import { sameLabels } from '@/utils/labels'
import {
  HTML_SELECTOR_FIELDS,
  MAX_SELECTOR_LENGTH,
  sameHtmlSelectors,
  timeZoneSuggestions,
  toHtmlSelectors,
  type HtmlSelectorKey,
} from '@/utils/htmlSelectors'
import {
  MAX_FETCH_INTERVAL,
  MAX_NAME_LENGTH,
  MIN_FETCH_INTERVAL,
  SOURCE_FORM_FIELDS,
  fieldId,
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
const props = withDefaults(
  defineProps<{
    mode: 'create' | 'edit'
    initial: SourceFormValues
    /** 서버가 돌려준 오류 (칸별 + 위쪽 문구) */
    errors: SourceFormErrors
    submitting: boolean
    /** 이미 있는 라벨 이름 (입력 제안). 불러오지 못했으면 빈 목록 */
    labelSuggestions?: readonly string[]
  }>(),
  { labelSuggestions: () => [] },
)

const emit = defineEmits<{ submit: [values: SourceFormValues] }>()

/** API 유형은 백엔드에 수집기(Adapter)가 없어 고를 수 없다 */
const TYPE_OPTIONS: { value: SourceType; label: string; disabled: boolean }[] = [
  { value: 'RSS', label: 'RSS / Atom 피드', disabled: false },
  { value: 'HTML', label: 'HTML 페이지 (CSS 선택자로 수집)', disabled: false },
  { value: 'API', label: 'API (준비 중)', disabled: true },
]

const timeZoneOptions = timeZoneSuggestions()
const htmlField = (key: HtmlSelectorKey): SourceFormField => `html.${key}`

// v-model.number는 칸을 비우면 ''를 넣는다. 그래서 주기는 number | ''로 받는다 (required가 빈 값 제출을 막는다).
const values = reactive<
  Omit<SourceFormValues, 'fetchIntervalMinutes'> & {
    fetchIntervalMinutes: number | ''
  }
>({ ...props.initial, labels: [...props.initial.labels], html: { ...props.initial.html } })

/** 선택자 칸은 HTML 소스일 때만 보인다. 숨긴 칸은 검증(required)도 하지 않는다 */
const showHtml = computed(() => values.type === 'HTML')

const formEl = ref<HTMLFormElement>()
/** 포커스를 옮길 수 있는 칸. 대부분 input이고, 라벨 칸은 focus()를 내보내는 LabelInput 컴포넌트다 */
interface Focusable {
  focus(): void
}
const fieldEls: Partial<Record<SourceFormField, Focusable | null>> = {}
function bindField(field: SourceFormField) {
  return (el: unknown) => {
    const focusable =
      el instanceof HTMLElement ||
      (typeof el === 'object' && el !== null && typeof (el as Focusable).focus === 'function')
    fieldEls[field] = focusable ? (el as Focusable) : null
  }
}

// 서버 오류는 받은 그대로 보여 주고, 사용자가 그 칸을 고치면 그 칸의 오류만 지운다.
const fieldErrors = ref<SourceFieldErrors>({})
async function showFieldErrors(fields: SourceFieldErrors) {
  fieldErrors.value = { ...fields }
  // 첫 번째 틀린 칸으로 포커스를 옮긴다. 키보드·화면 낭독기 사용자가 어디를 고칠지 바로 알 수 있다.
  const first = SOURCE_FORM_FIELDS.find((field) => fields[field] && fieldEls[field])
  if (first) {
    await nextTick()
    fieldEls[first]?.focus()
  }
}
watch(
  () => props.errors,
  (errors) => showFieldErrors(errors.fields),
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
const itemSelectorValidity = computed(() =>
  values.html.itemSelector !== '' && values.html.itemSelector.trim() === ''
    ? '공백만으로 된 선택자는 쓸 수 없습니다'
    : '',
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
  ;(fieldEls['html.itemSelector'] as HTMLInputElement | undefined)?.setCustomValidity(
    itemSelectorValidity.value,
  )
}
// 입력 칸은 화면에 그려진 뒤에 생기므로 처음 한 번은 onMounted에서, 이후에는 값이 바뀔 때마다.
onMounted(applyValidity)
// 선택자 칸은 유형을 HTML로 바꿀 때 새로 생기므로 showHtml도 지켜본다.
watch([nameValidity, urlValidity, itemSelectorValidity, showHtml], applyValidity, {
  flush: 'post',
})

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
/** 수정 중인 HTML 소스의 선택자가 실제로 바뀌었는지 (공백만 다르면 안 바뀐 것) */
const htmlChanged = computed(
  () =>
    props.mode === 'edit' &&
    showHtml.value &&
    !sameHtmlSelectors(toHtmlSelectors(props.initial.html), toHtmlSelectors(values.html)),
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
    now.fetchIntervalMinutes !== before.fetchIntervalMinutes ||
    !sameLabels(now.labels, before.labels) ||
    htmlChanged.value
  )
})
const canSubmit = computed(() => !props.submitting && (props.mode === 'create' || changed.value))
const submitLabel = computed(() => {
  if (props.submitting) return '저장 중…'
  return props.mode === 'create' ? '등록' : '저장'
})

function describedBy(field: SourceFormField, hintId?: string): string | undefined {
  const ids = [hintId, fieldErrors.value[field] ? `${fieldId(field)}-error` : undefined].filter(
    Boolean,
  )
  return ids.length > 0 ? ids.join(' ') : undefined
}

/**
 * 선택자 미리보기 (POST /api/sources/html-preview). 저장하지 않고 "이 주소·선택자로 무엇이 수집되는지"를 본다.
 * 요청과 상태는 useHtmlPreview, 결과 표시는 HtmlPreviewResult가 맡는다.
 */
const preview = useHtmlPreview()
// 템플릿에서 .value 없이 쓰려고 맨 위 변수로 꺼낸다 (객체 안의 ref는 템플릿이 풀어 주지 않음).
const { loading: previewLoading, result: previewResult, failure: previewFailure } = preview
const previewRequest = computed(() => toPreviewRequest(values.url, values.html))
/** 미리본 뒤 주소나 선택자를 고쳤는지. 결과는 지우지 않고(고치기 전과 비교할 수 있게) 다시 미리보라고 알린다 */
const previewStale = computed(() => {
  const shown = preview.request.value
  return shown !== null && !samePreviewRequest(shown, previewRequest.value)
})

async function onPreview() {
  if (preview.loading.value) return
  // 미리보기에 쓰는 칸(주소, 기사 요소)만 검사한다. 이름·주기를 채우기 전에도 미리볼 수 있게.
  // 틀린 첫 칸에서 브라우저가 이유를 보여 준다 (reportValidity).
  for (const field of ['url', 'html.itemSelector'] as const) {
    const el = fieldEls[field] as HTMLInputElement | undefined
    if (el && !el.reportValidity()) return
  }
  await preview.run(previewRequest.value)
  const failure = preview.failure.value
  // 검증 실패(400)는 등록할 때처럼 칸 아래에 보여 준다. 다른 칸에 남아 있던 저장 오류는 그대로 둔다.
  if (failure?.kind === 'fields') await showFieldErrors({ ...fieldErrors.value, ...failure.fields })
}

/** 리다이렉트된 최종 주소를 주소 칸에 넣는다. 등록(저장)은 사용자가 따로 한다 */
function useFinalUrl() {
  const finalUrl = preview.adoptFinalUrl()
  if (finalUrl === null) return
  values.url = finalUrl
  clearError('url')
  // 누른 버튼이 사라지므로 포커스를 바뀐 칸으로 옮긴다 (문서 맨 앞으로 돌아가지 않게).
  fieldEls.url?.focus()
}

/**
 * 사이트 주소로 피드 찾기 (POST /api/sources/feed-discovery). 등록할 때, 유형이 RSS일 때만.
 * 주소 칸에 넣은 사이트 주소로 찾고, 후보를 고르면 주소 칸(과 빈 이름 칸)을 채운다. 저장은 사용자가 한다.
 */
const showDiscovery = computed(() => props.mode === 'create' && values.type === 'RSS')
const discovery = useFeedDiscovery()
const {
  loading: discoveryLoading,
  result: discoveryResult,
  failure: discoveryFailure,
  searchedUrl: discoverySearchedUrl,
} = discovery
/** 앞서 고른 후보로 자동으로 채운 이름. 이름 칸이 이것 그대로면 다른 후보를 고를 때 따라 바꾼다 */
let autoName: string | null = null
/** 고른 뒤 안내. 안내 영역에서 결과 요약 대신 읽힌다 */
const pickAnnouncement = ref<string | null>(null)
const discoveryStatus = computed(() => {
  if (discoveryLoading.value) return '피드를 찾는 중…'
  if (pickAnnouncement.value) return pickAnnouncement.value
  return discoveryResult.value ? discoverySummary(discoveryResult.value) : ''
})
// 다른 유형으로 바꾸면 결과를 치운다 (HTML 소스에는 쓸 수 없는 후보라서). 입력한 주소는 그대로 둔다
watch(showDiscovery, (show) => {
  if (!show) {
    discovery.clear()
    pickAnnouncement.value = null
  }
})

async function onDiscover() {
  if (discovery.loading.value) return
  const el = fieldEls.url as HTMLInputElement | undefined
  if (el && !el.reportValidity()) return
  pickAnnouncement.value = null
  await discovery.run(values.url.trim())
  const failure = discovery.failure.value
  // 검증 실패(400)는 등록할 때처럼 칸 아래에 보여 준다 (다른 칸의 저장 오류는 그대로)
  if (failure?.kind === 'fields') await showFieldErrors({ ...fieldErrors.value, ...failure.fields })
}

function onPickFeed(feed: DiscoveredFeed) {
  const next = pickFeed(feed, { url: values.url, name: values.name, autoName })
  const nameChanged = next.name !== values.name
  values.url = next.url
  values.name = next.name
  autoName = next.autoName
  clearError('url')
  if (nameChanged) clearError('name')
  // 누른 버튼은 그대로 있으므로 포커스는 옮기지 않고, 무엇이 바뀌었는지 안내 영역으로 알린다
  pickAnnouncement.value = pickMessage(feed, nameChanged)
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
      </p>
      <p v-if="fieldErrors.type" id="source-type-error" class="field-error">
        {{ fieldErrors.type }}
      </p>
    </div>

    <div class="field">
      <label for="source-url">{{
        showHtml ? '주소 (기사 목록 페이지 URL)' : '주소 (피드 URL)'
      }}</label>
      <input
        id="source-url"
        :ref="bindField('url')"
        v-model="values.url"
        type="url"
        required
        inputmode="url"
        autocomplete="off"
        :placeholder="showHtml ? 'https://example.com/news' : 'https://example.com/rss.xml'"
        :aria-invalid="fieldErrors.url ? 'true' : undefined"
        :aria-describedby="
          describedBy(
            'url',
            urlChanged ? 'source-url-warning' : showDiscovery ? 'source-discovery-hint' : undefined,
          )
        "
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

    <div v-if="showDiscovery" class="feed-discovery">
      <div class="preview-actions">
        <button
          type="button"
          :disabled="discoveryLoading"
          aria-describedby="source-discovery-hint"
          @click="onDiscover"
        >
          {{ discoveryLoading ? '찾는 중…' : '피드 찾기' }}
        </button>
        <p id="source-discovery-hint" class="hint">
          피드 주소를 모르면 사이트 주소를 넣고 "피드 찾기"를 누르세요. 사이트가 알려 주는 피드를
          찾아 줍니다.
        </p>
      </div>
      <!-- 안내 영역은 늘 두고 내용만 바꾼다 -->
      <p class="preview-status" aria-live="polite">{{ discoveryStatus }}</p>
      <div v-if="discoveryFailure" class="form-error" role="alert">
        <p>{{ discoveryFailure.title }}</p>
        <p v-if="discoveryFailure.detail" class="detail">{{ discoveryFailure.detail }}</p>
      </div>
      <FeedDiscoveryResult
        v-if="discoveryResult && discoverySearchedUrl !== null && discoveryResult.feeds.length > 0"
        :result="discoveryResult"
        :searched-url="discoverySearchedUrl"
        :current-url="values.url.trim()"
        @pick="onPickFeed"
      />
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

    <div class="field">
      <label for="source-labels">라벨</label>
      <LabelInput
        id="source-labels"
        :ref="bindField('labels')"
        v-model="values.labels"
        :suggestions="labelSuggestions"
        :server-error="fieldErrors.labels"
        @edit="clearError('labels')"
      />
    </div>

    <fieldset v-if="showHtml" class="html-selectors" aria-describedby="source-html-hint">
      <legend>HTML 선택자</legend>
      <div id="source-html-hint" class="hint html-hint">
        <p>
          목록 페이지에서 기사를 찾는 CSS 선택자입니다. 기사 요소를 먼저 찾고, 나머지는 그 요소
          안에서 찾습니다.
        </p>
        <p>
          받은 HTML만 보므로 JavaScript로 그리는 페이지는 수집할 수 없습니다. 수집 전에 사이트의
          robots.txt를 확인합니다.
        </p>
        <p>
          맞는 기사가 없거나 robots.txt가 막으면 수집 실패로 기록됩니다. 저장하기 전에 아래
          "미리보기"로 무엇이 수집되는지 확인하세요.
        </p>
      </div>
      <p v-if="htmlChanged" id="source-html-warning" class="warning">
        선택자를 바꾸면 수집 기록(실패 횟수, 캐시 정보)이 초기화되고 바로 다시 수집합니다.
      </p>

      <!-- 선택자 문법은 화면에서 검사하지 않는다: 브라우저 CSS와 서버(jsoup)의 문법이 달라서(:contains 등) 서버가 판단한다. -->
      <div v-for="item in HTML_SELECTOR_FIELDS" :key="item.key" class="field">
        <label :for="fieldId(htmlField(item.key))">
          {{ item.label }}<span v-if="item.required" class="required"> (필수)</span>
        </label>
        <input
          :id="fieldId(htmlField(item.key))"
          :ref="bindField(htmlField(item.key))"
          v-model="values.html[item.key]"
          type="text"
          :class="{ code: item.key !== 'timeZone' }"
          :required="item.required"
          :maxlength="MAX_SELECTOR_LENGTH"
          :placeholder="item.placeholder"
          :list="item.key === 'timeZone' ? 'source-timezones' : undefined"
          spellcheck="false"
          autocapitalize="off"
          autocomplete="off"
          :aria-invalid="fieldErrors[htmlField(item.key)] ? 'true' : undefined"
          :aria-describedby="
            describedBy(htmlField(item.key), `${fieldId(htmlField(item.key))}-hint`)
          "
          @input="clearError(htmlField(item.key))"
        />
        <p :id="`${fieldId(htmlField(item.key))}-hint`" class="hint">{{ item.hint }}</p>
        <p
          v-if="fieldErrors[htmlField(item.key)]"
          :id="`${fieldId(htmlField(item.key))}-error`"
          class="field-error"
        >
          {{ fieldErrors[htmlField(item.key)] }}
        </p>
      </div>
      <datalist id="source-timezones">
        <option v-for="zone in timeZoneOptions" :key="zone" :value="zone" />
      </datalist>

      <div class="selector-preview">
        <div class="preview-actions">
          <button
            type="button"
            :disabled="previewLoading"
            aria-describedby="source-preview-hint"
            @click="onPreview"
          >
            {{ previewLoading ? '미리보는 중…' : '미리보기' }}
          </button>
          <p id="source-preview-hint" class="hint">
            저장하지 않고 이 주소·선택자로 수집될 기사를 봅니다. 상대 사이트를 직접 읽어 몇 초 걸릴
            수 있습니다.
          </p>
        </div>
        <!-- 안내 영역은 늘 두고 내용만 바꾼다 (영역이 내용과 함께 생기면 화면 낭독기가 읽지 않을 수 있다) -->
        <div class="preview-status" aria-live="polite">
          <p v-if="previewLoading">미리보는 중…</p>
          <p v-else-if="previewResult">{{ previewSummary(previewResult) }}</p>
          <p v-if="previewStale" class="warning">
            미리본 뒤 주소나 선택자가 바뀌었습니다. 아래 결과는 바꾸기 전 입력의 것이니 다시
            미리보세요.
          </p>
        </div>
        <div v-if="previewFailure" class="form-error" role="alert">
          <p>{{ previewFailure.title }}</p>
          <p v-if="previewFailure.detail" class="detail">
            {{ previewFailure.detail }}
          </p>
        </div>
        <HtmlPreviewResult
          v-if="previewResult"
          :result="previewResult"
          @use-final-url="useFinalUrl"
        />
      </div>
    </fieldset>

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

.html-selectors {
  display: grid;
  gap: 0.9rem;
  margin: 0;
  padding: 0.75rem 1rem 1rem;
  border: 1px solid var(--color-border);
  border-radius: 6px;
}

legend {
  padding: 0 0.35rem;
  font-weight: 600;
}

.html-hint p + p {
  margin-top: 0.25rem;
}

.html-hint {
  word-break: keep-all;
}

.required {
  font-weight: 400;
  color: var(--color-muted);
}

/* 선택자는 글자 하나가 뜻을 바꾸므로(. # > 등) 고정폭 글꼴로 */
input.code {
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 0.9rem;
}

/* 피드 찾기: 주소 칸 바로 아래. 결과가 늘어나도 칸 사이 간격은 폼과 같게 */
.feed-discovery {
  display: grid;
  gap: 0.5rem;
}

.feed-discovery .preview-status {
  margin: 0;
}

.selector-preview {
  display: grid;
  gap: 0.75rem;
  padding-top: 0.75rem;
  border-top: 1px solid var(--color-border);
}

.preview-actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.5rem 0.75rem;
}

.preview-actions .hint {
  flex: 1 1 14rem;
  word-break: keep-all;
}

.preview-status {
  display: grid;
  gap: 0.35rem;
  font-size: 0.9rem;
}

.form-error .detail {
  margin-top: 0.25rem;
  font-size: 0.85rem;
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
