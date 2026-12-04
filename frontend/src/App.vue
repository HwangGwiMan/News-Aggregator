<script setup lang="ts"></script>

<template>
  <header class="app-header">
    <h1><RouterLink to="/">News Aggregator</RouterLink></h1>
    <!-- RouterLink는 지금 화면의 링크에 aria-current="page"를 붙인다. 화면 낭독기도 현재 위치를 알 수 있다. -->
    <nav aria-label="주 메뉴">
      <RouterLink to="/">기사</RouterLink>
      <RouterLink to="/sources">소스 관리</RouterLink>
    </nav>
  </header>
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
</style>
