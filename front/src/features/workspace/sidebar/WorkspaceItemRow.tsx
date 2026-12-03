import {
  useCallback,
  useEffect,
  useLayoutEffect,
  useRef,
  useState,
  type KeyboardEvent,
} from 'react'
import { createPortal } from 'react-dom'
import { Link } from 'react-router'
import { ChevronRightIcon, MoreVerticalIcon } from '../components/WorkspaceIcons'
import { strip } from '../notice/validation'
import { formatMemberName, type LeftMemberChecker } from '../useLeftMemberCheck'
import { formatRelativeTime } from './relativeTime'
import type {
  WorkspaceSidebarExportOption,
  WorkspaceSidebarItem,
  WorkspaceSidebarLabels,
} from './types'

const DEFAULT_TITLE_MAX = 50

function clampChars(value: string, max: number) {
  const chars = Array.from(value)
  return chars.length > max ? chars.slice(0, max).join('') : value
}

interface InlineRenameRowProps {
  initialTitle: string
  defaultTitle: string
  inputLabel: string
  maxTitleLength: number
  renaming: boolean
  onSubmit: (title: string) => void
  onCancel: () => void
}

function InlineRenameRow({
  initialTitle,
  defaultTitle,
  inputLabel,
  maxTitleLength,
  renaming,
  onSubmit,
  onCancel,
}: InlineRenameRowProps) {
  const [draft, setDraft] = useState(() => clampChars(initialTitle, maxTitleLength))
  const inputRef = useRef<HTMLInputElement>(null)
  // Esc·Enter 직후 이어지는 blur에서 중복 저장하지 않게 막는다
  const skipBlurRef = useRef(false)
  const composingRef = useRef(false)

  useEffect(() => {
    const el = inputRef.current
    if (!el) return
    el.focus()
    el.select()
  }, [])

  const charCount = Math.min(Array.from(draft).length, maxTitleLength)

  const commit = () => {
    if (renaming) return
    const cleaned = strip(clampChars(draft, maxTitleLength))
    onSubmit(cleaned.length > 0 ? cleaned : defaultTitle)
  }

  const handleKeyDown = (event: KeyboardEvent<HTMLInputElement>) => {
    if (event.nativeEvent.isComposing || composingRef.current) return
    if (event.key === 'Enter') {
      event.preventDefault()
      skipBlurRef.current = true
      commit()
    } else if (event.key === 'Escape') {
      event.preventDefault()
      skipBlurRef.current = true
      onCancel()
    }
  }

  const handleBlur = () => {
    if (skipBlurRef.current) {
      skipBlurRef.current = false
      return
    }
    commit()
  }

  return (
    <div className="border-b border-divider bg-primary-soft px-4 py-3 lg:rounded-popover lg:border-b-0 lg:px-3 lg:py-2.5">
      <input
        ref={inputRef}
        type="text"
        value={draft}
        disabled={renaming}
        aria-label={inputLabel}
        onCompositionStart={() => {
          composingRef.current = true
        }}
        onCompositionEnd={(event) => {
          composingRef.current = false
          setDraft(clampChars(event.currentTarget.value, maxTitleLength))
        }}
        onChange={(event) => {
          const next = event.target.value
          setDraft(composingRef.current ? next : clampChars(next, maxTitleLength))
        }}
        onKeyDown={handleKeyDown}
        onBlur={handleBlur}
        className="h-9 w-full rounded-input border-2 border-primary bg-surface px-2.5 text-small text-text outline-none disabled:border-line disabled:bg-surface-sub disabled:text-text-disabled"
      />
      <div className="mt-1 flex justify-end text-caption text-text-sub">
        {charCount}/{maxTitleLength}
      </div>
    </div>
  )
}

interface WorkspaceItemRowProps {
  item: WorkspaceSidebarItem
  to: string
  selected: boolean
  editing: boolean
  renaming: boolean
  menuOpen: boolean
  now: Date
  labels: WorkspaceSidebarLabels
  maxTitleLength?: number
  isLeftMember?: LeftMemberChecker
  duplicateDisabled?: boolean
  duplicateDisabledReason?: string
  exportOptions?: readonly WorkspaceSidebarExportOption[]
  exportDisabled?: boolean
  exportDisabledReason?: string
  onToggleMenu: (id: number) => void
  onCloseMenu: () => void
  onStartRename: (id: number) => void
  onSubmitRename: (id: number, title: string) => void
  onCancelRename: () => void
  onDuplicate?: (item: WorkspaceSidebarItem) => void
  onExport?: (item: WorkspaceSidebarItem, format: string) => void
  onRequestDelete: (item: WorkspaceSidebarItem) => void
}

