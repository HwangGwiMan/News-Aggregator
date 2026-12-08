import { createRouter, createWebHistory, type RouterHistory, type RouteRecordRaw } from 'vue-router'
import { setUnauthorizedHandler } from '@/api/client'
import { ensureAuthChecked, setLoggedOut } from '@/composables/auth'
import { loginQuery, safeRedirect } from '@/utils/redirect'
import ItemsView from '@/views/ItemsView.vue'
import SourcesView from '@/views/SourcesView.vue'
import SourceFormView from '@/views/SourceFormView.vue'
import LoginView from '@/views/LoginView.vue'
import NotFoundView from '@/views/NotFoundView.vue'

declare module 'vue-router' {
  interface RouteMeta {
    /** 로그인하지 않아도 여는 화면 (로그인 화면) */
    public?: boolean
  }
}

export const routes: RouteRecordRaw[] = [
  // 기사 목록. 선택한 소스는 주소에 남긴다: /?sourceId=3
  { path: '/', name: 'items', component: ItemsView },
  // 소스 화면들을 /sources 아래에 묶는다. 등록/수정 화면에서도 상단 메뉴의 "소스 관리"가 활성으로 보인다.
  {
    path: '/sources',
    children: [
      { path: '', name: 'sources', component: SourcesView },
      { path: 'new', name: 'source-new', component: SourceFormView },
      { path: ':id/edit', name: 'source-edit', component: SourceFormView },
    ],
  },
  // 로그인한 뒤 돌아갈 주소는 ?redirect= (없으면 기사 목록)
  { path: '/login', name: 'login', component: LoginView, meta: { public: true } },
  { path: '/:pathMatch(.*)*', name: 'not-found', component: NotFoundView },
]

/**
 * 테스트에서는 브라우저 주소창 대신 메모리 history(createMemoryHistory)를 넣어 만든다.
 *
 * 앱은 createWebHistory: 주소가 /sources처럼 깔끔하다(#/sources가 아님). 대신 서버가 /sources 같은
 * 화면 주소 요청에도 index.html을 돌려줘야 한다(SPA fallback). Vite 개발 서버는 이미 그렇게 하고,
 * 배포 이미지에서는 Spring이 한다 (루트 CLAUDE.md "배포", SpaResourceConfig).
 *
 * 로그인:
 * - 화면을 옮기기 전에 로그인 여부를 확인하고(처음 한 번 GET /api/auth/me), 로그인 안 했으면 로그인 화면으로
 * - 쓰는 중에 API가 401을 주면(세션이 끝남) 지금 주소를 기억해 로그인 화면으로
 */
export function createAppRouter(
  history: RouterHistory = createWebHistory(import.meta.env.BASE_URL),
) {
  const router = createRouter({ history, routes })

  router.beforeEach(async (to) => {
    const auth = await ensureAuthChecked()
    if (to.meta.public) {
      // 이미 로그인했는데 로그인 화면으로 오면 돌아갈 곳으로 보낸다
      return to.name === 'login' && auth.status === 'authenticated'
        ? safeRedirect(to.query.redirect)
        : true
    }
    // 확인하지 못했으면(unknown, 서버 꺼짐 등) 화면을 연다. 화면의 API 요청이 401이면 아래 처리로 로그인 화면에 간다.
    if (auth.status === 'anonymous') {
      return { name: 'login', query: loginQuery(to.fullPath) }
    }
    return true
  })

  setUnauthorizedHandler(() => {
    setLoggedOut()
    const current = router.currentRoute.value
    if (current.meta.public) return
    // replace: 뒤로 가기 기록에 로그인 화면을 남기지 않는다. 로그인하면 다시 replace로 원래 화면이 된다.
    void router.replace({ name: 'login', query: loginQuery(current.fullPath) })
  })

  return router
}
