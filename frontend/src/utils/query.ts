import type { LocationQueryValue } from 'vue-router'

/**
 * 주소의 쿼리 값(예: ?sourceId=3)을 양의 정수로 읽는다. 아니면 null.
 *
 * 주소는 사용자가 직접 고칠 수 있으므로 믿지 않는다. "abc", "-1", "1.5", "3abc" 같은 값을 그대로 서버에 보내면
 * 400 오류 화면만 보이게 되므로, 잘못된 값은 "없음"으로 본다.
 * 같은 이름이 여러 번 오면(?sourceId=1&sourceId=2) 첫 번째 값을 쓴다.
 */
export function parsePositiveInt(
  value: LocationQueryValue | LocationQueryValue[] | undefined,
): number | null {
  const first = Array.isArray(value) ? value[0] : value
  if (typeof first !== 'string' || !/^[1-9]\d*$/.test(first)) {
    return null
  }
  const number = Number(first)
  // 자바스크립트 숫자로 정확히 표현할 수 없을 만큼 크면 다른 id로 바뀌어 버리므로 거부한다.
  return Number.isSafeInteger(number) ? number : null
}
