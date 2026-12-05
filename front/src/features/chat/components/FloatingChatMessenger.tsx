import { useCallback, useEffect, useLayoutEffect, useMemo, useRef, useState } from 'react'
import type { ChangeEvent, KeyboardEvent } from 'react'
import { Link, useNavigate } from 'react-router'
import {
  ArrowDownIcon,
  ArrowLeftIcon,
  CloseIcon,
  ImagePlusIcon,
  MessageSquareIcon,
} from '../../../components/icons/Icons'
import { Avatar } from '../../../components/ui/Avatar'
import { Badge, CountBadge } from '../../../components/ui/Badge'
import { Button } from '../../../components/ui/Button'
import { getErrorMessage } from '../../../api/errors'
import { memberColorIndex } from '../../workspace/onlineMembers'
import { uploadChatImage } from '../api'
import { useFloatingChatStore } from '../floatingStore'
import { formatRoomTimeLabel, mapChatMessage } from '../format'
import { useChatMessages, useMarkGlobalRoomReadMutation, useMyChatRooms } from '../hooks'
import type { ChatMessage, ChatSendPayload, MyChatRoomApiItem } from '../types'
import { countCodePoints } from '../../../lib/textLength'

const MAX_CHAT_IMAGE_BYTES = 5 * 1024 * 1024
const ALLOWED_CHAT_IMAGE_MIME_TYPES = new Set([
  'image/jpeg',
  'image/png',
  'image/webp',
  'image/gif',
  'image/avif',
])
const ALLOWED_CHAT_IMAGE_EXTENSIONS = /\.(jpe?g|png|webp|gif|avif)$/i

type FilterTab = 'team' | 'all' | 'unread'

interface SelectedChatImage {
  file: File
  previewUrl: string
}

function isAllowedChatImage(file: File): boolean {
  const mime = file.type.toLowerCase()
  if (mime) {
    return ALLOWED_CHAT_IMAGE_MIME_TYPES.has(mime)
  }
  return ALLOWED_CHAT_IMAGE_EXTENSIONS.test(file.name)
}

function formatFileSize(bytes: number): string {
  if (bytes < 1024) return `${bytes}B`
  if (bytes < 1024 * 1024) return `${Math.round(bytes / 1024)}KB`
  return `${(bytes / (1024 * 1024)).toFixed(1)}MB`
}

interface FloatingRoomViewProps {
  room: MyChatRoomApiItem
  myMemberId: number
  connected: boolean
  sendRoomMessage: (roomId: number, payload: ChatSendPayload) => boolean
  onBack: () => void
  onOpenFullPage: (teamId: number, roomId: number) => void
  onClose: () => void
}

