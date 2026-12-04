import { fileURLToPath, URL } from 'node:url'

import { defineConfig, type ProxyOptions } from 'vite'
import vue from '@vitejs/plugin-vue'
import vueDevTools from 'vite-plugin-vue-devtools'

// 개발 서버(npm run dev)와 빌드 결과 미리보기(npm run preview)에서 /api 요청을 Spring(8080)으로 넘긴다.
// 브라우저는 화면과 API가 같은 출처(localhost:5173)라고 보므로 백엔드에 CORS 설정이 필요 없다.
const apiProxy: Record<string, ProxyOptions> = {
  '/api': { target: 'http://localhost:8080' },
}

// https://vite.dev/config/
export default defineConfig({
  plugins: [vue(), vueDevTools()],
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url)),
    },
  },
  server: { proxy: apiProxy },
  preview: { proxy: apiProxy },
})
