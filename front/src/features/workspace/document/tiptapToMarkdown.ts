import type { JSONContent } from '@tiptap/core'
import { isSafeHttpUrl } from './urlSafety'

type TiptapMark = NonNullable<JSONContent['marks']>[number]

const LIST_NODE_TYPES = new Set(['bulletList', 'orderedList', 'taskList'])

// 일반 텍스트에서 인라인 마크다운 문법과 HTML 태그로 오인될 문자를 이스케이프한다
function escapeMarkdownText(text: string): string {
  return text
    .replaceAll('\\', '\\\\')
    .replaceAll('`', '\\`')
    .replaceAll('*', '\\*')
    .replaceAll('_', '\\_')
    .replaceAll('~', '\\~')
    .replaceAll('[', '\\[')
    .replaceAll(']', '\\]')
    .replaceAll('<', '&lt;')
    .replaceAll('>', '&gt;')
}

// 줄 시작에서만 블록 문법(제목·목록)으로 오인되는 패턴을 이스케이프한다
function escapeLineStartSyntax(text: string): string {
  if (/^\s*#{1,6}(?:\s|$)/.test(text)) {
    return text.replace(/^(\s*)(#{1,6})(?=\s|$)/, '$1\\$2')
  }
  if (/^\s*[-+]\s/.test(text)) {
    return text.replace(/^(\s*)([-+])(\s)/, '$1\\$2$3')
  }
  if (/^\s*\d+\.\s/.test(text)) {
    return text.replace(/^(\s*)(\d+)\.(\s)/, '$1$2\\.$3')
  }
  return text
}

function getMaxBacktickRun(text: string): number {
  let max = 0
  let current = 0
  for (const ch of text) {
    if (ch === '`') {
      current += 1
      if (current > max) max = current
    } else {
      current = 0
    }
  }
  return max
}

function wrapInlineCode(rawText: string): string {
  const fence = '`'.repeat(getMaxBacktickRun(rawText) + 1)
  const needsPadding =
    rawText.startsWith('`') ||
    rawText.endsWith('`') ||
    (rawText.startsWith(' ') && rawText.endsWith(' ') && rawText.trim().length > 0)
  return needsPadding ? `${fence} ${rawText} ${fence}` : `${fence}${rawText}${fence}`
}

function encodeMarkdownHref(href: string): string {
  return href
    .replaceAll('\\', '%5C')
    .replaceAll('(', '%28')
    .replaceAll(')', '%29')
    .replaceAll(' ', '%20')
}

function formatTextNode(node: JSONContent, atLineStart: boolean): string {
  const rawText = node.text ?? ''
  if (rawText.length === 0) return ''

  const marks: TiptapMark[] = node.marks ?? []
  const hasCode = marks.some((mark) => mark.type === 'code')
  const hasBold = marks.some((mark) => mark.type === 'bold')
  const hasItalic = marks.some((mark) => mark.type === 'italic')
  const hasStrike = marks.some((mark) => mark.type === 'strike')
  const hasUnderline = marks.some((mark) => mark.type === 'underline')
  const linkMark = marks.find((mark) => mark.type === 'link')
  const rawHref = typeof linkMark?.attrs?.href === 'string' ? linkMark.attrs.href.trim() : ''
  const safeHref = rawHref && isSafeHttpUrl(rawHref) ? rawHref : null

  let rendered: string
  if (hasCode) {
    // 인라인 코드는 마크다운 이스케이프 없이 원문을 유지한다
    rendered = wrapInlineCode(rawText)
  } else {
    const escaped = escapeMarkdownText(rawText)
    const hasInlineWrapper = hasBold || hasItalic || hasStrike || hasUnderline || safeHref !== null
    const base = atLineStart && !hasInlineWrapper ? escapeLineStartSyntax(escaped) : escaped

    if (!hasBold && !hasItalic && !hasStrike && !hasUnderline) {
      rendered = base
    } else {
      // 강조 기호 앞뒤 공백은 마크 바깥으로 빼야 파서가 정상 인식한다
      const match = /^(\s*)([\s\S]*?)(\s*)$/.exec(base)
      const leading = match?.[1] ?? ''
      const core = match?.[2] ?? base
      const trailing = match?.[3] ?? ''
      if (core.length === 0) {
        rendered = base
      } else {
        let inner = core
        if (hasBold) inner = `**${inner}**`
        if (hasItalic) inner = `*${inner}*`
        if (hasStrike) inner = `~~${inner}~~`
        if (hasUnderline) inner = `<u>${inner}</u>`
        rendered = `${leading}${inner}${trailing}`
      }
    }
  }

  if (safeHref !== null) {
    const match = /^(\s*)([\s\S]*?)(\s*)$/.exec(rendered)
    const leading = match?.[1] ?? ''
    const core = match?.[2] ?? rendered
    const trailing = match?.[3] ?? ''
    if (core.length > 0) {
      return `${leading}[${core}](${encodeMarkdownHref(safeHref)})${trailing}`
    }
  }

  return rendered
}

function serializeInline(nodes: JSONContent[] | undefined, continuationIndent: string): string {
  if (!nodes || nodes.length === 0) return ''
  let output = ''
  let atLineStart = true

  for (const child of nodes) {
    if (child.type === 'text') {
      const piece = formatTextNode(child, atLineStart)
      if (piece.length > 0) {
        output += piece
        atLineStart = false
      }
    } else if (child.type === 'hardBreak') {
      output += `  \n${continuationIndent}`
      atLineStart = true
    } else if (child.content) {
      const nested = serializeInline(child.content, continuationIndent)
      if (nested.length > 0) {
        output += nested
        atLineStart = false
      }
    }
  }

  return output
}

function extractRawCodeText(nodes: JSONContent[] | undefined): string {
  if (!nodes || nodes.length === 0) return ''
  let result = ''
  for (const child of nodes) {
    if (child.type === 'text') {
      result += child.text ?? ''
    } else if (child.type === 'hardBreak') {
      result += '\n'
    } else if (child.content) {
      result += extractRawCodeText(child.content)
    }
  }
  return result
}

function indentBlock(text: string, prefix: string): string {
  if (!prefix) return text
  return text
    .split('\n')
    .map((line) => (line.length > 0 ? `${prefix}${line}` : ''))
    .join('\n')
}

function serializeCodeBlock(node: JSONContent, prefix: string): string {
  const rawLang = typeof node.attrs?.language === 'string' ? node.attrs.language.trim() : ''
  const lang = rawLang.replace(/[`\r\n]/g, '')
  const code = extractRawCodeText(node.content)
  const fence = '`'.repeat(Math.max(3, getMaxBacktickRun(code) + 1))
  const block = code.length > 0 ? `${fence}${lang}\n${code}\n${fence}` : `${fence}${lang}\n${fence}`
  return indentBlock(block, prefix)
}

function serializeListItem(
  item: JSONContent,
  marker: string,
  indent: string,
  nestedListIndent: string,
): string {
  const continuationIndent = `${indent}${' '.repeat(marker.length)}`
  const children = item.content ?? []

  if (children.length === 0) {
    return `${indent}${marker.trimEnd()}`
  }

  const lines: string[] = []
  let index = 0

  if (children[0].type === 'paragraph') {
    const firstParagraph = serializeInline(children[0].content, continuationIndent)
    lines.push(
      firstParagraph.length > 0 ? `${indent}${marker}${firstParagraph}` : `${indent}${marker}`,
    )
    index = 1
  } else {
    lines.push(`${indent}${marker.trimEnd()}`)
  }

  for (; index < children.length; index += 1) {
    const child = children[index]
    if (child.type && LIST_NODE_TYPES.has(child.type)) {
      const nestedList = serializeBlock(child, nestedListIndent)
      if (nestedList.length > 0) {
        lines.push(nestedList)
      }
    } else {
      const block = serializeBlock(child, '')
      if (block.length > 0) {
        lines.push(indentBlock(block, continuationIndent))
      }
    }
  }

  return lines.join('\n')
}

function serializeBlock(node: JSONContent, listIndent: string): string {
  switch (node.type) {
    case 'paragraph':
      return serializeInline(node.content, '')

    case 'heading': {
      const rawLevel = typeof node.attrs?.level === 'number' ? node.attrs.level : 1
      const level = Math.min(6, Math.max(1, Math.trunc(rawLevel)))
      const text = serializeInline(node.content, '')
      return `${'#'.repeat(level)} ${text}`.trimEnd()
    }

    case 'bulletList':
      return (node.content ?? [])
        .map((item) => serializeListItem(item, '- ', listIndent, `${listIndent}  `))
        .filter((line) => line.length > 0)
        .join('\n')

    case 'orderedList': {
      const rawStart = typeof node.attrs?.start === 'number' ? node.attrs.start : 1
      const start = Number.isFinite(rawStart) ? Math.trunc(rawStart) : 1
      return (node.content ?? [])
        .map((item, idx) => {
          const marker = `${start + idx}. `
          return serializeListItem(
            item,
            marker,
            listIndent,
            `${listIndent}${' '.repeat(marker.length)}`,
          )
        })
        .filter((line) => line.length > 0)
        .join('\n')
    }

    case 'taskList':
      return (node.content ?? [])
        .map((item) => {
          const checked = Boolean(item.attrs?.checked)
          return serializeListItem(
            item,
            checked ? '- [x] ' : '- [ ] ',
            listIndent,
            `${listIndent}  `,
          )
        })
        .filter((line) => line.length > 0)
        .join('\n')

    case 'codeBlock':
      return serializeCodeBlock(node, '')

    case 'blockquote': {
      const inner = serializeBlocks(node.content)
      if (!inner) return '>'
      return inner
        .split('\n')
        .map((line) => (line.length > 0 ? `> ${line}` : '>'))
        .join('\n')
    }

    case 'horizontalRule':
      return '---'

    default: {
      if (node.text) return escapeMarkdownText(node.text)
      if (node.content) return serializeBlocks(node.content)
      return ''
    }
  }
}

function serializeBlocks(nodes: JSONContent[] | undefined): string {
  if (!nodes || nodes.length === 0) return ''
  const blocks: string[] = []
  for (const child of nodes) {
    const serialized = serializeBlock(child, '')
    if (serialized.length > 0) {
      blocks.push(serialized)
    }
  }
  return blocks.join('\n\n')
}

/**
 * DOC-13 ③: Tiptap editor.getJSON() 결과를 마크다운 문자열로 변환한다.
 * DocumentEditor가 등록한 모든 확장(문단·제목 1~3·목록·체크리스트·중첩·코드 블록·
 * 인용구·구분선·인라인 서식·링크·줄바꿈)을 외부 패키지 없이 처리한다.
 */
export function tiptapJsonToMarkdown(doc: JSONContent): string {
  if (doc.type === 'doc') {
    return serializeBlocks(doc.content)
  }
  return serializeBlock(doc, '')
}