function FloatingRoomView({
  room,
  myMemberId,
  connected,
  sendRoomMessage,
  onBack,
  onOpenFullPage,
  onClose,
}: FloatingRoomViewProps) {
  const [draft, setDraft] = useState('')
  const [selectedImage, setSelectedImage] = useState<SelectedChatImage | null>(null)
  const [isSending, setIsSending] = useState(false)
  const [composerError, setComposerError] = useState<string | null>(null)
  const [isAtBottom, setIsAtBottom] = useState(true)
  const [seenLastId, setSeenLastId] = useState<number | null>(null)

  const scrollRef = useRef<HTMLDivElement | null>(null)
  const fileInputRef = useRef<HTMLInputElement | null>(null)
  const previewUrlRef = useRef<string | null>(null)
  const isMountedRef = useRef(true)
  const sendingRef = useRef(false)
  const initializedRef = useRef(false)
  const prevFirstIdRef = useRef<number | null>(null)
  const prevLastIdRef = useRef<number | null>(null)
  const prevScrollHeightRef = useRef(0)
  const lastMarkedReadRef = useRef<number>(0)

  const messagesQuery = useChatMessages(room.roomId)
  const { mutate: markReadMutate } = useMarkGlobalRoomReadMutation()

  const messages = useMemo<ChatMessage[]>(() => {
    const pages = messagesQuery.data?.pages
    if (!pages || pages.length === 0) return []
    const seen = new Set<number>()
    const result: ChatMessage[] = []
    for (let i = pages.length - 1; i >= 0; i -= 1) {
      for (const item of pages[i].items) {
        if (seen.has(item.messageId)) continue
        seen.add(item.messageId)
        result.push(mapChatMessage(item))
      }
    }
    return result
  }, [messagesQuery.data])

  const latestMessageId = messages[messages.length - 1]?.id ?? null

  const markLatestAsRead = useCallback(
    (messageId: number) => {
      if (messageId <= lastMarkedReadRef.current) return
      lastMarkedReadRef.current = messageId
      markReadMutate(
        { roomId: room.roomId, teamId: room.teamId, lastReadMessageId: messageId },
        {
          onError: () => {
            lastMarkedReadRef.current = 0
          },
        },
      )
    },
    [markReadMutate, room.roomId, room.teamId],
  )

  useLayoutEffect(() => {
    const el = scrollRef.current
    if (!el || messages.length === 0) {
      prevFirstIdRef.current = null
      prevLastIdRef.current = null
      prevScrollHeightRef.current = 0
      return
    }

    const firstId = messages[0].id
    const lastId = messages[messages.length - 1].id

    if (!initializedRef.current) {
      el.scrollTop = el.scrollHeight
      initializedRef.current = true
    } else if (
      prevFirstIdRef.current !== null &&
      firstId !== prevFirstIdRef.current &&
      lastId === prevLastIdRef.current
    ) {
      const delta = el.scrollHeight - prevScrollHeightRef.current
      if (delta > 0) {
        el.scrollTop += delta
      }
    } else if (prevLastIdRef.current !== null && lastId !== prevLastIdRef.current) {
      const latest = messages[messages.length - 1]
      if (isAtBottom || latest?.senderId === myMemberId) {
        requestAnimationFrame(() => {
          el.scrollTo({ top: el.scrollHeight, behavior: 'smooth' })
        })
      }
    }

    prevFirstIdRef.current = firstId
    prevLastIdRef.current = lastId
    prevScrollHeightRef.current = el.scrollHeight
  }, [messages, isAtBottom, myMemberId])

  useEffect(() => {
    if (isAtBottom && latestMessageId !== null) {
      markLatestAsRead(latestMessageId)
    }
  }, [isAtBottom, latestMessageId, markLatestAsRead])

  useEffect(() => {
    previewUrlRef.current = selectedImage?.previewUrl ?? null
  }, [selectedImage])

  useEffect(() => {
    isMountedRef.current = true
    return () => {
      isMountedRef.current = false
      if (previewUrlRef.current) {
        URL.revokeObjectURL(previewUrlRef.current)
        previewUrlRef.current = null
      }
    }
  }, [])

  const scrollToBottom = (behavior: ScrollBehavior = 'smooth') => {
    const el = scrollRef.current
    if (!el) return
    el.scrollTo({ top: el.scrollHeight, behavior })
    setIsAtBottom(true)
    if (latestMessageId !== null) {
      setSeenLastId(latestMessageId)
      markLatestAsRead(latestMessageId)
    }
  }

  const handleScroll = () => {
    const el = scrollRef.current
    if (!el) return
    prevScrollHeightRef.current = el.scrollHeight
    const distanceFromBottom = el.scrollHeight - el.scrollTop - el.clientHeight
    const nearBottom = distanceFromBottom <= 32
    setIsAtBottom(nearBottom)
    if (nearBottom && latestMessageId !== null) {
      setSeenLastId(latestMessageId)
      markLatestAsRead(latestMessageId)
    }
  }

  const clearSelectedImage = () => {
    if (sendingRef.current || countCodePoints(draft) > 2000) return
    setSelectedImage((prev) => {
      if (prev) URL.revokeObjectURL(prev.previewUrl)
      return null
    })
  }

  const handleImageChange = (event: ChangeEvent<HTMLInputElement>) => {
    const file = event.target.files?.[0]
    event.target.value = ''
    if (!file || sendingRef.current) return

    setComposerError(null)
    if (file.size === 0) {
      setComposerError('빈 파일은 업로드할 수 없어요')
      return
    }
    if (!isAllowedChatImage(file)) {
      setComposerError('JPG, PNG, WEBP, GIF, AVIF 이미지만 첨부할 수 있어요')
      return
    }
    if (file.size > MAX_CHAT_IMAGE_BYTES) {
      setComposerError('이미지 파일 크기는 5MB 이하만 업로드할 수 있어요')
      return
    }

    const previewUrl = URL.createObjectURL(file)
    setSelectedImage((prev) => {
      if (prev) URL.revokeObjectURL(prev.previewUrl)
      return { file, previewUrl }
    })
  }

  const handleSubmit = async () => {
    if (sendingRef.current || countCodePoints(draft) > 2000) return
    const trimmed = draft.trim()
    const imageToSend = selectedImage
    if (!trimmed && !imageToSend) return

    if (!connected) {
      setComposerError('실시간 채팅 서버에 연결 중입니다. 잠시 후 다시 시도해 주세요')
      return
    }

    setComposerError(null)
    sendingRef.current = true
    setIsSending(true)
    try {
      let sent = false
      if (!imageToSend) {
        sent = sendRoomMessage(room.roomId, { type: 'TEXT', content: trimmed })
      } else {
        const uploaded = await uploadChatImage(imageToSend.file)
        sent = sendRoomMessage(room.roomId, {
          type: 'IMAGE',
          fileId: uploaded.fileId,
          content: trimmed || null,
        })
      }

      if (!isMountedRef.current) return
      if (!sent) {
        setComposerError('연결이 불안정해 메시지를 보내지 못했어요')
        return
      }

      setDraft('')
      if (imageToSend) {
        URL.revokeObjectURL(imageToSend.previewUrl)
        setSelectedImage(null)
      }
      setIsAtBottom(true)
      if (latestMessageId !== null) {
        setSeenLastId(latestMessageId)
      }
    } catch (error) {
      if (isMountedRef.current) {
        setComposerError(getErrorMessage(error, '메시지를 보내지 못했어요'))
      }
    } finally {
      sendingRef.current = false
      if (isMountedRef.current) {
        setIsSending(false)
      }
    }
  }

  const handleKeyDown = (event: KeyboardEvent<HTMLTextAreaElement>) => {
    if (event.key === 'Enter' && !event.shiftKey && !event.nativeEvent.isComposing) {
      event.preventDefault()
      void handleSubmit()
    }
  }

  const canSend =
    countCodePoints(draft) <= 2000 &&
    (draft.trim().length > 0 || selectedImage !== null) &&
    connected &&
    !isSending
  const hasUnseenBelow =
    !isAtBottom && latestMessageId !== null && (seenLastId === null || latestMessageId > seenLastId)

  return (
    <>
      <header className="flex items-center justify-between gap-2 border-b border-divider bg-surface px-3 py-2.5">
        <div className="flex min-w-0 items-center gap-2">
          <button
            type="button"
            onClick={onBack}
            aria-label="채팅방 목록으로"
            className="flex h-8 w-8 shrink-0 cursor-pointer items-center justify-center rounded-full text-text transition-colors hover:bg-bg"
          >
            <ArrowLeftIcon className="h-4 w-4" />
          </button>
          <div className="min-w-0">
            <div className="flex items-center gap-1.5">
              <p className="truncate text-small font-bold text-text">{room.name}</p>
              <Badge variant={room.type === 'TEAM' ? 'primary-soft' : 'surface-sub'}>
                {room.type === 'TEAM' ? '팀' : '1:1'}
              </Badge>
            </div>
            <p className="truncate text-caption text-text-sub">{room.teamName}</p>
          </div>
        </div>

        <div className="flex shrink-0 items-center gap-1">
          <button
            type="button"
            onClick={() => onOpenFullPage(room.teamId, room.roomId)}
            className="cursor-pointer rounded-full border border-line px-2.5 py-1 text-caption font-medium text-text-sub transition-colors hover:bg-bg hover:text-text"
          >
            전체 화면
          </button>
          <button
            type="button"
            onClick={onClose}
            aria-label="채팅창 닫기"
            className="flex h-8 w-8 cursor-pointer items-center justify-center rounded-full text-text-sub transition-colors hover:bg-bg hover:text-text"
          >
            <CloseIcon className="h-4 w-4" />
          </button>
        </div>
      </header>

      <div className="relative flex min-h-0 flex-1 flex-col bg-bg">
        <div
          ref={scrollRef}
          onScroll={handleScroll}
          className="flex-1 space-y-3.5 overflow-y-auto px-3.5 py-3.5"
        >
          {messagesQuery.hasNextPage && (
            <div className="flex justify-center">
              <Button
                variant="outline"
                size="sm"
                disabled={messagesQuery.isFetchingNextPage}
                onClick={() => {
                  void messagesQuery.fetchNextPage()
                }}
              >
                {messagesQuery.isFetchingNextPage ? '불러오는 중…' : '이전 대화 더 보기'}
              </Button>
            </div>
          )}

          {messagesQuery.isLoading && messages.length === 0 ? (
            <div className="flex h-full items-center justify-center text-small text-text-sub">
              대화 내역을 불러오고 있어요…
            </div>
          ) : messages.length === 0 ? (
            <div className="flex h-full flex-col items-center justify-center gap-2 text-center">
              <MessageSquareIcon className="h-9 w-9 text-text-disabled" />
              <p className="text-small text-text-sub">첫 메시지를 보내보세요.</p>
            </div>
          ) : (
            messages.map((message, index) => {
              const previous = index > 0 ? messages[index - 1] : undefined
              const showDateDivider = Boolean(
                message.dateLabel && previous?.dateLabel !== message.dateLabel,
              )

              if (message.type === 'SYSTEM') {
                return (
                  <div key={message.id} className="space-y-2.5">
                    {showDateDivider && (
                      <div className="flex justify-center">
                        <span className="rounded-full border border-line bg-surface px-3 py-0.5 text-caption text-text-sub">
                          {message.dateLabel}
                        </span>
                      </div>
                    )}
                    <div className="flex justify-center">
                      <span className="rounded-full bg-surface-sub px-3 py-1 text-caption text-text-sub">
                        {message.content}
                      </span>
                    </div>
                  </div>
                )
              }

              const isMine = message.senderId === myMemberId
              const senderColor = memberColorIndex(message.senderId ?? 1)

              return (
                <div key={message.id} className="space-y-2.5">
                  {showDateDivider && (
                    <div className="flex justify-center">
                      <span className="rounded-full border border-line bg-surface px-3 py-0.5 text-caption text-text-sub">
                        {message.dateLabel}
                      </span>
                    </div>
                  )}

                  {isMine ? (
                    <div className="flex items-end justify-end gap-1.5">
                      <span className="shrink-0 text-[11px] text-text-sub">
                        {message.timeLabel}
                      </span>
                      <div className="max-w-[78%] rounded-popover bg-primary px-3 py-2 text-small text-surface">
                        {message.imageUrl && (
                          <a
                            href={message.imageUrl}
                            target="_blank"
                            rel="noopener noreferrer"
                            className={message.content ? 'mb-1.5 block' : 'block'}
                          >
                            <img
                              src={message.imageUrl}
                              alt="첨부 이미지"
                              loading="lazy"
                              className="max-h-44 rounded-input object-cover"
                            />
                          </a>
                        )}
                        {message.content && (
                          <p className="break-words whitespace-pre-line">{message.content}</p>
                        )}
                      </div>
                    </div>
                  ) : (
                    <div className="flex items-start gap-2">
                      <Avatar
                        name={message.senderNickname}
                        colorIndex={senderColor}
                        size="sm"
                        title={null}
                      />
                      <div className="flex max-w-[78%] min-w-0 flex-col gap-1">
                        <span className="text-caption font-bold text-text">
                          {message.senderNickname}
                        </span>
                        <div className="flex items-end gap-1.5">
                          <div className="rounded-popover border border-line bg-surface px-3 py-2 text-small text-text">
                            {message.imageUrl && (
                              <a
                                href={message.imageUrl}
                                target="_blank"
                                rel="noopener noreferrer"
                                className={message.content ? 'mb-1.5 block' : 'block'}
                              >
                                <img
                                  src={message.imageUrl}
                                  alt="첨부 이미지"
                                  loading="lazy"
                                  className="max-h-44 rounded-input object-cover"
                                />
                              </a>
                            )}
                            {message.content && (
                              <p className="break-words whitespace-pre-line">{message.content}</p>
                            )}
                          </div>
                          <span className="shrink-0 text-[11px] text-text-sub">
                            {message.timeLabel}
                          </span>
                        </div>
                      </div>
                    </div>
                  )}
                </div>
              )
            })
          )}
        </div>

        {(!isAtBottom || hasUnseenBelow) && (
          <div className="pointer-events-none absolute inset-x-0 bottom-3 flex justify-center">
            <button
              type="button"
              onClick={() => scrollToBottom('smooth')}
              className="pointer-events-auto inline-flex cursor-pointer items-center gap-1.5 rounded-full border border-line-strong bg-surface px-3 py-1.5 text-caption font-medium text-text shadow-pop transition-colors hover:bg-bg"
            >
              <ArrowDownIcon className="h-3.5 w-3.5 text-primary" />
              <span>{hasUnseenBelow ? '새 메시지' : '맨 아래로'}</span>
            </button>
          </div>
        )}
      </div>

      <footer className="border-t border-divider bg-surface p-2.5">
        {composerError && (
          <p role="alert" className="mb-1.5 text-caption text-danger">
            {composerError}
          </p>
        )}

        {selectedImage && (
          <div className="mb-2 flex items-center justify-between gap-2 rounded-input border border-line bg-bg px-2.5 py-1.5">
            <div className="flex min-w-0 items-center gap-2">
              <img
                src={selectedImage.previewUrl}
                alt="선택한 이미지 미리보기"
                className="h-10 w-10 shrink-0 rounded object-cover"
              />
              <div className="min-w-0">
                <p className="truncate text-caption font-medium text-text">
                  {selectedImage.file.name}
                </p>
                <p className="text-[11px] text-text-sub">
                  {formatFileSize(selectedImage.file.size)}
                </p>
              </div>
            </div>
            <button
              type="button"
              onClick={clearSelectedImage}
              disabled={isSending}
              aria-label="첨부 이미지 제거"
              className="flex h-6 w-6 shrink-0 cursor-pointer items-center justify-center rounded-full text-text-sub hover:bg-surface hover:text-text"
            >
              <CloseIcon className="h-3.5 w-3.5" />
            </button>
          </div>
        )}

        <div className="flex items-end gap-1.5">
          <input
            ref={fileInputRef}
            type="file"
            accept="image/jpeg,image/png,image/webp,image/gif,image/avif,.jpg,.jpeg,.png,.webp,.gif,.avif"
            onChange={handleImageChange}
            className="hidden"
          />
          <button
            type="button"
            disabled={isSending}
            onClick={() => fileInputRef.current?.click()}
            aria-label="이미지 첨부"
            className="flex h-9 w-9 shrink-0 cursor-pointer items-center justify-center rounded-input border border-line bg-surface text-text-sub transition-colors hover:bg-bg hover:text-text disabled:opacity-50"
          >
            <ImagePlusIcon className="h-4 w-4" />
          </button>

          <textarea
            value={draft}
            readOnly={isSending}
            onChange={(event) => {
              setDraft(event.target.value)
              if (composerError) setComposerError(null)
            }}
            onKeyDown={handleKeyDown}
            rows={1}
            placeholder={connected ? '메시지를 입력하세요 (Enter: 전송)' : '채팅 서버에 연결 중…'}
            className="max-h-24 min-h-9 flex-1 resize-none rounded-input border border-line-input bg-surface px-3 py-1.5 text-small text-text placeholder:text-text-disabled focus:border-primary focus:outline-none"
          />

          <span className="text-caption text-text-sub" role="status">
            {countCodePoints(draft)}/2000
          </span>

          <Button
            variant="primary"
            size="sm"
            disabled={!canSend}
            onClick={() => {
              void handleSubmit()
            }}
            className="h-9 shrink-0 px-3"
          >
            {isSending ? '…' : '전송'}
          </Button>
        </div>
      </footer>
    </>
  )
}

