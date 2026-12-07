import type { ReactNode } from 'react'
import { ArrowLeftIcon } from '../../../components/icons/Icons'
import { Badge } from '../../../components/ui/Badge'
import { getDeadlineBadge } from '../deadline'
import type { WorkspaceOnlineMember } from '../types'
import { WorkspacePresenceAvatars } from './WorkspacePresenceAvatars'

interface WorkspaceHeaderProps {
  teamName: string
  contestTitle: string | null
  deadline: string | null
  // 로그인한 나. 항상 맨 앞에 그리고 「접속 중」에 센다 (null이면 그리지 않음)
  self: WorkspaceOnlineMember | null
  // 실시간 접속자. 나를 넣어도 빼도 된다 (memberId로 중복 제거)
  onlineMembers: WorkspaceOnlineMember[]
  onBack: () => void
  // 헤더 오른쪽 끝 추가 요소 (예: 알림 종). dev 미리보기에서는 넘기지 않는다
  rightAction?: ReactNode
  // 미리보기·테스트용. 기본은 오늘
  today?: Date
}

// WS-02 워크스페이스 헤더 (높이 96, 흰 배경, 아래 divider)
export function WorkspaceHeader({
  teamName,
  contestTitle,
  deadline,
  self,
  onlineMembers,
  onBack,
  rightAction,
  today,
}: WorkspaceHeaderProps) {
  const badge = getDeadlineBadge(deadline, today)

  return (
    <header className="h-16 shrink-0 border-b border-divider bg-surface sm:h-24">
      <div className="mx-auto flex h-full max-w-[1680px] items-center justify-between gap-2 px-4 sm:gap-4 sm:px-6 lg:px-12 xl:px-[120px]">
        <div className="flex min-w-0 flex-1 items-center gap-2 sm:gap-3">
          <button
            type="button"
            onClick={onBack}
            aria-label="워크스페이스 목록"
            title="워크스페이스 목록"
            className="flex h-9 w-9 shrink-0 cursor-pointer items-center justify-center rounded-full border border-line-strong bg-surface text-text transition-colors hover:bg-bg sm:h-10 sm:w-10"
          >
            <ArrowLeftIcon className="h-5 w-5" />
          </button>
          <div className="flex min-w-0 flex-1 flex-col justify-center">
            <div className="flex min-w-0 items-center gap-1.5 sm:gap-2">
              <h1
                className="min-w-0 truncate text-body font-bold text-text sm:text-subheading lg:text-heading"
                title={teamName}
              >
                {teamName}
              </h1>
              {/* D-7부터 danger-soft, 그 전과 「종료」는 surface-sub */}
              {badge && (
                <Badge variant={badge.tone === 'danger' ? 'danger-soft' : 'surface-sub'}>
                  {badge.label}
                </Badge>
              )}
            </div>
            {contestTitle && (
              <p
                className="mt-0.5 hidden min-w-0 truncate text-small font-normal text-text-sub sm:block"
                title={contestTitle}
              >
                {contestTitle}
              </p>
            )}
          </div>
        </div>

        <div className="flex shrink-0 items-center gap-1.5 sm:gap-3">
          <WorkspacePresenceAvatars self={self} onlineMembers={onlineMembers} />
          {rightAction && <div className="shrink-0">{rightAction}</div>}
        </div>
      </div>
    </header>
  )
}