// DOC-01·DOC-03·DOC-13·DOC-15·WB-01 공통 사이드바 한 줄: 선택 강조, 호버/선택 ⋮ 메뉴, 인라인 이름 바꾸기
export function WorkspaceItemRow({
  item,
  to,
  selected,
  editing,
  renaming,
  menuOpen,
  now,
  labels,
  maxTitleLength = DEFAULT_TITLE_MAX,
  isLeftMember,
  duplicateDisabled = false,
  duplicateDisabledReason,
  exportOptions,
  exportDisabled = false,
  exportDisabledReason,
  onToggleMenu,
  onCloseMenu,
  onStartRename,
  onSubmitRename,
  onCancelRename,
  onDuplicate,
  onExport,
  onRequestDelete,
}: WorkspaceItemRowProps) {
  const triggerRef = useRef<HTMLButtonElement>(null)
  const menuRef = useRef<HTMLDivElement>(null)
  const exportTriggerRef = useRef<HTMLButtonElement>(null)
  const exportMenuRef = useRef<HTMLDivElement>(null)
  const closeSubmenuTimerRef = useRef<number | null>(null)
  const [openUp, setOpenUp] = useState(false)
  const [exportMenuOpen, setExportMenuOpen] = useState(false)

  const hasExportMenu = onExport !== undefined && (exportOptions?.length ?? 0) > 0
  const isExportSubmenuOpen = menuOpen && hasExportMenu && !exportDisabled && exportMenuOpen

  const clearSubmenuTimer = useCallback(() => {
    if (closeSubmenuTimerRef.current !== null) {
      window.clearTimeout(closeSubmenuTimerRef.current)
      closeSubmenuTimerRef.current = null
    }
  }, [])

  const closeAllMenus = useCallback(() => {
    clearSubmenuTimer()
    setExportMenuOpen(false)
    onCloseMenu()
  }, [clearSubmenuTimer, onCloseMenu])

  const openExportSubmenu = useCallback(() => {
    if (exportDisabled) return
    clearSubmenuTimer()
    setExportMenuOpen(true)
  }, [clearSubmenuTimer, exportDisabled])

  const closeExportSubmenuImmediately = useCallback(() => {
    clearSubmenuTimer()
    setExportMenuOpen(false)
  }, [clearSubmenuTimer])

  const scheduleCloseExportSubmenu = useCallback(() => {
    clearSubmenuTimer()
    closeSubmenuTimerRef.current = window.setTimeout(() => {
      closeSubmenuTimerRef.current = null
      setExportMenuOpen(false)
    }, 120)
  }, [clearSubmenuTimer])

  useEffect(() => {
    return () => {
      clearSubmenuTimer()
    }
  }, [clearSubmenuTimer])

  useEffect(() => {
    if (!menuOpen) return
    const handlePointerDown = (event: MouseEvent) => {
      const target = event.target as Node
      if (
        menuRef.current?.contains(target) ||
        exportMenuRef.current?.contains(target) ||
        triggerRef.current?.contains(target)
      ) {
        return
      }
      closeAllMenus()
    }
    const handleKeyDown = (event: globalThis.KeyboardEvent) => {
      if (event.key === 'Escape') {
        event.preventDefault()
        closeAllMenus()
        triggerRef.current?.focus()
      }
    }
    const handleScroll = () => {
      closeAllMenus()
    }
    document.addEventListener('mousedown', handlePointerDown)
    window.addEventListener('keydown', handleKeyDown)
    window.addEventListener('resize', closeAllMenus)
    window.addEventListener('scroll', handleScroll, true)
    return () => {
      document.removeEventListener('mousedown', handlePointerDown)
      window.removeEventListener('keydown', handleKeyDown)
      window.removeEventListener('resize', closeAllMenus)
      window.removeEventListener('scroll', handleScroll, true)
    }
  }, [menuOpen, closeAllMenus])

  useLayoutEffect(() => {
    if (!menuOpen) return
    const trigger = triggerRef.current
    const menu = menuRef.current
    if (!trigger || !menu) return

    const rect = trigger.getBoundingClientRect()
    const menuWidth = menu.offsetWidth || 144
    const left = Math.max(8, Math.min(rect.right - menuWidth, window.innerWidth - menuWidth - 8))
    const top = openUp ? rect.top - 4 : rect.bottom + 4

    // 동적 좌표라 AGENTS 2-1 인라인 style 예외
    menu.style.left = `${left}px`
    menu.style.top = `${top}px`
  }, [menuOpen, openUp])

  useLayoutEffect(() => {
    if (!isExportSubmenuOpen) return
    const trigger = exportTriggerRef.current
    const submenu = exportMenuRef.current
    if (!trigger || !submenu) return

    const rect = trigger.getBoundingClientRect()
    const submenuWidth = submenu.offsetWidth || 156
    const submenuHeight = submenu.offsetHeight || 132
    const fitsRight = rect.right + 4 + submenuWidth <= window.innerWidth - 8
    const left = fitsRight ? rect.right + 4 : Math.max(8, rect.left - submenuWidth - 4)
    const rawTop = rect.top - 6
    const top = Math.max(8, Math.min(rawTop, window.innerHeight - submenuHeight - 8))

    // 동적 좌표라 AGENTS 2-1 인라인 style 예외
    submenu.style.left = `${left}px`
    submenu.style.top = `${top}px`
  }, [isExportSubmenuOpen])

  if (editing) {
    return (
      <li>
        <InlineRenameRow
          key={item.id}
          initialTitle={item.title}
          defaultTitle={labels.defaultTitle}
          inputLabel={labels.renameInputLabel}
          maxTitleLength={maxTitleLength}
          renaming={renaming}
          onSubmit={(title) => onSubmitRename(item.id, title)}
          onCancel={onCancelRename}
        />
      </li>
    )
  }

  const handleToggleMenu = () => {
    closeExportSubmenuImmediately()
    if (!menuOpen) {
      const trigger = triggerRef.current
      if (trigger) {
        const rect = trigger.getBoundingClientRect()
        const scrollParent = trigger.closest('.overflow-y-auto')
        const scrollRect = scrollParent?.getBoundingClientRect()
        const visibleTop = scrollRect ? Math.max(scrollRect.top, 0) : 0
        const visibleBottom = scrollRect
          ? Math.min(scrollRect.bottom, window.innerHeight)
          : window.innerHeight
        const menuItemCount =
          1 + (onDuplicate ? 1 : 0) + (hasExportMenu ? 1 : 0) + (item.canDelete ? 1 : 0)
        const estimatedHeight = menuItemCount * 40 + 16
        const needed = estimatedHeight + 8
        const spaceBelow = visibleBottom - rect.bottom
        const spaceAbove = rect.top - visibleTop
        // 기본은 아래로 열고, 스크롤 영역 보이는 범위 안에서 아래 공간이 부족하면서
        // 위로 열 공간이 충분할 때만 위로 연다 (뷰포트 하단에 걸린 경우도 동일하게 보정)
        const shouldOpenUp =
          (spaceBelow < needed && spaceAbove >= needed) ||
          (window.innerHeight - rect.bottom < needed && rect.top >= needed)
        setOpenUp(shouldOpenUp)
      }
    }
    onToggleMenu(item.id)
  }

  const showTrigger = selected || menuOpen

  return (
    <li className="group relative">
      <div
        className={[
          'relative flex items-center border-b border-divider transition-colors lg:rounded-popover lg:border-b-0',
          selected
            ? 'bg-surface hover:bg-bg lg:bg-primary-soft lg:hover:bg-primary-soft'
            : 'hover:bg-bg',
        ].join(' ')}
      >
        <Link
          to={to}
          aria-current={selected ? 'page' : undefined}
          className="flex min-w-0 flex-1 flex-col gap-0.5 py-3.5 pr-12 pl-4 focus-visible:outline-2 focus-visible:outline-primary lg:rounded-popover lg:py-2.5 lg:pr-10 lg:pl-3"
        >
          <span
            title={item.title}
            className={[
              'truncate text-body text-text',
              selected ? 'font-normal lg:font-bold' : 'font-normal',
            ].join(' ')}
          >
            {item.title}
          </span>
          <span className="truncate text-caption text-text-sub">
            수정:{' '}
            {formatMemberName(
              item.updatedByNickname,
              isLeftMember?.(item.updatedByMemberId, item.updatedByNickname) ?? false,
            )}{' '}
            · {formatRelativeTime(item.updatedAt, now)}
          </span>
        </Link>

        <button
          ref={triggerRef}
          type="button"
          aria-label={labels.menuButtonLabel}
          aria-haspopup="menu"
          aria-expanded={menuOpen}
          onClick={handleToggleMenu}
          className={[
            'absolute top-1/2 right-2 flex h-8 w-8 -translate-y-1/2 cursor-pointer items-center justify-center rounded-full text-text-sub transition-opacity hover:bg-surface hover:text-text focus-visible:pointer-events-auto focus-visible:opacity-100 focus-visible:outline-2 focus-visible:outline-primary lg:right-1.5 lg:h-7 lg:w-7',
            showTrigger
              ? 'pointer-events-auto opacity-100'
              : 'pointer-events-auto opacity-100 lg:pointer-events-none lg:opacity-0 lg:group-hover:pointer-events-auto lg:group-hover:opacity-100',
          ].join(' ')}
        >
          <MoreVerticalIcon className="h-4 w-4" />
        </button>
      </div>

      {menuOpen &&
        createPortal(
          <>
            <div
              ref={menuRef}
              role="menu"
              className={[
                'fixed top-0 left-0 z-40 w-36 rounded-popover border border-line bg-surface py-1.5 shadow-pop',
                openUp ? '-translate-y-full' : '',
              ].join(' ')}
            >
              <button
                type="button"
                role="menuitem"
                onMouseEnter={closeExportSubmenuImmediately}
                onClick={() => {
                  closeAllMenus()
                  onStartRename(item.id)
                }}
                className="flex w-full cursor-pointer items-center px-3.5 py-2 text-left text-small text-text transition-colors hover:bg-bg"
              >
                {labels.renameAction}
              </button>
              {onDuplicate && (
                <button
                  type="button"
                  role="menuitem"
                  disabled={duplicateDisabled}
                  title={duplicateDisabled ? duplicateDisabledReason : undefined}
                  onMouseEnter={closeExportSubmenuImmediately}
                  onClick={() => {
                    if (duplicateDisabled) return
                    closeAllMenus()
                    onDuplicate(item)
                  }}
                  className="flex w-full cursor-pointer items-center px-3.5 py-2 text-left text-small text-text transition-colors hover:bg-bg disabled:cursor-not-allowed disabled:text-text-disabled disabled:hover:bg-transparent"
                >
                  {labels.duplicateAction ?? '복제'}
                </button>
              )}
              {hasExportMenu && (
                <button
                  ref={exportTriggerRef}
                  type="button"
                  role="menuitem"
                  aria-haspopup="menu"
                  aria-expanded={isExportSubmenuOpen}
                  disabled={exportDisabled}
                  title={exportDisabled ? exportDisabledReason : undefined}
                  onMouseEnter={openExportSubmenu}
                  onMouseLeave={scheduleCloseExportSubmenu}
                  onClick={() => {
                    if (exportDisabled) return
                    clearSubmenuTimer()
                    setExportMenuOpen((prev) => !prev)
                  }}
                  className="flex w-full cursor-pointer items-center justify-between px-3.5 py-2 text-left text-small text-text transition-colors hover:bg-bg disabled:cursor-not-allowed disabled:text-text-disabled disabled:hover:bg-transparent"
                >
                  <span>{labels.exportAction ?? '내보내기'}</span>
                  <ChevronRightIcon className="h-3.5 w-3.5 shrink-0" />
                </button>
              )}
              {item.canDelete && (
                <button
                  type="button"
                  role="menuitem"
                  onMouseEnter={closeExportSubmenuImmediately}
                  onClick={() => {
                    closeAllMenus()
                    onRequestDelete(item)
                  }}
                  className="flex w-full cursor-pointer items-center px-3.5 py-2 text-left text-small text-danger transition-colors hover:bg-danger-soft"
                >
                  {labels.deleteAction}
                </button>
              )}
            </div>

            {isExportSubmenuOpen && exportOptions && onExport && (
              <div
                ref={exportMenuRef}
                role="menu"
                aria-label="내보내기 형식 선택"
                onMouseEnter={openExportSubmenu}
                onMouseLeave={scheduleCloseExportSubmenu}
                className="fixed top-0 left-0 z-40 w-40 rounded-popover border border-line bg-surface py-1.5 shadow-pop"
              >
                {exportOptions.map((option) => (
                  <button
                    key={option.format}
                    type="button"
                    role="menuitem"
                    onClick={() => {
                      closeAllMenus()
                      onExport(item, option.format)
                    }}
                    className="flex w-full cursor-pointer items-center px-3.5 py-2 text-left text-small text-text transition-colors hover:bg-bg"
                  >
                    {option.label}
                  </button>
                ))}
              </div>
            )}
          </>,
          document.body,
        )}
    </li>
  )
}