interface FloatingChatMessengerProps {
  myMemberId: number
  connected: boolean
  sendRoomMessage: (roomId: number, payload: ChatSendPayload) => boolean
  currentWorkspaceTeamId: number | null
  hideLauncher: boolean
  hasMobileBottomBar?: boolean
}

/** 사내 메신저 스타일 우하단 플로팅 채팅 위젯 (워크스페이스 내·외 전 화면 공용) */
export function FloatingChatMessenger({
  myMemberId,
  connected,
  sendRoomMessage,
  currentWorkspaceTeamId,
  hideLauncher,
  hasMobileBottomBar = false,
}: FloatingChatMessengerProps) {
  const navigate = useNavigate()
  const isOpen = useFloatingChatStore((s) => s.isOpen)
  const activeRoomId = useFloatingChatStore((s) => s.activeRoomId)
  const toggleMessenger = useFloatingChatStore((s) => s.toggleMessenger)
  const closeMessenger = useFloatingChatStore((s) => s.closeMessenger)
  const openRoom = useFloatingChatStore((s) => s.openRoom)
  const backToRoomList = useFloatingChatStore((s) => s.backToRoomList)

  const [filterTab, setFilterTab] = useState<FilterTab>('team')
  const roomsQuery = useMyChatRooms(true)
  const allRooms = useMemo(() => roomsQuery.data ?? [], [roomsQuery.data])

  const totalUnread = useMemo(
    () => allRooms.reduce((sum, room) => sum + room.unreadCount, 0),
    [allRooms],
  )

  const effectiveTab: FilterTab =
    currentWorkspaceTeamId === null && filterTab === 'team' ? 'all' : filterTab

  const filteredRooms = useMemo(() => {
    if (effectiveTab === 'team' && currentWorkspaceTeamId !== null) {
      return allRooms.filter((room) => room.teamId === currentWorkspaceTeamId)
    }
    if (effectiveTab === 'unread') {
      return allRooms.filter((room) => room.unreadCount > 0)
    }
    return allRooms
  }, [allRooms, effectiveTab, currentWorkspaceTeamId])

  const activeRoom = useMemo(
    () => allRooms.find((room) => room.roomId === activeRoomId) ?? null,
    [allRooms, activeRoomId],
  )

  useEffect(() => {
    if (!isOpen) return
    const handleKeyDown = (event: KeyboardEvent | globalThis.KeyboardEvent) => {
      if (event.key === 'Escape') {
        closeMessenger()
      }
    }
    window.addEventListener('keydown', handleKeyDown)
    return () => window.removeEventListener('keydown', handleKeyDown)
  }, [isOpen, closeMessenger])

  const handleOpenFullPage = (teamId: number, roomId: number) => {
    closeMessenger()
    navigate(`/workspaces/${teamId}/chat?roomId=${roomId}`)
  }

  return (
    <>
      {isOpen && (
        <section
          aria-label="미니 채팅 메신저"
          className={[
            'fixed right-4 bottom-[88px] z-40 flex h-[min(560px,calc(100dvh-116px))] w-[min(390px,calc(100vw-32px))] flex-col overflow-hidden rounded-[20px] border border-line bg-surface shadow-modal sm:right-6',
            hasMobileBottomBar && 'max-md:bottom-[152px] max-md:h-[min(560px,calc(100dvh-180px))]',
          ]
            .filter(Boolean)
            .join(' ')}
        >
          {activeRoom ? (
            <FloatingRoomView
              key={activeRoom.roomId}
              room={activeRoom}
              myMemberId={myMemberId}
              connected={connected}
              sendRoomMessage={sendRoomMessage}
              onBack={backToRoomList}
              onOpenFullPage={handleOpenFullPage}
              onClose={closeMessenger}
            />
          ) : (
            <>
              <header className="flex items-center justify-between gap-2 border-b border-divider px-4 py-3">
                <div className="flex items-center gap-2">
                  <h2 className="text-body font-bold text-text">채팅</h2>
                  <CountBadge count={totalUnread} />
                  <span
                    title={connected ? '실시간 연결됨' : '연결 중'}
                    className={[
                      'h-2 w-2 rounded-full',
                      connected ? 'bg-success' : 'bg-text-disabled',
                    ].join(' ')}
                  />
                </div>
                <button
                  type="button"
                  onClick={closeMessenger}
                  aria-label="채팅창 닫기"
                  className="flex h-8 w-8 cursor-pointer items-center justify-center rounded-full text-text-sub transition-colors hover:bg-bg hover:text-text"
                >
                  <CloseIcon className="h-4 w-4" />
                </button>
              </header>

              <div className="flex items-center gap-1.5 border-b border-divider bg-bg px-3 py-2">
                {currentWorkspaceTeamId !== null && (
                  <button
                    type="button"
                    onClick={() => setFilterTab('team')}
                    className={[
                      'cursor-pointer rounded-full px-3 py-1 text-caption font-medium transition-colors',
                      effectiveTab === 'team'
                        ? 'bg-primary text-surface'
                        : 'bg-surface text-text-sub hover:text-text',
                    ].join(' ')}
                  >
                    현재 팀
                  </button>
                )}
                <button
                  type="button"
                  onClick={() => setFilterTab('all')}
                  className={[
                    'cursor-pointer rounded-full px-3 py-1 text-caption font-medium transition-colors',
                    effectiveTab === 'all'
                      ? 'bg-primary text-surface'
                      : 'bg-surface text-text-sub hover:text-text',
                  ].join(' ')}
                >
                  {currentWorkspaceTeamId !== null ? '전체 팀' : '전체'}
                </button>
                <button
                  type="button"
                  onClick={() => setFilterTab('unread')}
                  className={[
                    'cursor-pointer rounded-full px-3 py-1 text-caption font-medium transition-colors',
                    effectiveTab === 'unread'
                      ? 'bg-primary text-surface'
                      : 'bg-surface text-text-sub hover:text-text',
                  ].join(' ')}
                >
                  안 읽음
                </button>
              </div>

              <div className="flex-1 overflow-y-auto">
                {roomsQuery.isLoading && allRooms.length === 0 ? (
                  <div className="flex h-full items-center justify-center text-small text-text-sub">
                    채팅방을 불러오고 있어요…
                  </div>
                ) : roomsQuery.isError && allRooms.length === 0 ? (
                  <div className="flex h-full flex-col items-center justify-center gap-3 px-6 text-center">
                    <p className="text-small text-text-sub">채팅방 목록을 불러오지 못했어요</p>
                    <Button
                      variant="outline"
                      size="sm"
                      onClick={() => {
                        void roomsQuery.refetch()
                      }}
                    >
                      다시 시도
                    </Button>
                  </div>
                ) : filteredRooms.length === 0 ? (
                  <div className="flex h-full flex-col items-center justify-center gap-3 px-6 text-center">
                    <MessageSquareIcon className="h-10 w-10 text-text-disabled" />
                    <p className="text-small text-text-sub">
                      {effectiveTab === 'unread'
                        ? '읽지 않은 채팅이 없어요'
                        : '참여 중인 채팅방이 없어요'}
                    </p>
                    {allRooms.length === 0 && (
                      <Link
                        to="/posts"
                        onClick={closeMessenger}
                        className="inline-flex h-9 items-center rounded-full bg-primary px-4 text-caption font-bold text-surface transition-colors hover:bg-primary-hover"
                      >
                        팀원 모집 보러 가기
                      </Link>
                    )}
                  </div>
                ) : (
                  <ul className="divide-y divide-divider">
                    {filteredRooms.map((room) => (
                      <li key={room.roomId}>
                        <button
                          type="button"
                          onClick={() => openRoom(room.teamId, room.roomId)}
                          className={[
                            'flex w-full cursor-pointer flex-col gap-1 px-4 py-3 text-left transition-colors hover:bg-bg',
                            room.isTeamEnded ? 'opacity-60' : '',
                          ].join(' ')}
                        >
                          <div className="flex items-center justify-between gap-2">
                            <div className="flex min-w-0 items-center gap-1.5">
                              <Badge variant={room.type === 'TEAM' ? 'primary' : 'surface-sub'}>
                                {room.type === 'TEAM' ? '팀채팅' : '1:1'}
                              </Badge>
                              {effectiveTab !== 'team' && (
                                <span className="truncate text-caption text-text-sub">
                                  {room.teamName}
                                </span>
                              )}
                              {room.isTeamEnded && <Badge variant="surface-sub">종료</Badge>}
                            </div>
                            <span className="shrink-0 text-caption text-text-sub">
                              {formatRoomTimeLabel(room.lastMessage?.createdAt)}
                            </span>
                          </div>

                          <p className="truncate text-small font-bold text-text">{room.name}</p>

                          <div className="flex items-center justify-between gap-2">
                            <p className="truncate text-caption text-text-sub">
                              {room.lastMessage?.content ?? '아직 나눈 대화가 없습니다'}
                            </p>
                            <CountBadge count={room.unreadCount} />
                          </div>
                        </button>
                      </li>
                    ))}
                  </ul>
                )}
              </div>
            </>
          )}
        </section>
      )}

      {(!hideLauncher || isOpen) && (
        <button
          type="button"
          onClick={toggleMessenger}
          aria-label={isOpen ? '채팅창 닫기' : '채팅 메신저 열기'}
          aria-expanded={isOpen}
          className={[
            'fixed right-5 bottom-5 z-40 flex h-14 w-14 cursor-pointer items-center justify-center rounded-full bg-primary text-surface shadow-modal transition-transform hover:scale-105 hover:bg-primary-hover focus:ring-2 focus:ring-primary/40 focus:outline-none',
            hasMobileBottomBar && 'max-md:bottom-[84px]',
          ]
            .filter(Boolean)
            .join(' ')}
        >
          {isOpen ? <CloseIcon className="h-6 w-6" /> : <MessageSquareIcon className="h-6 w-6" />}
          {!isOpen && totalUnread > 0 && (
            <span className="absolute -top-1 -right-1 flex h-5 min-w-5 items-center justify-center rounded-full bg-danger px-1.5 text-[11px] font-bold text-surface">
              {totalUnread > 99 ? '99+' : totalUnread}
            </span>
          )}
        </button>
      )}
    </>
  )
}
