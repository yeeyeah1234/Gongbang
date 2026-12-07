import { Suspense } from 'react'
import { WorkspaceChunkErrorBoundary } from '../features/workspace/components/WorkspaceChunkErrorBoundary'
import { lazyWithReload } from '../features/workspace/lazyWithReload'
import { NoticeSkeleton } from '../features/workspace/notice/components/NoticeStates'

// FullCalendar가 커서 캘린더 탭을 처음 열 때만 내려받는다 (router.tsx는 컴포넌트만 내보내는 파일이 아니라 여기 둔다)
const WorkspaceCalendarPage = lazyWithReload(() => import('./WorkspaceCalendarPage'))

export default function WorkspaceCalendarRoute() {
  return (
    // 받는 동안은 공지 탭과 같은 로딩 표시 (1초 넘으면 스켈레톤)
    <WorkspaceChunkErrorBoundary className="rounded-card border border-line bg-surface">
      <Suspense fallback={<NoticeSkeleton />}>
        <WorkspaceCalendarPage />
      </Suspense>
    </WorkspaceChunkErrorBoundary>
  )
}
