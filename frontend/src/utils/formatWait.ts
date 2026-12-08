/**
 * 기다릴 시간(초)을 "30초", "약 15분"처럼. 분 단위는 올림한다: 안내보다 일찍 다시 시도해 또 막히지 않게.
 * 로그인 시도 초과(429)의 Retry-After를 보여 줄 때 쓴다.
 */
export function formatWait(seconds: number): string {
  if (seconds < 60) {
    return `${Math.max(seconds, 1)}초`
  }
  return `약 ${Math.ceil(seconds / 60)}분`
}
