/**
 * 다음 화면에 한 번만 보여 줄 안내 ("'경향' 소스를 등록했습니다." 등).
 * 저장한 화면이 setFlash 후 이동하고, 도착한 화면이 takeFlash로 꺼내 보여 준다. 꺼내면 지워진다.
 *
 * 주소(?saved=)나 history.state에 넣지 않는 이유: 그러면 새로 고침이나 뒤로 가기 때 같은 안내가 다시 뜬다.
 * 모듈 변수는 페이지를 새로 읽으면 사라지므로 "방금 한 일"에만 붙는다.
 */
let pending: string | null = null

export function setFlash(message: string): void {
  pending = message
}

export function takeFlash(): string | null {
  const message = pending
  pending = null
  return message
}
