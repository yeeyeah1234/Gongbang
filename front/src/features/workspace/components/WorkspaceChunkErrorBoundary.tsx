import { Component, type ReactNode } from 'react'
import { Button } from '../../../components/ui/Button'

interface WorkspaceChunkErrorBoundaryProps {
  children: ReactNode
  className?: string
}

interface WorkspaceChunkErrorBoundaryState {
  hasError: boolean
}

/**
 * lazy 청크 로딩이 자동 새로고침 이후에도 실패했을 때 헤더·탭은 남기고 해당 영역만 안내한다.
 */
export class WorkspaceChunkErrorBoundary extends Component<
  WorkspaceChunkErrorBoundaryProps,
  WorkspaceChunkErrorBoundaryState
> {
  state: WorkspaceChunkErrorBoundaryState = { hasError: false }

  static getDerivedStateFromError(): WorkspaceChunkErrorBoundaryState {
    return { hasError: true }
  }

  render() {
    if (this.state.hasError) {
      const containerClassName = this.props.className
        ? `flex flex-1 flex-col items-center justify-center gap-4 px-5 py-12 text-center ${this.props.className}`
        : 'flex flex-1 flex-col items-center justify-center gap-4 px-5 py-12 text-center'
      return (
        <div role="alert" className={containerClassName}>
          <div className="flex flex-col items-center gap-1">
            <p className="text-body text-text-sub">화면을 불러오지 못했어요</p>
            <p className="text-small text-text-sub">
              새 버전이 배포됐을 수 있어요. 새로고침해 주세요.
            </p>
          </div>
          <Button onClick={() => window.location.reload()}>새로고침</Button>
        </div>
      )
    }

    return this.props.children
  }
}
