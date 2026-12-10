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

/**
 * 주소의 켜고 끄는 조건(예: ?bookmarked=true)을 읽는다. 정확히 "true"일 때만 켜짐.
 * 서버는 "yes", "1" 같은 표기도 받지만 화면이 만드는 주소는 "true"뿐이라, 그 밖의 값은 "없음"으로 보고 주소에서 지운다.
 */
export function parseFlag(value: LocationQueryValue | LocationQueryValue[] | undefined): boolean {
  const first = Array.isArray(value) ? value[0] : value
  return first === 'true'
}
