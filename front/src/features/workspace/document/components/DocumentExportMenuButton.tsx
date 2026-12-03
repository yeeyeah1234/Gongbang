import { useEffect, useLayoutEffect, useRef, useState } from 'react'
import { createPortal } from 'react-dom'
import { DownloadIcon } from '../../components/WorkspaceIcons'
import { DOCUMENT_EXPORT_OPTIONS, type DocumentExportFormat } from '../documentExport'

interface DocumentExportMenuButtonProps {
  disabled: boolean
  disabledReason?: string
  onExport: (format: DocumentExportFormat) => void
}

// DOC-13 1024px 미만 본문 헤더 우측 내보내기 아이콘 버튼 + 3형식 선택 팝오버
export function DocumentExportMenuButton({
  disabled,
  disabledReason,
  onExport,
}: DocumentExportMenuButtonProps) {
  const [open, setOpen] = useState(false)
  const triggerRef = useRef<HTMLButtonElement>(null)
  const menuRef = useRef<HTMLDivElement>(null)

  const menuOpen = open && !disabled

  useEffect(() => {
    if (!menuOpen) return
    const close = () => setOpen(false)
    const handlePointerDown = (event: MouseEvent) => {
      const target = event.target as Node
      if (menuRef.current?.contains(target) || triggerRef.current?.contains(target)) return
      setOpen(false)
    }
    const handleKeyDown = (event: globalThis.KeyboardEvent) => {
      if (event.key === 'Escape') {
        event.preventDefault()
        setOpen(false)
        triggerRef.current?.focus()
      }
    }
    document.addEventListener('mousedown', handlePointerDown)
    window.addEventListener('keydown', handleKeyDown)
    window.addEventListener('resize', close)
    window.addEventListener('scroll', close, true)
    return () => {
      document.removeEventListener('mousedown', handlePointerDown)
      window.removeEventListener('keydown', handleKeyDown)
      window.removeEventListener('resize', close)
      window.removeEventListener('scroll', close, true)
    }
  }, [menuOpen])

  useLayoutEffect(() => {
    if (!menuOpen) return
    const trigger = triggerRef.current
    const menu = menuRef.current
    if (!trigger || !menu) return

    const rect = trigger.getBoundingClientRect()
    const menuWidth = menu.offsetWidth || 160
    const left = Math.max(8, Math.min(rect.right - menuWidth, window.innerWidth - menuWidth - 8))
    const top = rect.bottom + 4

    // 동적 좌표라 AGENTS 2-1 인라인 style 예외
    menu.style.left = `${left}px`
    menu.style.top = `${top}px`
  }, [menuOpen])

  return (
    <>
      <button
        ref={triggerRef}
        type="button"
        disabled={disabled}
        aria-label="문서 내보내기"
        aria-haspopup="menu"
        aria-expanded={menuOpen}
        title={disabled ? disabledReason : '내보내기'}
        onClick={() => {
          if (disabled) return
          setOpen((prev) => !prev)
        }}
        className="flex h-10 w-10 cursor-pointer items-center justify-center rounded-full text-text transition-colors hover:bg-bg disabled:cursor-not-allowed disabled:text-text-disabled disabled:hover:bg-transparent"
      >
        <DownloadIcon className="h-5 w-5" />
      </button>

      {menuOpen &&
        createPortal(
          <div
            ref={menuRef}
            role="menu"
            aria-label="내보내기 형식 선택"
            className="fixed top-0 left-0 z-40 w-40 rounded-popover border border-line bg-surface py-1.5 shadow-pop"
          >
            {DOCUMENT_EXPORT_OPTIONS.map((option) => (
              <button
                key={option.format}
                type="button"
                role="menuitem"
                onClick={() => {
                  setOpen(false)
                  onExport(option.format)
                }}
                className="flex w-full cursor-pointer items-center px-3.5 py-2 text-left text-small text-text transition-colors hover:bg-bg"
              >
                {option.label}
              </button>
            ))}
          </div>,
          document.body,
        )}
    </>
  )
}
