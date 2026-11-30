import { create } from 'zustand'
import type { ChatToastItem } from './types'

const MAX_TOASTS = 3

interface FloatingChatState {
  isOpen: boolean
  activeTeamId: number | null
  activeRoomId: number | null
  /** 전체 화면 채팅 탭에서 현재 보고 있는 방 ID (보고 있는 방은 팝업 알림을 띄우지 않는다). */
  fullPageViewingRoomId: number | null
  toasts: ChatToastItem[]
  openMessenger: () => void
  closeMessenger: () => void
  toggleMessenger: () => void
  openRoom: (teamId: number, roomId: number) => void
  backToRoomList: () => void
  setFullPageViewingRoomId: (roomId: number | null) => void
  pushToast: (toast: ChatToastItem) => void
  dismissToast: (id: string) => void
  clearAll: () => void
}

export const useFloatingChatStore = create<FloatingChatState>((set) => ({
  isOpen: false,
  activeTeamId: null,
  activeRoomId: null,
  fullPageViewingRoomId: null,
  toasts: [],
  openMessenger: () => set({ isOpen: true }),
  closeMessenger: () => set({ isOpen: false }),
  toggleMessenger: () => set((state) => ({ isOpen: !state.isOpen })),
  openRoom: (teamId, roomId) =>
    set({
      isOpen: true,
      activeTeamId: teamId,
      activeRoomId: roomId,
    }),
  backToRoomList: () =>
    set({
      activeTeamId: null,
      activeRoomId: null,
    }),
  setFullPageViewingRoomId: (roomId) => set({ fullPageViewingRoomId: roomId }),
  pushToast: (toast) =>
    set((state) => {
      const filtered = state.toasts.filter((item) => item.messageId !== toast.messageId)
      return { toasts: [toast, ...filtered].slice(0, MAX_TOASTS) }
    }),
  dismissToast: (id) =>
    set((state) => ({
      toasts: state.toasts.filter((item) => item.id !== id),
    })),
  clearAll: () =>
    set({
      isOpen: false,
      activeTeamId: null,
      activeRoomId: null,
      fullPageViewingRoomId: null,
      toasts: [],
    }),
}))
