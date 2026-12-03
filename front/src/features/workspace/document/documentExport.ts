import type { Editor } from '@tiptap/react'
import DOMPurify from 'dompurify'
import {
  buildExportBaseName,
  buildExportFileName,
  type DocumentExportFormat,
} from './exportFilename'
import { tiptapJsonToMarkdown } from './tiptapToMarkdown'
import { tiptapJsonToPlainText } from './tiptapToPlainText'
import { isSafeHttpUrl } from './urlSafety'

export type { DocumentExportFormat }

export interface DocumentExportOption {
  format: DocumentExportFormat
  label: string
}

export const DOCUMENT_EXPORT_OPTIONS: readonly DocumentExportOption[] = [
  { format: 'pdf', label: 'PDF(.pdf)' },
  { format: 'txt', label: '텍스트(.txt)' },
  { format: 'md', label: '마크다운(.md)' },
]

export const PDF_POPUP_BLOCKED_MESSAGE =
  '팝업이 차단되어 PDF를 만들지 못했어요. 브라우저 팝업을 허용해 주세요'

export type DocumentExportResult =
  { ok: true } | { ok: false; reason: 'editor-not-ready' | 'popup-blocked' }

const PRINT_ALLOWED_TAGS = [
  'p',
  'h1',
  'h2',
  'h3',
  'ul',
  'ol',
  'li',
  'label',
  'input',
  'div',
  'pre',
  'code',
  'blockquote',
  'hr',
  'br',
  'strong',
  'b',
  'em',
  'i',
  'u',
  's',
  'del',
  'a',
  'span',
]

const PRINT_ALLOWED_ATTR = [
  'href',
  'target',
  'rel',
  'data-type',
  'data-checked',
  'type',
  'checked',
  'disabled',
  'start',
  'class',
]

const PRINT_STYLES = `
@page {
  size: A4;
  margin: 18mm 16mm;
}
* {
  box-sizing: border-box;
}
body {
  margin: 0;
  color: #1f1f24;
  background: #ffffff;
  font-family: 'Noto Sans KR', 'Apple SD Gothic Neo', 'Malgun Gothic', system-ui, sans-serif;
  font-size: 14px;
  line-height: 1.7;
  word-break: break-word;
  -webkit-print-color-adjust: exact;
  print-color-adjust: exact;
}
.doc-sheet {
  max-width: 720px;
  margin: 0 auto;
  padding: 24px 20px 40px;
}
@media print {
  .doc-sheet {
    max-width: none;
    padding: 0;
  }
}
.doc-title {
  margin: 0 0 18px;
  padding-bottom: 12px;
  border-bottom: 1px solid #e7e7ea;
  font-size: 24px;
  line-height: 1.35;
  font-weight: 700;
}
.doc-body > * + * {
  margin-top: 0.6em;
}
.doc-body p {
  margin: 0;
}
.doc-body h1,
.doc-body h2,
.doc-body h3 {
  margin: 1.15em 0 0.35em;
  font-weight: 700;
  break-after: avoid;
}
.doc-body h1 {
  font-size: 22px;
  line-height: 1.35;
}
.doc-body h2 {
  font-size: 18px;
  line-height: 1.4;
}
.doc-body h3 {
  font-size: 15px;
  line-height: 1.45;
}
.doc-body h1:first-child,
.doc-body h2:first-child,
.doc-body h3:first-child {
  margin-top: 0;
}
.doc-body ul:not([data-type='taskList']) {
  margin: 0.4em 0;
  padding-left: 1.5em;
  list-style-type: disc;
}
.doc-body ul:not([data-type='taskList']) ul:not([data-type='taskList']) {
  list-style-type: circle;
}
.doc-body ul:not([data-type='taskList']) ul:not([data-type='taskList']) ul:not([data-type='taskList']) {
  list-style-type: square;
}
.doc-body ol {
  margin: 0.4em 0;
  padding-left: 1.5em;
  list-style-type: decimal;
}
.doc-body li > p {
  margin: 0;
}
.doc-body li > ul,
.doc-body li > ol {
  margin-top: 0.25em;
}
.doc-body ul[data-type='taskList'] {
  margin: 0.4em 0;
  padding-left: 0;
  list-style: none;
}
.doc-body ul[data-type='taskList'] ul[data-type='taskList'] {
  padding-left: 1.5em;
  margin-top: 0.25em;
}
.doc-body ul[data-type='taskList'] li {
  display: flex;
  align-items: flex-start;
  gap: 0.5em;
}
.doc-body ul[data-type='taskList'] li > label {
  display: inline-flex;
  flex-shrink: 0;
  align-items: center;
  margin-top: 0.28em;
}
.doc-body ul[data-type='taskList'] li > label input[type='checkbox'] {
  width: 14px;
  height: 14px;
  margin: 0;
  accent-color: #2f6feb;
}
.doc-body ul[data-type='taskList'] li > div {
  flex: 1 1 auto;
  min-width: 0;
}
.doc-body ul[data-type='taskList'] li[data-checked='true'] > div > p {
  text-decoration: line-through;
  color: #6b7280;
}
.doc-body a {
  color: #2f6feb;
  text-decoration: underline;
  text-underline-offset: 2px;
}
.doc-body code {
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  font-size: 0.9em;
  background: #f2f2f5;
  border-radius: 4px;
  padding: 0.1em 0.35em;
}
.doc-body pre {
  margin: 0.6em 0;
  padding: 12px 14px;
  border: 1px solid #dddde1;
  border-radius: 8px;
  background: #f2f2f5;
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  font-size: 12.5px;
  line-height: 1.6;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  break-inside: avoid;
}
.doc-body pre code {
  padding: 0;
  background: transparent;
  border-radius: 0;
  font-size: inherit;
}
.doc-body blockquote {
  margin: 0.6em 0;
  padding-left: 14px;
  border-left: 3px solid #c4c4cc;
  color: #5b5f6b;
}
.doc-body hr {
  margin: 14px 0;
  border: 0;
  border-top: 1px solid #e7e7ea;
}
`

