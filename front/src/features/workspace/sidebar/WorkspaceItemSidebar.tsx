import { useCallback, useState } from 'react'
import { PlusIcon } from '../../../components/icons/Icons'
import { Button } from '../../../components/ui/Button'
import { LAUNCHER_SAFE_SCROLL_PB_BELOW_LG_CLASS } from '../floatingLauncher'
import { NoticeError, NoticeSkeleton } from '../notice/components/NoticeStates'
import type { LeftMemberChecker } from '../useLeftMemberCheck'
import { useMinuteTick } from './relativeTime'
import type {
  WorkspaceSidebarExportOption,
  WorkspaceSidebarItem,
  WorkspaceSidebarLabels,
} from './types'
import { WorkspaceItemRow } from './WorkspaceItemRow'

interface WorkspaceItemSidebarProps {
  items: WorkspaceSidebarItem[] | undefined
  isError: boolean
  basePath: string
  selectedId: number | null
  renamingId: number | null
  creating: boolean
  renaming: boolean
  duplicating?: boolean
  labels: WorkspaceSidebarLabels
  maxTitleLength?: number
  isLeftMember?: LeftMemberChecker
  onRetry: () => void
  onCreate: () => void
  onStartRename: (id: number) => void
  onSubmitRename: (id: number, title: string) => void
  onCancelRename: () => void
  onDuplicate?: (item: WorkspaceSidebarItem) => void
  getDuplicateDisabledReason?: (item: WorkspaceSidebarItem) => string | undefined
  exportOptions?: readonly WorkspaceSidebarExportOption[]
  onExport?: (item: WorkspaceSidebarItem, format: string) => void
  getExportDisabledReason?: (item: WorkspaceSidebarItem) => string | undefined
  onRequestDelete: (item: WorkspaceSidebarItem) => void
}

// DOC-01·WB-01 왼쪽 사이드바 공통 틀 (280px). 라벨과 API 동작은 바깥에서 주입한다
export function WorkspaceItemSidebar({
  items,
  isError,
  basePath,
  selectedId,
  renamingId,
  creating,
  renaming,
  duplicating = false,
  labels,
  maxTitleLength,
  isLeftMember,
  onRetry,
  onCreate,
  onStartRename,
  onSubmitRename,
  onCancelRename,
  onDuplicate,
  getDuplicateDisabledReason,
  exportOptions,
  onExport,
  getExportDisabledReason,
  onRequestDelete,
}: WorkspaceItemSidebarProps) {
  const [openMenuId, setOpenMenuId] = useState<number | null>(null)
  const now = useMinuteTick()

  const closeMenu = useCallback(() => setOpenMenuId(null), [])
  const toggleMenu = useCallback(
    (id: number) => setOpenMenuId((current) => (current === id ? null : id)),
    [],
  )

  return (
    <aside
      aria-label={labels.navAriaLabel}
      className="flex flex-1 flex-col bg-surface lg:min-h-0 lg:w-[280px] lg:flex-none lg:shrink-0 lg:border-r lg:border-line"
    >
      <div className="flex shrink-0 items-center justify-between gap-2 border-b border-divider px-4 py-3.5">
        <h2 className="text-subheading font-bold text-text">{labels.heading}</h2>
        <Button
          variant="primary"
          size="sm"
          disabled={creating}
          loading={creating}
          onClick={onCreate}
        >
          <PlusIcon />
          {labels.createButton}
        </Button>
      </div>

      <div
        onScroll={closeMenu}
        className={`relative min-h-0 flex-1 overflow-y-auto ${LAUNCHER_SAFE_SCROLL_PB_BELOW_LG_CLASS} lg:p-2`}
      >
        {items ? (
          <ul className="flex flex-col lg:gap-1">
            {items.map((item) => {
              const duplicateDisabledReason = getDuplicateDisabledReason?.(item)
              const exportDisabledReason = getExportDisabledReason?.(item)
              return (
                <WorkspaceItemRow
                  key={item.id}
                  item={item}
                  to={`${basePath}/${item.id}`}
                  selected={item.id === selectedId}
                  editing={item.id === renamingId}
                  renaming={renaming && item.id === renamingId}
                  menuOpen={openMenuId === item.id && item.id !== renamingId}
                  now={now}
                  labels={labels}
                  maxTitleLength={maxTitleLength}
                  isLeftMember={isLeftMember}
                  duplicateDisabled={duplicating || duplicateDisabledReason !== undefined}
                  duplicateDisabledReason={duplicateDisabledReason}
                  exportOptions={exportOptions}
                  exportDisabled={exportDisabledReason !== undefined}
                  exportDisabledReason={exportDisabledReason}
                  onToggleMenu={toggleMenu}
                  onCloseMenu={closeMenu}
                  onStartRename={onStartRename}
                  onSubmitRename={onSubmitRename}
                  onCancelRename={onCancelRename}
                  onDuplicate={onDuplicate}
                  onExport={onExport}
                  onRequestDelete={onRequestDelete}
                />
              )
            })}
          </ul>
        ) : isError ? (
          <NoticeError onRetry={onRetry} />
        ) : (
          <NoticeSkeleton />
        )}
      </div>
    </aside>
  )
}
