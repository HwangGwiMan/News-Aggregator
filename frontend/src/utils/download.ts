/**
 * Content-Disposition 헤더에서 파일 이름을 읽는다. 없거나 읽을 수 없으면 null.
 * - `filename*=UTF-8''…`(RFC 6266/5987, 퍼센트 인코딩)이 있으면 그것을, 없으면 `filename="…"`/`filename=…`
 * - 경로 구분자(`/`, `\`)가 든 이름은 쓰지 않는다 (브라우저도 거르지만, 받은 값을 그대로 믿지 않는다)
 */
export function filenameFromContentDisposition(header: string | null): string | null {
  if (header === null) return null
  const extended = /filename\*\s*=\s*UTF-8''([^;]+)/iu.exec(header)
  if (extended) {
    try {
      return safeName(decodeURIComponent(extended[1]!.trim()))
    } catch {
      // 잘못된 퍼센트 인코딩이면 아래의 일반 filename으로
    }
  }
  const plain = /filename\s*=\s*(?:"((?:[^"\\]|\\.)*)"|([^;\s]+))/iu.exec(header)
  if (!plain) return null
  const quoted = plain[1]
  return safeName(quoted !== undefined ? quoted.replace(/\\(.)/gu, '$1') : plain[2]!)
}

function safeName(name: string): string | null {
  const trimmed = name.trim()
  return trimmed === '' || /[/\\]/u.test(trimmed) ? null : trimmed
}

/**
 * 받은 파일을 내려받게 한다: 임시 주소(object URL)를 만든 `<a download>`를 눌러 브라우저의 다운로드로 넘긴다.
 * 임시 주소는 다음 작업에서 해제한다(누른 직후 바로 해제하면 다운로드가 시작되기 전에 사라질 수 있다).
 */
export function saveBlob(blob: Blob, filename: string): void {
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = filename
  link.style.display = 'none'
  document.body.append(link)
  link.click()
  link.remove()
  setTimeout(() => URL.revokeObjectURL(url), 0)
}
