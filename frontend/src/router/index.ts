import { createRouter, createWebHistory, type RouterHistory, type RouteRecordRaw } from 'vue-router'
import ItemsView from '@/views/ItemsView.vue'
import SourcesView from '@/views/SourcesView.vue'
import SourceFormView from '@/views/SourceFormView.vue'
import NotFoundView from '@/views/NotFoundView.vue'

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
  { path: '/:pathMatch(.*)*', name: 'not-found', component: NotFoundView },
]

/**
 * 테스트에서는 브라우저 주소창 대신 메모리 history(createMemoryHistory)를 넣어 만든다.
 *
 * 앱은 createWebHistory: 주소가 /sources처럼 깔끔하다(#/sources가 아님). 대신 서버가 /sources 같은
 * 화면 주소 요청에도 index.html을 돌려줘야 한다(SPA fallback). Vite 개발 서버는 이미 그렇게 하고,
 * 배포할 때는 배포 방식에 맞게 설정해야 한다 (frontend/CLAUDE.md "나중에 정할 것").
 */
export function createAppRouter(
  history: RouterHistory = createWebHistory(import.meta.env.BASE_URL),
) {
  return createRouter({ history, routes })
}
