import type { Client, StompSubscription } from '@stomp/stompjs'
import { useQueryClient } from '@tanstack/react-query'
import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { workspaceKeys } from '../workspace/hooks'
import { refreshNotificationData } from '../notification/hooks'
import { useFloatingChatStore } from './floatingStore'
import {
  appendChatMessageToCache,
  applyMyRoomListUpdateToCache,
  applyRoomListUpdateToCache,
  chatKeys,
} from './hooks'
import { createStompClient, safeJsonParse, unsubscribeSafely } from './stomp'
import type {
  ChatMemberEventPayload,
  ChatMessageApiItem,
  ChatRoomListUpdateEvent,
  ChatSendPayload,
  UserEventPayload,
} from './types'

const MAX_SEEN_MESSAGE_IDS = 200

interface UseGlobalChatRealtimeOptions {
  myMemberId: number | null
  enabled: boolean
  chatUiEnabled?: boolean
}

export interface GlobalChatRealtimeBridge {
  connected: boolean
  sendRoomMessage: (roomId: number, payload: ChatSendPayload) => boolean
}

/**
 * 로그인 상태 동안 유지되는 전역 채팅 STOMP 연결.
 * - `/sub/members/{memberId}/events`를 구독해 채팅 알림 팝업(카톡형)과 전체 채팅방 안읽음 수를 갱신한다.
 * - 우하단 미니 메신저에서 특정 방이 열려 있을 때만 `/sub/chat-rooms/{roomId}`를 추가 구독한다.
 */
