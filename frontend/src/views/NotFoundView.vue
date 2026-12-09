<template>
  <div class="not-found">
    <h2 tabindex="-1">페이지를 찾을 수 없습니다</h2>
    <RouterLink to="/">기사 목록으로</RouterLink>
  </div>
</template>

<style scoped>
.not-found {
  padding: 2rem 0;
  text-align: center;
  color: var(--color-muted);
}

h2 {
  margin: 0 0 0.5rem;
  font-size: 1rem;
  font-weight: 400;
}

a {
  color: var(--color-accent);
}
</style>
