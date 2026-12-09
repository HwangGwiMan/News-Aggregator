<script setup lang="ts">
import { computed, nextTick, onScopeDispose, ref, watchEffect } from 'vue'
import { START_LOCATION, useRoute, useRouter } from 'vue-router'
import { describeError } from '@/api/client'
import { logout } from '@/api/auth'
import { authState, setLoggedOut } from '@/composables/auth'
import { documentTitle } from '@/utils/pageTitle'

const route = useRoute()
const router = useRouter()

// 로그인 화면에서는 메뉴를 숨긴다: 눌러 봐야 다시 로그인 화면으로 온다.
const showMenu = computed(() => !route.meta.public)
const username = computed(() =>
  authState.value.status === 'authenticated' ? authState.value.username : null,
)

// 탭 제목: SPA는 화면이 바뀌어도 페이지를 새로 읽지 않으므로 직접 바꾼다 (탭·방문 기록·북마크에서 구분되게).
const title = computed(() => {
  const meta = route.meta.title
  return documentTitle(typeof meta === 'function' ? meta(route) : meta)
})
watchEffect(() => {
  document.title = title.value
})

/**
 * 다른 화면(경로)으로 옮기면 새 화면의 제목(h2)으로 포커스를 옮긴다. SPA는 화면이 바뀌어도 포커스가
 * 누른 링크(또는 사라진 링크 자리)에 남아, 키보드는 메뉴에서 다시 시작하고 화면 낭독기는 새 화면을 알리지 않는다.
 * - 쿼리만 바뀌면(검색, 필터, 뒤로 가기로 이전 검색) 옮기지 않는다. 입력하던 위치를 빼앗지 않게
 * - 첫 진입(페이지를 새로 읽음)에는 옮기지 않는다. 브라우저 기본 동작대로 문서 처음부터.
 *   앱은 첫 이동(START_LOCATION → 주소)이 끝나기 전에 그려지므로, 경로가 바뀌었는지만 보면 첫 진입도 걸린다
 * - 새 화면이 그려질 때 스스로 포커스를 옮겼으면(로그인 아이디 칸, 저장 안내) 그대로 둔다
 */
const mainEl = ref<HTMLElement>()
const removeAfterEach = router.afterEach(async (to, from, failure) => {
  if (failure || from === START_LOCATION || to.path === from.path) return
  // 새 화면이 그려지고 그 화면의 onMounted(스스로 옮기는 포커스)까지 끝난 뒤
  await nextTick()
  const main = mainEl.value
  if (!main || main.contains(document.activeElement)) return
  const heading = main.querySelector<HTMLElement>('h2')
  heading?.focus()
  // 제목이 없거나 포커스를 받지 못하면(tabindex가 없음) 본문으로
  if (!heading || document.activeElement !== heading) main.focus()
})
onScopeDispose(removeAfterEach)

/** "본문으로 건너뛰기": 주소에 #main을 붙이지 않고(라우터가 이동으로 보지 않게) 포커스만 옮긴다 */
function skipToMain(): void {
  mainEl.value?.focus()
}

const loggingOut = ref(false)
const logoutError = ref<string | null>(null)

async function doLogout(): Promise<void> {
  if (loggingOut.value) return
  loggingOut.value = true
  logoutError.value = null
  try {
    await logout()
    setLoggedOut()
    await router.push({ name: 'login' })
  } catch (e) {
    // 실패하면 서버의 세션이 그대로라 로그인 상태로 남는다. 화면도 그대로 두고 알린다.
    logoutError.value = `로그아웃하지 못했습니다. ${describeError(e)}`
  } finally {
    loggingOut.value = false
  }
}
</script>

<template>
  <!-- 로그인 화면은 메뉴가 없어 건너뛸 것이 없다 -->
  <a v-if="showMenu" href="#main" class="skip-link" @click.prevent="skipToMain"
    >본문으로 건너뛰기</a
  >
  <header class="app-header">
    <h1><RouterLink to="/">News Aggregator</RouterLink></h1>
    <div v-if="showMenu" class="menu">
      <!-- RouterLink는 지금 화면의 링크에 aria-current="page"를 붙인다. 화면 낭독기도 현재 위치를 알 수 있다. -->
      <nav aria-label="주 메뉴">
        <RouterLink to="/">기사</RouterLink>
        <RouterLink to="/sources">소스 관리</RouterLink>
      </nav>
      <div v-if="username !== null" class="account">
        <span class="username" title="로그인한 아이디">{{ username }}</span>
        <button type="button" :disabled="loggingOut" @click="doLogout">
          {{ loggingOut ? '로그아웃 중…' : '로그아웃' }}
        </button>
      </div>
    </div>
  </header>
  <p v-if="logoutError" class="logout-error" role="alert">{{ logoutError }}</p>
  <!-- tabindex="-1": 건너뛰기 링크와 화면 이동이 포커스를 옮길 수 있게 (Tab 순서에는 넣지 않음) -->
  <main id="main" ref="mainEl" tabindex="-1">
    <RouterView />
  </main>
</template>

<style scoped>
/* 평소에는 숨기고 Tab으로 포커스를 받으면 보인다 */
.skip-link {
  position: absolute;
  top: 0.5rem;
  left: 0.5rem;
  z-index: 10;
  padding: 0.4rem 0.8rem;
  color: var(--color-text);
  background: var(--color-surface);
  border: 2px solid var(--color-accent);
  border-radius: 6px;
  transform: translateY(-200%);
}

.skip-link:focus {
  transform: none;
}

.app-header {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.75rem;
  padding: 1.25rem 0 0.75rem;
  border-bottom: 2px solid var(--color-border);
}

h1 {
  margin: 0;
  font-size: 1.4rem;
}

h1 a {
  color: inherit;
  text-decoration: none;
}

.menu {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.75rem 1.5rem;
}

nav {
  display: flex;
  gap: 1rem;
}

nav a {
  color: var(--color-muted);
  text-decoration: none;
  padding-bottom: 0.15rem;
  border-bottom: 2px solid transparent;
}

nav a:hover {
  color: var(--color-text);
}

/* aria-current: 지금 화면. router-link-active: 그 아래 화면(/sources/new 등)에서 "소스 관리" */
nav a[aria-current='page'],
nav a.router-link-active {
  color: var(--color-text);
  font-weight: 600;
  border-bottom-color: var(--color-accent);
}

.account {
  display: flex;
  align-items: center;
  gap: 0.5rem;
  font-size: 0.9rem;
  color: var(--color-muted);
}

.username {
  max-width: 10rem;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.account button {
  padding: 0.2rem 0.6rem;
  font: inherit;
  color: inherit;
  background: var(--color-surface);
  border: 1px solid var(--color-border);
  border-radius: 6px;
  cursor: pointer;
}

.account button:disabled {
  cursor: default;
  opacity: 0.6;
}

.logout-error {
  margin: 0.5rem 0 0;
  color: var(--color-error);
}
</style>
