import { defineConfig, devices } from '@playwright/test'

// 실제 브라우저 테스트(e2e/). 백엔드 없이 가짜 API(e2e/support/fakeApi.ts)로 돌린다.
// 개발 서버가 아니라 빌드 결과(vite preview)를 띄워 배포될 모습에 가깝게 확인한다.

// vite preview의 기본 포트(4173)와 겹치지 않게 따로 둔다. 손으로 띄워 둔 옛 빌드를 테스트하지 않도록
// 이미 떠 있는 서버를 쓰지 않는다(reuseExistingServer: false) — 포트가 차 있으면 바로 실패한다.
const PORT = 4174

export default defineConfig({
  testDir: './e2e',
  // CI에서 test.only가 남아 있으면 실패 (나머지 테스트가 조용히 빠지지 않게)
  forbidOnly: !!process.env.CI,
  // 실패한 테스트를 다시 돌리지 않는다. 가끔 실패하는 테스트가 가려지기 때문
  retries: 0,
  reporter: process.env.CI ? [['list'], ['html', { open: 'never' }]] : 'list',
  use: {
    baseURL: `http://localhost:${PORT}`,
    // 시각 표시가 브라우저 시간대·언어를 따르므로 고정한다
    locale: 'ko-KR',
    timezoneId: 'Asia/Seoul',
    // trace는 기록 비용이 커서 끈다. 실패 원인을 볼 때만 --trace on으로 다시 돌린다
    trace: 'off',
    screenshot: 'only-on-failure',
  },
  projects: [
    {
      name: 'chromium',
      use: {
        ...devices['Desktop Chrome'],
        // 설치한 브라우저 대신 쓸 Chromium 실행 파일 (브라우저를 따로 설치해 둔 환경용). 보통은 비워 둔다
        launchOptions: { executablePath: process.env.PLAYWRIGHT_CHROMIUM_PATH || undefined },
      },
    },
  ],
  webServer: {
    command: 'npm run e2e:serve',
    url: `http://localhost:${PORT}`,
    reuseExistingServer: false,
    timeout: 120_000,
  },
})
