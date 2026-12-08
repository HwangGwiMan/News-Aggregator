import { readonly, ref } from 'vue'
import { ApiError } from '@/api/client'
import { fetchCurrentUser } from '@/api/auth'

/**
 * 로그인 상태.
 * - unknown: 아직 확인하지 못함 (앱을 막 열었거나, 확인 요청이 401이 아닌 이유로 실패함)
 * - authenticated: 로그인함
 * - anonymous: 로그인 안 함 (확인 결과 401, 또는 로그아웃함, 또는 API가 401을 줌)
 */
export type AuthState =
  { status: 'unknown' } | { status: 'authenticated'; username: string } | { status: 'anonymous' }

// 앱 전체가 함께 보는 상태가 이것 하나라 Pinia 없이 모듈 변수로 둔다 (flash.ts와 같은 방식).
const state = ref<AuthState>({ status: 'unknown' })
let checking: Promise<AuthState> | null = null

/** 화면에서 읽기만 하는 로그인 상태 */
export const authState = readonly(state)

/**
 * 로그인 여부를 서버에 확인한다(GET /api/auth/me). 이미 알면 묻지 않는다.
 * 동시에 여러 번 불러도 요청은 하나다.
 *
 * 401이 아닌 이유로 실패하면(서버 꺼짐 등) unknown으로 두고, 다음 화면 이동 때 다시 묻는다.
 * 그동안 화면은 열리고, 각 화면이 자기 요청의 오류("서버에 연결할 수 없음, 다시 시도")를 보여 준다.
 */
export function ensureAuthChecked(): Promise<AuthState> {
  if (state.value.status !== 'unknown') {
    return Promise.resolve(state.value)
  }
  checking ??= fetchCurrentUser()
    .then((user) => {
      state.value = { status: 'authenticated', username: user.username }
      return state.value
    })
    .catch((error: unknown) => {
      if (error instanceof ApiError && error.status === 401) {
        state.value = { status: 'anonymous' }
      }
      return state.value
    })
    .finally(() => {
      checking = null
    })
  return checking
}

export function setAuthenticated(username: string): void {
  state.value = { status: 'authenticated', username }
}

export function setLoggedOut(): void {
  state.value = { status: 'anonymous' }
}

/** 처음(확인 전) 상태로. 테스트가 쓴다 */
export function resetAuth(): void {
  state.value = { status: 'unknown' }
  checking = null
}
