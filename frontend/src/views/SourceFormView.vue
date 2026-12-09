<script setup lang="ts">
import { computed, onScopeDispose, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ApiError, describeError, isAbortError } from '@/api/client'
import { createSource, fetchSource, updateSource } from '@/api/sources'
import type { SourceResponse } from '@/api/types'
import { setFlash } from '@/composables/flash'
import { useLabels } from '@/composables/useLabels'
import SourceForm from '@/components/SourceForm.vue'
import { parsePositiveInt } from '@/utils/query'
import {
  NO_FORM_ERRORS,
  buildCreateRequest,
  buildSourcePatch,
  initialFormValues,
  toFormErrors,
  type SourceFormErrors,
  type SourceFormValues,
} from '@/utils/sourceForm'

/**
 * 소스 등록(/sources/new)과 수정(/sources/:id/edit) 화면. 폼(SourceForm)은 같고, 여기서 모드에 따라
 * 불러오기·저장·이동을 맡는다. 저장하면 목록으로 돌아가 한 번만 안내를 보여 준다(flash).
 */
const route = useRoute()
const router = useRouter()

const mode = computed(() => (route.name === 'source-edit' ? 'edit' : 'create'))
const id = computed(() => (mode.value === 'edit' ? parsePositiveInt(route.params.id) : null))

// 수정할 소스 불러오기
const source = ref<SourceResponse | null>(null)
const loading = ref(false)
const loadError = ref<unknown>(null)
let loadRequest: AbortController | null = null

async function load(): Promise<void> {
  loadRequest?.abort()
  source.value = null
  loadError.value = null
  if (mode.value !== 'edit' || id.value === null) return
  const request = new AbortController()
  loadRequest = request
  loading.value = true
  try {
    const result = await fetchSource(id.value, request.signal)
    if (!request.signal.aborted) source.value = result
  } catch (e) {
    if (!request.signal.aborted && !isAbortError(e)) loadError.value = e
  } finally {
    if (loadRequest === request) {
      loading.value = false
      loadRequest = null
    }
  }
}
watch([mode, id], load, { immediate: true })

/** 주소의 id가 잘못됐거나(abc, 0) 서버에 없는 소스 */
const notFound = computed(
  () =>
    mode.value === 'edit' &&
    (id.value === null || (loadError.value instanceof ApiError && loadError.value.status === 404)),
)
const loadErrorMessage = computed(() =>
  loadError.value && !notFound.value ? describeError(loadError.value) : null,
)

const initial = computed(() => initialFormValues(source.value ?? undefined))

// 이미 있는 라벨은 입력 제안에만 쓴다. 불러오지 못해도 라벨을 새로 쓸 수 있으므로 오류는 보여 주지 않는다.
// 폼을 그릴 때 처음 불러온다(수정 화면은 소스 불러오기와 함께). 찾을 수 없는 소스면 요청하지 않는다.
const { labels: existingLabels, load: loadLabels } = useLabels({ immediate: false })
const labelSuggestions = computed(() => existingLabels.value.map((label) => label.name))
const formWanted = computed(() => mode.value === 'create' || (id.value !== null && !notFound.value))
watch(formWanted, (wanted) => wanted && void loadLabels(), { immediate: true })

// 저장
const errors = ref<SourceFormErrors>(NO_FORM_ERRORS)
const submitting = ref(false)
// 저장을 기다리는 동안 화면을 떠났으면(취소 링크 등) 응답이 와도 다시 목록으로 끌고 가지 않는다.
let disposed = false
onScopeDispose(() => {
  disposed = true
  loadRequest?.abort()
})

async function save(values: SourceFormValues): Promise<void> {
  if (submitting.value) return
  submitting.value = true
  errors.value = NO_FORM_ERRORS
  try {
    if (mode.value === 'create') {
      const created = await createSource(buildCreateRequest(values))
      setFlash(`'${created.name}' 소스를 등록했습니다. 1분 안에 첫 수집을 합니다.`)
    } else {
      const original = source.value!
      const patch = buildSourcePatch(original, values)
      // 폼이 바뀐 것이 없으면 저장 버튼을 막지만, 공백만 다른 경우 등은 여기서 걸러진다.
      if (Object.keys(patch).length === 0) {
        setFlash(`'${original.name}' 소스에 바뀐 내용이 없습니다.`)
      } else {
        const updated = await updateSource(original.id, patch)
        setFlash(`'${updated.name}' 소스를 저장했습니다.`)
      }
    }
    if (!disposed) await router.push({ name: 'sources' })
  } catch (e) {
    errors.value = toFormErrors(e)
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <div class="toolbar">
    <h2 tabindex="-1">{{ mode === 'create' ? '소스 추가' : '소스 수정' }}</h2>
    <RouterLink :to="{ name: 'sources' }">소스 목록으로</RouterLink>
  </div>

  <div v-if="notFound" class="status">
    <p>소스를 찾을 수 없습니다.</p>
  </div>
  <div v-else-if="loadErrorMessage" class="status error" role="alert">
    <p>{{ loadErrorMessage }}</p>
    <button type="button" :disabled="loading" @click="load">다시 시도</button>
  </div>
  <p v-else-if="loading" class="status">불러오는 중…</p>
  <!-- 수정할 소스를 받은 뒤에 폼을 그린다. key가 바뀌면 폼을 새로 만들어 처음 값을 다시 채운다. -->
  <SourceForm
    v-else-if="mode === 'create' || source"
    :key="source?.id ?? 'new'"
    :mode="mode"
    :initial="initial"
    :errors="errors"
    :submitting="submitting"
    :label-suggestions="labelSuggestions"
    @submit="save"
  />
</template>

<style scoped>
.toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.75rem;
  padding: 0.75rem 0;
  border-bottom: 1px solid var(--color-border);
}

h2 {
  margin: 0;
  font-size: 1.1rem;
}

.toolbar a {
  font-size: 0.9rem;
  color: var(--color-muted);
}

.status {
  padding: 1.25rem 0;
  text-align: center;
  color: var(--color-muted);
}

.status p {
  margin: 0 0 0.5rem;
}

.error {
  color: var(--color-error);
}

button {
  padding: 0.4rem 1rem;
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
</style>
