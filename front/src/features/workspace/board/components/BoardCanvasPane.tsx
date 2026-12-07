import { Suspense } from 'react'
import { WorkspaceChunkErrorBoundary } from '../../components/WorkspaceChunkErrorBoundary'
import { lazyWithReload } from '../../lazyWithReload'
import { NoticeSkeleton } from '../../notice/components/NoticeStates'
import type { BoardCanvasProps } from './BoardCanvas'

// Excalidraw + Yjs + Hocuspocus가 커서 보드를 처음 열 때만 내려받는다 (DocumentEditorPane과 같은 방식)
const BoardCanvas = lazyWithReload(() => import('./BoardCanvas'))

export function BoardCanvasPane(props: BoardCanvasProps) {
  return (
    <WorkspaceChunkErrorBoundary>
      <Suspense fallback={<NoticeSkeleton />}>
        <BoardCanvas {...props} />
      </Suspense>
    </WorkspaceChunkErrorBoundary>
  )
}