function escapeHtml(text: string): string {
  return text
    .replaceAll('&', '&amp;')
    .replaceAll('<', '&lt;')
    .replaceAll('>', '&gt;')
    .replaceAll('"', '&quot;')
    .replaceAll("'", '&#39;')
}

function downloadBlob(blob: Blob, fileName: string): void {
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = fileName
  link.style.display = 'none'
  document.body.appendChild(link)
  link.click()
  link.remove()
  window.setTimeout(() => {
    URL.revokeObjectURL(url)
  }, 1_000)
}

function sanitizeEditorHtmlForPrint(rawHtml: string): string {
  DOMPurify.addHook('afterSanitizeAttributes', (node) => {
    if (!(node instanceof Element)) return

    if (node.tagName === 'A') {
      const href = node.getAttribute('href') ?? ''
      if (isSafeHttpUrl(href)) {
        node.setAttribute('href', href.trim())
        node.setAttribute('target', '_blank')
        node.setAttribute('rel', 'noopener noreferrer nofollow')
      } else {
        node.removeAttribute('href')
        node.removeAttribute('target')
        node.removeAttribute('rel')
      }
      return
    }

    if (node.tagName === 'INPUT') {
      if (node.getAttribute('type') !== 'checkbox') {
        node.remove()
        return
      }
      node.setAttribute('disabled', '')
      const parentItem = node.closest('li')
      if (parentItem?.getAttribute('data-checked') === 'true') {
        node.setAttribute('checked', '')
      } else {
        node.removeAttribute('checked')
      }
    }
  })

  try {
    return DOMPurify.sanitize(rawHtml, {
      ALLOWED_TAGS: PRINT_ALLOWED_TAGS,
      ALLOWED_ATTR: PRINT_ALLOWED_ATTR,
      ALLOW_DATA_ATTR: false,
    })
  } finally {
    DOMPurify.removeHook('afterSanitizeAttributes')
  }
}

function buildPrintHtmlDocument(
  pageTitle: string,
  documentTitle: string,
  bodyHtml: string,
): string {
  return [
    '<!DOCTYPE html>',
    '<html lang="ko">',
    '<head>',
    '<meta charset="UTF-8">',
    '<meta name="viewport" content="width=device-width, initial-scale=1.0">',
    "<meta http-equiv=\"Content-Security-Policy\" content=\"default-src 'none'; style-src 'unsafe-inline'; img-src 'none'; script-src 'none';\">",
    `<title>${escapeHtml(pageTitle)}</title>`,
    `<style>${PRINT_STYLES}</style>`,
    '</head>',
    '<body>',
    '<main class="doc-sheet">',
    `<h1 class="doc-title">${escapeHtml(documentTitle)}</h1>`,
    `<article class="doc-body">${bodyHtml}</article>`,
    '</main>',
    '</body>',
    '</html>',
  ].join('\n')
}

function exportAsPdf(editor: Editor, title: string, now: Date): DocumentExportResult {
  // 팝업 차단을 피하려면 반드시 사용자 클릭 이벤트 안에서 동기적으로 window.open을 호출해야 한다
  const printWindow = window.open('', '_blank')
  if (!printWindow) {
    return { ok: false, reason: 'popup-blocked' }
  }
  printWindow.opener = null

  const baseName = buildExportBaseName(title, now)
  const displayTitle = title.trim() || '제목 없는 문서'
  const safeBodyHtml = sanitizeEditorHtmlForPrint(editor.getHTML())
  const htmlDoc = buildPrintHtmlDocument(baseName, displayTitle, safeBodyHtml)

  printWindow.document.open()
  printWindow.document.write(htmlDoc)
  printWindow.document.close()

  printWindow.addEventListener(
    'afterprint',
    () => {
      printWindow.close()
    },
    { once: true },
  )

  // 인쇄 창 자체는 CSP(script-src 'none')로 막혀 있으므로 부모 컨텍스트 타이머로 print()를 호출한다
  window.setTimeout(() => {
    if (printWindow.closed) return
    printWindow.focus()
    printWindow.print()
  }, 100)

  return { ok: true }
}

/**
 * DOC-13: 열린 Tiptap Editor 인스턴스의 최신 편집 내용을 PDF·TXT·MD로 내보낸다.
 */
export function exportDocument(
  editor: Editor | null,
  title: string,
  format: DocumentExportFormat,
  now = new Date(),
): DocumentExportResult {
  if (!editor || editor.isDestroyed) {
    return { ok: false, reason: 'editor-not-ready' }
  }

  if (format === 'txt') {
    const text = tiptapJsonToPlainText(editor.getJSON())
    const fileName = buildExportFileName(title, 'txt', now)
    // Windows 메모장 한글 깨짐 방지를 위해 UTF-8 BOM을 포함한다
    const blob = new Blob(['\uFEFF', text], { type: 'text/plain;charset=utf-8' })
    downloadBlob(blob, fileName)
    return { ok: true }
  }

  if (format === 'md') {
    const markdown = tiptapJsonToMarkdown(editor.getJSON())
    const fileName = buildExportFileName(title, 'md', now)
    // 마크다운 파서 호환성을 위해 BOM 없이 순수 UTF-8로 저장한다
    const blob = new Blob([markdown], { type: 'text/markdown;charset=utf-8' })
    downloadBlob(blob, fileName)
    return { ok: true }
  }

  return exportAsPdf(editor, title, now)
}
