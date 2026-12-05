import { useEffect, useSyncExternalStore } from 'react'
import { Outlet, useLocation } from 'react-router'
import { useIsLoggedIn, useLoginMember } from '../../auth/store'
import { useFloatingChatStore } from '../floatingStore'
import { useGlobalChatRealtime } from '../useGlobalChatRealtime'
import { ChatToastStack } from './ChatToastStack'
import { FloatingChatMessenger } from './FloatingChatMessenger'

const EXCLUDED_PATH_PREFIXES = [
  '/login',
  '/signup',
  '/find-email',
  '/find-password',
  '/restore',
  '/oauth/callback',
  '/mypage/nickname',
]

const MOBILE_BOTTOM_BAR_SELECTOR = '.fixed.inset-x-0.bottom-0'

function subscribeMobileBottomBar(onStoreChange: () => void) {
  if (typeof document === 'undefined' || !document.body) {
    return () => {}
  }
  const observer = new MutationObserver(() => {
    onStoreChange()
  })
  observer.observe(document.body, {
    childList: true,
    subtree: true,
    attributes: true,
    attributeFilter: ['class'],
  })
  return () => observer.disconnect()
}

function getMobileBottomBarSnapshot(): boolean {
  if (typeof document === 'undefined') return false
  return document.querySelector(MOBILE_BOTTOM_BAR_SELECTOR) !== null
}

function useHasMobileBottomBar(): boolean {
  return useSyncExternalStore(subscribeMobileBottomBar, getMobileBottomBarSnapshot, () => false)
}

function GlobalChatLayer({
  myMemberId,
  currentWorkspaceTeamId,
  hideLauncher,
  showChat,
}: {
  myMemberId: number
  currentWorkspaceTeamId: number | null
  hideLauncher: boolean
  showChat: boolean
}) {
  const realtime = useGlobalChatRealtime({
    myMemberId,
    enabled: true,
    chatUiEnabled: showChat,
  })
  const hasMobileBottomBar = useHasMobileBottomBar()

  // 관리자 화면에서도 개인 이벤트 구독은 유지하고 채팅 UI만 숨긴다.
  if (!showChat) return null

  return (
    <>
      <FloatingChatMessenger
        myMemberId={myMemberId}
        connected={realtime.connected}
        sendRoomMessage={realtime.sendRoomMessage}
        currentWorkspaceTeamId={currentWorkspaceTeamId}
        hideLauncher={hideLauncher}
        hasMobileBottomBar={hasMobileBottomBar}
      />
      <ChatToastStack hasMobileBottomBar={hasMobileBottomBar} />
    </>
  )
}

/**
 * 일반·워크스페이스·관리자 화면의 개인 이벤트 연결을 유지하는 전역 레이어.
 * 페이지 이동·탭 전환 시에도 STOMP 연결, 카톡형 팝업 알림, 우하단 미니 메신저가 끊기지 않고 유지된다.
 */
export function GlobalChatShell() {
  const isLoggedIn = useIsLoggedIn()
  const loginMember = useLoginMember()
  const { pathname } = useLocation()
  const clearAll = useFloatingChatStore((s) => s.clearAll)

  useEffect(() => {
    if (!isLoggedIn || !loginMember) {
      clearAll()
    }
  }, [isLoggedIn, loginMember, clearAll])

  const isExcludedRoute = EXCLUDED_PATH_PREFIXES.some((prefix) => pathname.startsWith(prefix))
  const wsMatch = pathname.match(/^\/workspaces\/(\d+)(?:\/([^/]+))?/)
  const currentWorkspaceTeamId = wsMatch ? Number(wsMatch[1]) : null
  const isFullChatPage = wsMatch ? (wsMatch[2] ?? 'chat') === 'chat' : false

  const activeMemberId = isLoggedIn && !isExcludedRoute && loginMember ? loginMember.memberId : null

  return (
    <>
      <Outlet />
      {activeMemberId !== null && (
        <GlobalChatLayer
          myMemberId={activeMemberId}
          currentWorkspaceTeamId={currentWorkspaceTeamId}
          hideLauncher={isFullChatPage}
          showChat={!pathname.startsWith('/admin')}
        />
      )}
    </>
  )
}
