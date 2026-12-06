import { useState } from 'react'
import { useSearchParams } from 'react-router'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Button } from '../../components/ui/Button'
import { getErrorMessage } from '../../api/errors'
import { commandAdmin, readAdmin } from '../../features/admin/operations'

interface UnlockRequest {
  id: number
  targetId: number
  targetNickname: string
  status: string
  approvals: number
  rejections: number
  requiredApprovals: number
  myVote: string | null
  canVote: boolean
  createdAt: string
  expiresAt: string
}
interface RequestPage {
  content: UnlockRequest[]
  totalPages: number
}
const statusNames: Record<string, string> = {
  PENDING: '투표 중',
  APPROVED: '로그인 제한 해제',
  REJECTED: '직접 인증 필요',
  RESOLVED: '이미 해제되었거나 대상 상태 변경',
  EXPIRED: '만료 · 직접 인증 필요',
}

export default function AdminLoginUnlockPage() {
  const [page, setPage] = useState(0)
  const [params] = useSearchParams()
  const focusedId = Number(params.get('requestId'))
  const [confirm, setConfirm] = useState<{ request: UnlockRequest; approve: boolean } | null>(null)
  const client = useQueryClient()
  const requests = useQuery({
    queryKey: ['admin', 'login-unlock-votes', page],
    queryFn: () => readAdmin<RequestPage>('login-unlock-votes', { page }),
    refetchInterval: 10_000,
    retry: false,
  })
  const focused = useQuery({
    queryKey: ['admin', 'login-unlock-votes', 'detail', focusedId],
    queryFn: () => readAdmin<UnlockRequest>(`login-unlock-votes/${focusedId}`),
    enabled: Number.isSafeInteger(focusedId) && focusedId > 0,
    refetchInterval: 10_000,
    retry: false,
  })
  const items = requests.data?.content ?? []
  const visible =
    focused.data && !items.some((r) => r.id === focused.data.id) ? [focused.data, ...items] : items
  const vote = useMutation({
    mutationFn: ({ request, approve }: { request: UnlockRequest; approve: boolean }) =>
      commandAdmin({
        path: `login-unlock-votes/${request.id}/votes`,
        method: 'post',
        body: { approve },
        label: '투표',
      }),
    onSuccess: () => {
      setConfirm(null)
      void client.invalidateQueries({ queryKey: ['admin'] })
    },
  })
  return (
    <section className="min-w-0 space-y-5">
      <h1 className="text-heading font-bold">총관리자 로그인 해제 투표</h1>
      <p className="text-small leading-relaxed text-text-sub">
        비밀번호 5회 실패로 로그인 제한이 발생한 총관리자의 해제를 승인합니다. 본인을 제외한
        총관리자 4명 중 3명이 찬성하면 즉시 해제됩니다. 승인 전이나 부결 시에도 당사자는 로그인
        화면에서 이메일 인증을 할 수 있습니다. 비밀번호와 이용정지 상태는 변경하지 않습니다.
      </p>
      <Button onClick={() => requests.refetch()} disabled={requests.isFetching}>
        새로고침
      </Button>
      {requests.isPending && <p role="status">투표 요청을 불러오는 중…</p>}
      {requests.isError && (
        <p role="alert" className="text-danger">
          {getErrorMessage(
            requests.error,
            '요청을 불러오지 못했어요. 총관리자 권한을 확인해 주세요.',
          )}
        </p>
      )}
      {requests.data?.content.length === 0 && (
        <p className="border border-line p-6">로그인 해제 투표 요청이 없습니다.</p>
      )}
      <div className="space-y-4">
        {visible.map((r) => (
          <article
            key={r.id}
            className={`min-w-0 space-y-3 border p-5 ${r.id === focusedId ? 'border-primary' : 'border-line'}`}
          >
            <h2 className="text-subheading font-bold break-words">
              {r.targetNickname} · 요청 #{r.id}
            </h2>
            <p className="text-small">
              {statusNames[r.status] ?? r.status} · 찬성 {r.approvals}/{r.requiredApprovals} · 반대{' '}
              {r.rejections}
            </p>
            <p className="text-caption text-text-sub">
              요청 {r.createdAt.replace('T', ' ')} · 만료 {r.expiresAt.replace('T', ' ')} (한국
              시간)
            </p>
            {r.myVote && r.myVote !== 'PENDING' && (
              <p className="text-small">내 투표: {r.myVote === 'APPROVE' ? '찬성' : '반대'}</p>
            )}
            {r.canVote && (
              <div className="flex gap-2">
                <Button
                  disabled={vote.isPending}
                  onClick={() => {
                    vote.reset()
                    setConfirm({ request: r, approve: true })
                  }}
                >
                  해제 찬성
                </Button>
                <Button
                  disabled={vote.isPending}
                  onClick={() => {
                    vote.reset()
                    setConfirm({ request: r, approve: false })
                  }}
                >
                  해제 반대
                </Button>
              </div>
            )}
            {confirm?.request.id === r.id && (
              <div className="space-y-3 bg-surface-sub p-4" role="group" aria-label="투표 확인">
                <p>
                  {r.targetNickname}님의 로그인 제한 해제에 {confirm.approve ? '찬성' : '반대'}
                  할까요? 제출한 표는 변경할 수 없습니다.
                </p>
                {vote.isError && (
                  <p role="alert" className="text-danger">
                    {getErrorMessage(vote.error, '투표를 저장하지 못했어요.')}
                  </p>
                )}
                <div className="flex gap-2">
                  <Button disabled={vote.isPending} onClick={() => vote.mutate(confirm)}>
                    투표 제출
                  </Button>
                  <Button disabled={vote.isPending} onClick={() => setConfirm(null)}>
                    취소
                  </Button>
                </div>
              </div>
            )}
          </article>
        ))}
      </div>
      {requests.data && (
        <div className="flex items-center gap-3">
          <Button
            disabled={page === 0}
            onClick={() => {
              setPage(page - 1)
              setConfirm(null)
            }}
          >
            이전
          </Button>
          <span>
            {page + 1} / {Math.max(1, requests.data.totalPages)}
          </span>
          <Button
            disabled={page + 1 >= requests.data.totalPages}
            onClick={() => {
              setPage(page + 1)
              setConfirm(null)
            }}
          >
            다음
          </Button>
        </div>
      )}
    </section>
  )
}
