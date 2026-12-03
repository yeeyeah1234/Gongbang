export type DocumentExportFormat = 'pdf' | 'txt' | 'md'

// 서버 시간 기준(KST)과 동일하게 UTC+9 오프셋으로 오늘 날짜를 계산한다 (AGENTS 2-4)
const KST_OFFSET_MS = 9 * 60 * 60 * 1000
const INVALID_FILENAME_CHARS = /[\\/:*?"<>|]/g
const DEFAULT_DOCUMENT_TITLE = '제목 없는 문서'

function replaceControlChars(value: string): string {
  let result = ''
  for (const ch of value) {
    result += ch.charCodeAt(0) < 0x20 ? '_' : ch
  }
  return result
}

export function formatKstDateCompact(now = new Date()): string {
  return new Date(now.getTime() + KST_OFFSET_MS).toISOString().slice(0, 10).replaceAll('-', '')
}

/**
 * DOC-13 ②: 파일 이름에 사용할 수 없는 문자(\/:*?"<>|)와 제어문자를 _로 바꾼다.
 * 비어 있는 제목은 기본 제목으로 대체한다.
 */
export function sanitizeExportTitle(title: string): string {
  const sanitized = replaceControlChars(title).replace(INVALID_FILENAME_CHARS, '_').trim()
  return sanitized.length > 0 ? sanitized : DEFAULT_DOCUMENT_TITLE
}

/** 확장자 없는 기본 파일명: 「문서제목_YYYYMMDD」 (PDF 인쇄 창 제목으로도 사용) */
export function buildExportBaseName(title: string, now = new Date()): string {
  return `${sanitizeExportTitle(title)}_${formatKstDateCompact(now)}`
}

/** DOC-13 ②: 「문서제목_YYYYMMDD.확장자」 */
export function buildExportFileName(
  title: string,
  extension: DocumentExportFormat,
  now = new Date(),
): string {
  return `${buildExportBaseName(title, now)}.${extension}`
}