export function useGlobalChatRealtime({
  myMemberId,
  enabled,
  chatUiEnabled = true,
}: UseGlobalChatRealtimeOptions): GlobalChatRealtimeBridge {
  const queryClient = useQueryClient()
  const [connected, setConnected] = useState(false)

  const isOpen = useFloatingChatStore((s) => s.isOpen)
  const activeRoomId = useFloatingChatStore((s) => s.activeRoomId)

  const clientRef = useRef<Client | null>(null)
  const roomSubRef = useRef<{ roomId: number; sub: StompSubscription } | null>(null)
  const seenMessageIdsRef = useRef<number[]>([])
  const chatUiEnabledRef = useRef(chatUiEnabled)

  useEffect(() => {
    chatUiEnabledRef.current = chatUiEnabled
  }, [chatUiEnabled])

  const subscribeActiveRoom = useCallback(
    (client: Client, roomId: number) => {
      if (!client.connected) return
      if (roomSubRef.current?.roomId === roomId) return
      if (roomSubRef.current) {
        unsubscribeSafely(roomSubRef.current.sub)
        roomSubRef.current = null
      }
      const sub = client.subscribe(`/sub/chat-rooms/${roomId}`, (frame) => {
        const msg = safeJsonParse<ChatMessageApiItem>(frame)
        if (!msg) return
        appendChatMessageToCache(queryClient, roomId, msg)
      })
      roomSubRef.current = { roomId, sub }
      // 관리자 화면에서 구독을 쉬는 동안 도착한 메시지도 복귀 시 보정한다.
      void queryClient.invalidateQueries({ queryKey: chatKeys.messages(roomId) })
    },
    [queryClient],
  )

  useEffect(() => {
    if (!enabled || myMemberId === null) {
      return
    }

    const baseSubs: StompSubscription[] = []
    let hasConnectedOnce = false

    const client = createStompClient({
      onConnect: (connectedClient) => {
        setConnected(true)

        baseSubs.push(
          connectedClient.subscribe(`/sub/members/${myMemberId}/events`, (frame) => {
            const event = safeJsonParse<UserEventPayload>(frame)
            if (!event) return

            if (event.type === 'NOTIFICATION_CREATED') {
              void refreshNotificationData(queryClient)
              return
            }

            if (event.type === 'CHAT_MESSAGE' && event.payload) {
              const payload = event.payload as unknown as ChatMemberEventPayload
              if (typeof payload.roomId !== 'number' || typeof payload.teamId !== 'number') {
                return
              }

              const myUpdated = applyMyRoomListUpdateToCache(queryClient, {
                roomId: payload.roomId,
                lastMessage: payload.lastMessage,
                unreadCount: payload.unreadCount,
              })
              if (!myUpdated) {
                void queryClient.invalidateQueries({ queryKey: chatKeys.myRooms() })
              }

              applyRoomListUpdateToCache(queryClient, payload.teamId, {
                teamId: payload.teamId,
                roomId: payload.roomId,
                lastMessage: payload.lastMessage,
                unreadCount: payload.unreadCount,
                updatedAt: payload.updatedAt,
              })

              const store = useFloatingChatStore.getState()
              const isSelfMessage = payload.senderId === myMemberId
              const isSystemMessage = payload.messageType === 'SYSTEM'
              const isViewingInFullPage = store.fullPageViewingRoomId === payload.roomId
              const isViewingInPopup =
                chatUiEnabledRef.current && store.isOpen && store.activeRoomId === payload.roomId
              const alreadySeen = seenMessageIdsRef.current.includes(payload.messageId)

              if (
                chatUiEnabledRef.current &&
                !isSelfMessage &&
                !isSystemMessage &&
                !isViewingInFullPage &&
                !isViewingInPopup &&
                !alreadySeen
              ) {
                seenMessageIdsRef.current = [payload.messageId, ...seenMessageIdsRef.current].slice(
                  0,
                  MAX_SEEN_MESSAGE_IDS,
                )

                const preview =
                  payload.content && payload.content.trim().length > 0
                    ? payload.content
                    : payload.messageType === 'IMAGE'
                      ? '사진을 보냈습니다.'
                      : '새 메시지가 도착했어요.'

                store.pushToast({
                  id: `${payload.roomId}-${payload.messageId}`,
                  messageId: payload.messageId,
                  teamId: payload.teamId,
                  teamName: payload.teamName || '팀 채팅',
                  roomId: payload.roomId,
                  roomType: payload.roomType,
                  roomName: payload.roomName || payload.teamName || '채팅',
                  senderId: payload.senderId,
                  senderNickname: payload.senderNickname || '팀원',
                  senderProfileImageUrl: payload.senderProfileImageUrl ?? null,
                  preview,
                  createdAt: payload.updatedAt,
                })
              }
              return
            }

            if (event.type === 'CHAT_ROOM_READ' && event.payload) {
              const readEvent = event.payload as unknown as ChatRoomListUpdateEvent
              if (typeof readEvent.roomId !== 'number' || typeof readEvent.teamId !== 'number') {
                return
              }
              applyMyRoomListUpdateToCache(queryClient, {
                roomId: readEvent.roomId,
                lastMessage: readEvent.lastMessage,
                unreadCount: 0,
              })
              applyRoomListUpdateToCache(queryClient, readEvent.teamId, {
                ...readEvent,
                unreadCount: 0,
              })
              return
            }

            if (event.type === 'KICKED') {
              void queryClient.invalidateQueries({ queryKey: chatKeys.myRooms() })
              void queryClient.invalidateQueries({ queryKey: workspaceKeys.myTeams() })
              const kickedTeamId = event.payload?.teamId
              const store = useFloatingChatStore.getState()
              if (typeof kickedTeamId === 'number' && store.activeTeamId === kickedTeamId) {
                store.backToRoomList()
              }
            }
          }),
        )

        const store = useFloatingChatStore.getState()
        if (chatUiEnabledRef.current && store.isOpen && store.activeRoomId !== null) {
          subscribeActiveRoom(connectedClient, store.activeRoomId)
        }

        const isReconnect = hasConnectedOnce
        // 최초 연결 전·재연결 중 놓친 알림도 서버 값으로 맞춘다.
        void refreshNotificationData(queryClient)
        hasConnectedOnce = true
        if (isReconnect) {
          void queryClient.invalidateQueries({ queryKey: chatKeys.myRooms() })
          if (store.isOpen && store.activeRoomId !== null) {
            void queryClient.invalidateQueries({ queryKey: chatKeys.messages(store.activeRoomId) })
          }
          if (store.isOpen && store.activeTeamId !== null) {
            void queryClient.invalidateQueries({ queryKey: chatKeys.rooms(store.activeTeamId) })
          }
        }
      },
      onDisconnect: () => {
        setConnected(false)
        roomSubRef.current = null
      },
    })

    clientRef.current = client
    client.activate()

    return () => {
      setConnected(false)
      baseSubs.forEach(unsubscribeSafely)
      if (roomSubRef.current) {
        unsubscribeSafely(roomSubRef.current.sub)
        roomSubRef.current = null
      }
      clientRef.current = null
      void client.deactivate()
    }
  }, [myMemberId, enabled, queryClient, subscribeActiveRoom])

  // 미니 메신저 팝업에서 열린 방이 바뀌면 /sub/chat-rooms/{roomId} 구독 동기화
  useEffect(() => {
    const client = clientRef.current
    if (!client?.connected) return

    if (!chatUiEnabled || !isOpen || activeRoomId === null) {
      if (roomSubRef.current) {
        unsubscribeSafely(roomSubRef.current.sub)
        roomSubRef.current = null
      }
      return
    }

    subscribeActiveRoom(client, activeRoomId)
  }, [chatUiEnabled, isOpen, activeRoomId, connected, subscribeActiveRoom])

  const sendRoomMessage = useCallback((roomId: number, payload: ChatSendPayload): boolean => {
    const client = clientRef.current
    if (!client?.connected) return false
    client.publish({
      destination: `/pub/chat-rooms/${roomId}/send`,
      body: JSON.stringify(payload),
    })
    return true
  }, [])

  return useMemo(
    () => ({
      connected,
      sendRoomMessage,
    }),
    [connected, sendRoomMessage],
  )
}
