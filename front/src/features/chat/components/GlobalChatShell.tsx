import { useEffect } from 'react'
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
  '/admin',
]

function GlobalChatLayer({
  myMemberId,
  currentWorkspaceTeamId,
  hideLauncher,
}: {
  myMemberId: number
  currentWorkspaceTeamId: number | null
  hideLauncher: boolean
}) {
  const realtime = useGlobalChatRealtime({
    myMemberId,
    enabled: true,
  })

  return (
    <>
      <FloatingChatMessenger
        myMemberId={myMemberId}
        connected={realtime.connected}
        sendRoomMessage={realtime.sendRoomMessage}
        currentWorkspaceTeamId={currentWorkspaceTeamId}
        hideLauncher={hideLauncher}
      />
      <ChatToastStack />
    </>
  )
}

/**
 * 일반 화면(SiteLayout)과 워크스페이스 화면을 모두 감싸는 전역 채팅 레이어.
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
        />
      )}
    </>
  )
}
