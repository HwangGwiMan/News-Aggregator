import { test as base } from '@playwright/test'
import { FakeApi } from './fakeApi'

/**
 * 테스트마다 새 가짜 API(`api`)를 페이지에 붙인다. 테스트는 `api`의 데이터·로그인 상태를 정한 뒤 page.goto 한다.
 * (요청을 받을 때 그때의 상태로 답하므로 goto 전에만 정하면 된다)
 *
 * `auto`: 테스트가 `api`를 받지 않아도 붙인다. Playwright fixture는 받는 테스트에서만 만들어지므로,
 * 없으면 그런 테스트의 /api 요청이 `vite preview`의 프록시를 거쳐 실제 백엔드(8080)로 나간다.
 */
export const test = base.extend<{ api: FakeApi }>({
  api: [
    async ({ page }, use) => {
      const api = new FakeApi()
      await api.install(page)
      await use(api)
    },
    { auto: true },
  ],
})

export { expect } from '@playwright/test'
