import { useEffect, useState, useSyncExternalStore } from 'react'
import { CloseIcon } from '../../../components/icons/Icons'
import { Avatar } from '../../../components/ui/Avatar'
import { Badge } from '../../../components/ui/Badge'
import { ProfilePhoto } from '../../../components/ui/ProfilePhoto'
import { memberColorIndex } from '../../workspace/onlineMembers'
import { useFloatingChatStore } from '../floatingStore'
import type { ChatToastItem } from '../types'

const TOAST_DURATION_MS = 5000
const BELL_DIALOG_SELECTOR = '[role="dialog"][aria-label="알림"]'

function subscribeBellDialog(onStoreChange: () => void) {
  if (typeof document === 'undefined' || !document.body) {
    return () => {}
  }
  const observer = new MutationObserver(() => {
    onStoreChange()
  })
  observer.observe(document.body, { childList: true, subtree: true })
  return () => observer.disconnect()
}

function getBellDialogSnapshot(): boolean {
  if (typeof document === 'undefined') return false
  return document.querySelector(BELL_DIALOG_SELECTOR) !== null
}

function useNotificationBellOpen(): boolean {
  return useSyncExternalStore(subscribeBellDialog, getBellDialogSnapshot, () => false)
}

interface ToastCardProps {
  toast: ChatToastItem
  onOpen: (toast: ChatToastItem) => void
  onDismiss: (id: string) => void
}

function ChatToastCard({ toast, onOpen, onDismiss }: ToastCardProps) {
  const [paused, setPaused] = useState(false)

  useEffect(() => {
    if (paused) return
    const timer = window.setTimeout(() => {
      onDismiss(toast.id)
    }, TOAST_DURATION_MS)
    return () => window.clearTimeout(timer)
  }, [paused, toast.id, onDismiss])

  const senderId = toast.senderId ?? 1
  const scopeLabel =
    toast.roomType === 'TEAM' ? `팀채팅 · ${toast.teamName}` : `1:1 · ${toast.teamName}`

  return (
    <div
      role="status"
      aria-live="polite"
      onMouseEnter={() => setPaused(true)}
      onMouseLeave={() => setPaused(false)}
      onClick={() => onOpen(toast)}
      onKeyDown={(event) => {
        if (event.key === 'Enter' || event.key === ' ') {
          event.preventDefault()
          onOpen(toast)
        }
      }}
      tabIndex={0}
      className="group relative flex w-full cursor-pointer items-start gap-3 rounded-card border border-line bg-surface p-3.5 text-left shadow-modal transition-all hover:-translate-y-0.5 hover:border-primary/40 focus:ring-2 focus:ring-primary/40 focus:outline-none"
    >
      {toast.senderProfileImageUrl ? (
        <ProfilePhoto
          url={toast.senderProfileImageUrl}
          name={toast.senderNickname}
          size="md"
          decorative
        />
      ) : (
        <Avatar
          name={toast.senderNickname}
          colorIndex={memberColorIndex(senderId)}
          size="md"
          title={null}
        />
      )}

      <div className="min-w-0 flex-1 pr-5">
        <div className="flex flex-wrap items-center gap-1.5">
          <span className="truncate text-small font-bold text-text">{toast.senderNickname}</span>
          <Badge variant="primary-soft" className="max-w-[165px] truncate">
            {scopeLabel}
          </Badge>
        </div>

        <p className="mt-1 line-clamp-2 text-small leading-snug text-text">{toast.preview}</p>
        <p className="mt-1.5 text-caption font-medium text-primary">클릭해서 바로 답장하기</p>
      </div>

      <button
        type="button"
        aria-label="알림 닫기"
        onClick={(event) => {
          event.stopPropagation()
          onDismiss(toast.id)
        }}
        className="absolute top-2.5 right-2.5 flex h-6 w-6 cursor-pointer items-center justify-center rounded-full text-text-sub transition-colors hover:bg-bg hover:text-text"
      >
        <CloseIcon className="h-4 w-4" />
      </button>
    </div>
  )
}

/** 카카오톡 스타일 실시간 채팅 알림 스택 */
export function ChatToastStack({ hasMobileBottomBar = false }: { hasMobileBottomBar?: boolean }) {
  const toasts = useFloatingChatStore((s) => s.toasts)
  const isMessengerOpen = useFloatingChatStore((s) => s.isOpen)
  const openRoom = useFloatingChatStore((s) => s.openRoom)
  const dismissToast = useFloatingChatStore((s) => s.dismissToast)
  const notificationBellOpen = useNotificationBellOpen()

  if (notificationBellOpen || toasts.length === 0) return null

  const handleOpen = (toast: ChatToastItem) => {
    dismissToast(toast.id)
    openRoom(toast.teamId, toast.roomId)
  }

  return (
    <aside
      aria-label="새 채팅 알림"
      className={
        isMessengerOpen
          ? 'pointer-events-none fixed top-20 right-4 z-40 flex w-[340px] max-w-[calc(100vw-32px)] flex-col gap-2.5 sm:right-6 lg:top-auto lg:right-[430px] lg:bottom-6 lg:flex-col-reverse'
          : [
              'pointer-events-none fixed right-4 bottom-[88px] z-40 flex w-[340px] max-w-[calc(100vw-32px)] flex-col-reverse gap-2.5 sm:right-6',
              hasMobileBottomBar && 'max-md:bottom-[152px]',
            ]
              .filter(Boolean)
              .join(' ')
      }
    >
      {toasts.map((toast) => (
        <div key={toast.id} className="pointer-events-auto">
          <ChatToastCard toast={toast} onOpen={handleOpen} onDismiss={dismissToast} />
        </div>
      ))}
    </aside>
  )
}
