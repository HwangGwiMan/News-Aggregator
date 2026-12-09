<script setup lang="ts">
import { nextTick, onMounted, onScopeDispose, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ApiError, describeError } from '@/api/client'
import { fetchCurrentUser, login } from '@/api/auth'
import { setAuthenticated } from '@/composables/auth'
import { formatWait } from '@/utils/formatWait'
import { safeRedirect } from '@/utils/redirect'

/**
 * 로그인 화면(/login). 로그인하면 ?redirect=의 화면(없으면 기사 목록)으로 돌아간다.
 * 계정은 하나뿐이고 가입·비밀번호 찾기는 없다 (계정은 서버 설정).
 */
const route = useRoute()
const router = useRouter()

/** 서버의 LoginRequest 길이 제한과 같다 */
const MAX_LENGTH = 200

const username = ref('')
const password = ref('')
const submitting = ref(false)
/** 폼 위에 보여 줄 오류 (비밀번호 틀림, 시도 초과, 서버 연결 실패 등) */
const message = ref<string | null>(null)
/** 칸 아래에 보여 줄 오류 (400의 errors) */
const fieldErrors = ref<{ username?: string; password?: string }>({})

const usernameInput = ref<HTMLInputElement | null>(null)
const passwordInput = ref<HTMLInputElement | null>(null)

onMounted(() => usernameInput.value?.focus())

// 로그인을 기다리는 동안 화면을 떠났으면 응답이 와도 다시 끌고 가지 않는다.
let disposed = false
onScopeDispose(() => {
  disposed = true
})

async function submit(): Promise<void> {
  if (submitting.value) return
  submitting.value = true
  message.value = null
  fieldErrors.value = {}
  try {
    await login({ username: username.value, password: password.value })
    setAuthenticated(await currentUsername())
    if (!disposed) await router.replace(safeRedirect(route.query.redirect))
  } catch (e) {
    await showError(e)
  } finally {
    submitting.value = false
  }
}

/**
 * 로그인 뒤 서버가 아는 아이디(설정에 적은 그대로. 로그인할 때는 대소문자를 구분하지 않음).
 * 확인 요청만 실패하면 로그인은 된 것이므로 입력한 아이디로 대신한다 (상단에 보여 줄 이름일 뿐).
 */
async function currentUsername(): Promise<string> {
  try {
    return (await fetchCurrentUser()).username
  } catch {
    return username.value.trim()
  }
}

async function showError(error: unknown): Promise<void> {
  if (error instanceof ApiError && error.status === 400 && error.errors.length > 0) {
    const errors: { username?: string; password?: string } = {}
    for (const e of error.errors) {
      if (e.field === 'username' || e.field === 'password') errors[e.field] ??= e.message
    }
    fieldErrors.value = errors
    await nextTick()
    ;(errors.username ? usernameInput : passwordInput).value?.focus()
    return
  }
  if (error instanceof ApiError && error.status === 401) {
    // 어느 쪽이 틀렸는지는 서버도 알리지 않는다. 다시 입력할 비밀번호 칸을 비우고 그리로.
    message.value = error.message
    password.value = ''
    await nextTick()
    passwordInput.value?.focus()
    return
  }
  if (error instanceof ApiError && error.status === 429 && error.retryAfterSeconds !== null) {
    message.value = `로그인 시도가 너무 많습니다. ${formatWait(error.retryAfterSeconds)} 뒤에 다시 시도하세요.`
    return
  }
  message.value = describeError(error)
}

function describedBy(field: 'username' | 'password'): string | undefined {
  return fieldErrors.value[field] ? `login-${field}-error` : undefined
}
</script>

<template>
  <section class="login" aria-labelledby="login-title">
    <h2 id="login-title" tabindex="-1">로그인</h2>
    <form class="login-form" @submit.prevent="submit">
      <div v-if="message" class="form-error" role="alert">{{ message }}</div>

      <div class="field">
        <label for="login-username">아이디</label>
        <input
          id="login-username"
          ref="usernameInput"
          v-model="username"
          name="username"
          autocomplete="username"
          autocapitalize="none"
          spellcheck="false"
          required
          :maxlength="MAX_LENGTH"
          :aria-invalid="fieldErrors.username ? 'true' : undefined"
          :aria-describedby="describedBy('username')"
        />
        <p v-if="fieldErrors.username" id="login-username-error" class="field-error">
          {{ fieldErrors.username }}
        </p>
      </div>

      <div class="field">
        <label for="login-password">비밀번호</label>
        <input
          id="login-password"
          ref="passwordInput"
          v-model="password"
          name="password"
          type="password"
          autocomplete="current-password"
          required
          :maxlength="MAX_LENGTH"
          :aria-invalid="fieldErrors.password ? 'true' : undefined"
          :aria-describedby="describedBy('password')"
        />
        <p v-if="fieldErrors.password" id="login-password-error" class="field-error">
          {{ fieldErrors.password }}
        </p>
      </div>

      <!-- 서버가 비밀번호를 확인하는 데 1초 남짓 걸린다(bcrypt). 그동안 두 번 보내지 않게 막고 진행 중임을 보여 준다. -->
      <button type="submit" :disabled="submitting">
        {{ submitting ? '로그인 중…' : '로그인' }}
      </button>
    </form>
  </section>
</template>

<style scoped>
.login {
  max-width: 22rem;
  margin: 2.5rem auto 0;
}

h2 {
  margin: 0 0 1rem;
  font-size: 1.2rem;
}

.login-form {
  display: grid;
  gap: 1rem;
}

.field {
  display: grid;
  gap: 0.3rem;
}

label {
  font-weight: 600;
  font-size: 0.9rem;
}

input {
  width: 100%;
  padding: 0.45rem 0.6rem;
  font: inherit;
  color: inherit;
  background: var(--color-surface);
  border: 1px solid var(--color-border);
  border-radius: 6px;
}

input:focus-visible {
  outline: 2px solid var(--color-accent);
  outline-offset: 1px;
}

input[aria-invalid='true'] {
  border-color: var(--color-error);
}

.field-error {
  margin: 0;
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

button {
  padding: 0.45rem 1.25rem;
  font: inherit;
  color: #fff;
  background: var(--color-accent);
  border: 1px solid var(--color-accent);
  border-radius: 6px;
  cursor: pointer;
}

button:disabled {
  cursor: default;
  opacity: 0.6;
}
</style>
