import type { JSONContent } from '@tiptap/core'

const LIST_NODE_TYPES = new Set(['bulletList', 'orderedList', 'taskList'])
const LIST_INDENT_UNIT = '  '

function extractInlineText(nodes: JSONContent[] | undefined, continuationIndent: string): string {
  if (!nodes || nodes.length === 0) return ''
  let output = ''
  for (const child of nodes) {
    if (child.type === 'text') {
      output += child.text ?? ''
    } else if (child.type === 'hardBreak') {
      output += `\n${continuationIndent}`
    } else if (child.content) {
      output += extractInlineText(child.content, continuationIndent)
    }
  }
  return output
}

function indentLines(text: string, prefix: string): string {
  if (!prefix) return text
  return text
    .split('\n')
    .map((line) => (line.length > 0 ? `${prefix}${line}` : ''))
    .join('\n')
}

function serializeListItem(item: JSONContent, marker: string, depth: number): string {
  const indent = LIST_INDENT_UNIT.repeat(depth)
  const continuationIndent = `${indent}${' '.repeat(marker.length)}`
  const children = item.content ?? []

  if (children.length === 0) {
    return `${indent}${marker.trimEnd()}`
  }

  const lines: string[] = []
  let index = 0

  if (children[0].type === 'paragraph') {
    const firstLine = extractInlineText(children[0].content, continuationIndent)
    lines.push(firstLine.length > 0 ? `${indent}${marker}${firstLine}` : `${indent}${marker}`)
    index = 1
  } else {
    lines.push(`${indent}${marker.trimEnd()}`)
  }

  for (; index < children.length; index += 1) {
    const child = children[index]
    if (child.type && LIST_NODE_TYPES.has(child.type)) {
      const nestedList = serializeBlock(child, depth + 1)
      if (nestedList.length > 0) {
        lines.push(nestedList)
      }
    } else {
      const block = serializeBlock(child, 0)
      if (block.length > 0) {
        lines.push(indentLines(block, continuationIndent))
      }
    }
  }

  return lines.join('\n')
}

function serializeBlock(node: JSONContent, depth: number): string {
  switch (node.type) {
    case 'paragraph':
    case 'heading':
      return extractInlineText(node.content, '')

    case 'bulletList':
      return (node.content ?? [])
        .map((item) => serializeListItem(item, '- ', depth))
        .filter((line) => line.length > 0)
        .join('\n')

    case 'orderedList': {
      const rawStart = typeof node.attrs?.start === 'number' ? node.attrs.start : 1
      const start = Number.isFinite(rawStart) ? Math.trunc(rawStart) : 1
      return (node.content ?? [])
        .map((item, idx) => serializeListItem(item, `${start + idx}. `, depth))
        .filter((line) => line.length > 0)
        .join('\n')
    }

    case 'taskList':
      return (node.content ?? [])
        .map((item) => {
          const checked = Boolean(item.attrs?.checked)
          return serializeListItem(item, checked ? '[x] ' : '[ ] ', depth)
        })
        .filter((line) => line.length > 0)
        .join('\n')

    case 'codeBlock':
      return extractInlineText(node.content, '')

    case 'blockquote':
      return serializeBlocks(node.content)

    case 'horizontalRule':
      return '---'

    default: {
      if (node.text) return node.text
      if (node.content) return serializeBlocks(node.content)
      return ''
    }
  }
}

function serializeBlocks(nodes: JSONContent[] | undefined): string {
  if (!nodes || nodes.length === 0) return ''
  const blocks: string[] = []
  for (const child of nodes) {
    const serialized = serializeBlock(child, 0)
    if (serialized.trim().length > 0) {
      blocks.push(serialized)
    }
  }
  return blocks.join('\n\n')
}

/**
 * DOC-13 ③: Tiptap editor.getJSON() 결과를 읽기 쉬운 순수 텍스트로 변환한다.
 * - 글머리(- ), 번호(1. ), 체크리스트([ ] / [x]) 항목은 한 줄에 하나씩, 중첩 단계마다 2칸 들여쓰기
 * - 그 밖의 블록 사이는 빈 줄 1개, 연속 빈 줄은 최대 1개로 정리
 */
export function tiptapJsonToPlainText(doc: JSONContent): string {
  const raw = doc.type === 'doc' ? serializeBlocks(doc.content) : serializeBlock(doc, 0)
  return raw.replace(/\r\n/g, '\n').replace(/\n{3,}/g, '\n\n')
}
