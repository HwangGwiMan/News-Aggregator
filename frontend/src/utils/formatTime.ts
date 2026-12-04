/**
 * 서버의 UTC ISO-8601 시각을 화면용 문자열로 바꾼다. 예: "2026. 12. 4. 오전 10:00"
 *
 * 시간대를 따로 주지 않으면 브라우저(사용자 컴퓨터)의 시간대를 쓴다.
 * 서버는 UTC로만 주고 변환은 화면에서 하기로 했으므로(루트 CLAUDE.md), 변환은 이 함수 한 곳에서만 한다.
 *
 * @param timeZone 테스트에서 결과를 고정할 때만 넘긴다 (예: "Asia/Seoul")
 */
export function formatDateTime(iso: string, timeZone?: string): string {
  return new Intl.DateTimeFormat('ko-KR', {
    dateStyle: 'medium',
    timeStyle: 'short',
    timeZone,
  }).format(new Date(iso))
}
