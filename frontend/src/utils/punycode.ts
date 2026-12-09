/**
 * Punycode(RFC 3492) 디코딩: "bj0bj06e" → "한글".
 *
 * 한글 도메인은 DNS에 ASCII로만 실을 수 있어서, 호스트 라벨마다 punycode로 바꾸고 앞에 "xn--"를 붙인다.
 * 브라우저에는 반대 방향(유니코드 → punycode, `new URL()`)만 있고 이 방향의 API가 없어 직접 구현한다.
 * 화면 표시에만 쓰므로 디코딩만 둔다. "xn--"를 떼는 것은 부르는 쪽(`utils/displayUrl.ts`)이 한다.
 *
 * 잘못된 입력(허용되지 않는 글자, 끝나지 않은 숫자, 값 넘침)이면 null.
 *
 * 값 넘침: 명세는 32비트 정수를 기준으로 넘침을 검사하지만, 여기서는 "JS 수가 정확한 정수인지"와
 * "결과 글자가 유니코드 범위(U+10FFFF) 안인지"만 본다. 32비트를 넘는 값은 결과 글자도 범위를 넘어 함께 거절된다.
 * 둘이 갈리는 것은 2천 글자가 넘는 입력뿐이고, 도메인 라벨은 63자까지다.
 */

// RFC 3492 5절 "Parameter values for Punycode"
const BASE = 36
const T_MIN = 1
const T_MAX = 26
const SKEW = 38
const DAMP = 700
const INITIAL_BIAS = 72
const INITIAL_N = 0x80
const DELIMITER = '-'
const MAX_CODE_POINT = 0x10ffff

/**
 * 글자 하나를 숫자(0~35)로. a~z(대소문자 무시) = 0~25, 0~9 = 26~35.
 * 아니면 BASE(= 잘못된 글자). 입력이 끝나 빈 글자를 받아도(charCodeAt이 NaN) BASE
 */
function digitOf(char: string): number {
  const code = char.charCodeAt(0)
  if (code >= 0x30 && code <= 0x39) return code - 0x30 + 26 // 0-9
  if (code >= 0x41 && code <= 0x5a) return code - 0x41 // A-Z
  if (code >= 0x61 && code <= 0x7a) return code - 0x61 // a-z
  return BASE
}

/** 6.1절 bias 조정: 다음 숫자들의 자리 기준(threshold)을 정한다 */
function adapt(delta: number, numPoints: number, firstTime: boolean): number {
  let d = firstTime ? Math.floor(delta / DAMP) : Math.floor(delta / 2)
  d += Math.floor(d / numPoints)
  let k = 0
  while (d > ((BASE - T_MIN) * T_MAX) / 2) {
    d = Math.floor(d / (BASE - T_MIN))
    k += BASE
  }
  return k + Math.floor(((BASE - T_MIN + 1) * d) / (d + SKEW))
}

/** 6.2절 디코딩 절차 */
export function decodePunycode(input: string): string | null {
  // 마지막 구분자 앞은 ASCII 글자 그대로(basic code point). 구분자가 맨 앞이면 구분자가 아니라 숫자 자리로 본다.
  const delimiterAt = input.lastIndexOf(DELIMITER)
  const output: number[] = []
  for (let j = 0; j < Math.max(delimiterAt, 0); j++) {
    const code = input.charCodeAt(j)
    if (code >= 0x80) return null
    output.push(code)
  }

  let n = INITIAL_N
  let i = 0
  let bias = INITIAL_BIAS
  let pos = delimiterAt > 0 ? delimiterAt + 1 : 0
  while (pos < input.length) {
    // 가변 길이 정수 하나를 읽는다 (36진수, 자리마다 기준이 다름). 이 값이 "어디에 무슨 글자를 넣을지"를 담는다.
    const oldI = i
    let w = 1
    for (let k = BASE; ; k += BASE) {
      // 숫자가 끝나지 않았는데 입력이 끝나면 빈 글자 → 잘못된 글자
      const digit = digitOf(input.charAt(pos++))
      if (digit >= BASE) return null
      i += digit * w
      // 2^53을 넘으면 정확한 정수가 아니다. w가 Infinity가 되면 0 × Infinity = NaN이 되어 아래 범위 검사도 통과해 버린다
      if (!Number.isSafeInteger(i)) return null
      const t = k <= bias ? T_MIN : k >= bias + T_MAX ? T_MAX : k - bias
      if (digit < t) break
      w *= BASE - t
    }
    const length = output.length + 1
    bias = adapt(i - oldI, length, oldI === 0)
    n += Math.floor(i / length)
    i %= length
    if (n > MAX_CODE_POINT) return null
    output.splice(i, 0, n)
    i++
  }
  return String.fromCodePoint(...output)
}
