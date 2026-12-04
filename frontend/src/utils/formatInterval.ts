/** 수집 주기(분)를 읽기 쉬운 문자열로. 예: 30 → "30분", 90 → "1시간 30분", 1440 → "1일" */
export function formatInterval(minutes: number): string {
  if (minutes >= 1440 && minutes % 1440 === 0) {
    return `${minutes / 1440}일`
  }
  const hours = Math.floor(minutes / 60)
  const rest = minutes % 60
  if (hours === 0) return `${rest}분`
  return rest === 0 ? `${hours}시간` : `${hours}시간 ${rest}분`
}
