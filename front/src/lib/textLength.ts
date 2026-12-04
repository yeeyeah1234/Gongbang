/** JavaScript UTF-16 `.length` 대신 백엔드 `codePointCount`·MySQL `VARCHAR` 기준으로 글자 수를 센다. */
export function countCodePoints(text: string): number {
  return Array.from(text).length
}

/** 코드포인트 상한 `max`를 넘는 입력을 안전하게 잘라낸다 (이모지 반토막 방지). */
export function clampCodePoints(text: string, max: number): string {
  const chars = Array.from(text)
  return chars.length > max ? chars.slice(0, max).join('') : text
}
