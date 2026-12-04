<template>
  <div class="not-found">
    <p>페이지를 찾을 수 없습니다.</p>
    <RouterLink to="/">기사 목록으로</RouterLink>
  </div>
</template>

<style scoped>
.not-found {
  padding: 2rem 0;
  text-align: center;
  color: var(--color-muted);
}

a {
  color: var(--color-accent);
}
</style>
