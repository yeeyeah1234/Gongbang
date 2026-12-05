/** JavaScript UTF-16 `.length` 대신 백엔드 `codePointCount`·MySQL `VARCHAR` 기준으로 글자 수를 센다. */
export function countCodePoints(text: string): number {
  return Array.from(text).length
}
