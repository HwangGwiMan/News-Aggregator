<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { describeError } from '@/api/client'
import { logout } from '@/api/auth'
import { authState, setLoggedOut } from '@/composables/auth'

const route = useRoute()
const router = useRouter()

// 로그인 화면에서는 메뉴를 숨긴다: 눌러 봐야 다시 로그인 화면으로 온다.
const showMenu = computed(() => !route.meta.public)
const username = computed(() =>
  authState.value.status === 'authenticated' ? authState.value.username : null,
)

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
  <main>
    <RouterView />
  </main>
</template>

<style scoped>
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
