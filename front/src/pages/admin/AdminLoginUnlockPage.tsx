import { useState } from 'react'
import { useSearchParams } from 'react-router'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Button } from '../../components/ui/Button'
import { getErrorMessage } from '../../api/errors'
import { commandAdmin, readAdmin } from '../../features/admin/operations'

interface UnlockRequest {
  id: number
  targetId: number
  reason?: string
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
interface Administrator {
  id: number
  nickname: string | null
  seniorAdmin: boolean
}
const statusNames: Record<string, string> = {
  PENDING: '투표 중',
  APPROVED: '로그인 제한 해제',
  REJECTED: '직접 인증 필요',
  RESOLVED: '이미 해제되었거나 대상 상태 변경',
  EXPIRED: '만료 · 직접 인증 필요',
}

export default function AdminLoginUnlockPage({
  roleRevocation = false,
}: {
  roleRevocation?: boolean
}) {
  const endpoint = roleRevocation ? 'role-revocation-votes' : 'login-unlock-votes'
  const action = roleRevocation ? '관리자 권한 회수' : '로그인 제한 해제'
  const [reason, setReason] = useState('')
  const [targetInput, setTargetInput] = useState<string | null>(null)
  const [page, setPage] = useState(0)
  const [params] = useSearchParams()
  const focusedId = Number(params.get('requestId'))
  const linkedTargetId = Number(params.get('targetId') ?? '')
  const [confirm, setConfirm] = useState<{ request: UnlockRequest; approve: boolean } | null>(null)
  const client = useQueryClient()
  const requests = useQuery({
    queryKey: ['admin', endpoint, page],
    queryFn: () => readAdmin<RequestPage>(endpoint, { page }),
    refetchInterval: 10_000,
    retry: false,
  })
  const administrators = useQuery({
    queryKey: ['admin', 'administrators'],
    queryFn: () => readAdmin<Administrator[]>('member-management/administrators'),
    enabled: roleRevocation && requests.isSuccess,
    retry: false,
  })
  const targets = (administrators.data ?? []).filter((member) => !member.seniorAdmin)
  const linkedTarget = targets.find((member) => member.id === linkedTargetId)
  const targetName = targetInput ?? linkedTarget?.nickname ?? ''
  const selectedTarget = targets.find((member) => member.nickname === targetName.trim())
  const targetId = selectedTarget?.id ?? 0
  const focused = useQuery({
    queryKey: ['admin', endpoint, 'detail', focusedId],
    queryFn: () => readAdmin<UnlockRequest>(`${endpoint}/${focusedId}`),
    enabled: Number.isSafeInteger(focusedId) && focusedId > 0,
    refetchInterval: 10_000,
    retry: false,
  })
  const create = useMutation({
    mutationFn: () =>
      commandAdmin({
        path: endpoint,
        method: 'post',
        body: { targetId, reason },
        label: '권한 회수 투표 요청',
      }),
    onSuccess: () => {
      setReason('')
      void client.invalidateQueries({ queryKey: ['admin', endpoint] })
    },
  })
  const items = requests.data?.content ?? []
  const visible =
    focused.data && !items.some((r) => r.id === focused.data.id) ? [focused.data, ...items] : items
  const vote = useMutation({
    mutationFn: ({ request, approve }: { request: UnlockRequest; approve: boolean }) =>
      commandAdmin({
        path: `${endpoint}/${request.id}/votes`,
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
      <h1 className="text-heading font-bold">
        {roleRevocation ? '관리자 권한 회수 투표' : '총관리자 로그인 해제 투표'}
      </h1>
      <p className="text-small leading-relaxed text-text-sub">
        {roleRevocation
          ? '일반관리자의 권한 회수를 총관리자 5명이 투표합니다. 요청자도 투표할 수 있으며 3명 찬성 시 일반회원으로 변경됩니다. 제출한 표는 변경할 수 없고 요청은 24시간 유효합니다. 총관리자는 회수 대상이 아닙니다.'
          : '비밀번호 5회 실패로 로그인 제한이 발생한 총관리자의 해제를 승인합니다. 본인을 제외한 총관리자 4명 중 3명이 찬성하면 즉시 해제됩니다. 승인 전이나 부결 시에도 당사자는 로그인 화면에서 이메일 인증을 할 수 있습니다. 비밀번호와 이용정지 상태는 변경하지 않습니다.'}
      </p>
      {roleRevocation && !requests.isPending && !requests.isError && (
        <form
          className="space-y-4 rounded-card border border-line p-4 sm:p-6"
          onSubmit={(e) => {
            e.preventDefault()
            if (!create.isPending && selectedTarget && !administrators.isError && reason.trim())
              create.mutate()
          }}
        >
          <h2 className="text-subheading font-bold">관리자 권한 회수 요청</h2>
          <p className="text-small text-text-sub">
            권한을 회수할 일반관리자의 닉네임을 입력해 주세요. 자동완성에서 이름을 고를 수 있으며,
            요청만으로 권한이 바뀌지는 않습니다.
          </p>
          <label className="block text-small font-bold">
            대상 일반관리자 이름
            <input
              className="mt-2 block h-12 w-full rounded-input border border-line-input px-3"
              type="text"
              list="admin-revocation-names"
              autoComplete="off"
              maxLength={10}
              placeholder={
                administrators.isPending
                  ? '관리자 명단을 불러오는 중…'
                  : '일반관리자 닉네임을 입력해 주세요'
              }
              required
              disabled={administrators.isPending || administrators.isError || create.isPending}
              value={targetName}
              onChange={(e) => setTargetInput(e.target.value)}
            />
            <datalist id="admin-revocation-names">
              {targets
                .filter((member) => member.nickname)
                .map((member) => (
                  <option key={member.id} value={member.nickname!} />
                ))}
            </datalist>
          </label>
          {administrators.isError && (
            <div role="alert" className="space-y-2 text-danger">
              <p>{getErrorMessage(administrators.error, '관리자 명단을 불러오지 못했어요.')}</p>
              <Button onClick={() => administrators.refetch()}>명단 다시 불러오기</Button>
            </div>
          )}
          {administrators.isSuccess && targets.length === 0 && (
            <p className="text-small text-text-sub">권한 회수를 요청할 일반관리자가 없습니다.</p>
          )}
          {administrators.isSuccess &&
            targetName.trim() &&
            !selectedTarget &&
            targets.length > 0 && (
              <p className="text-small text-text-sub">
                일치하는 일반관리자가 없습니다. 닉네임을 확인해 주세요.
              </p>
            )}
          <label className="block text-small font-bold">
            권한 회수 사유
            <textarea
              className="mt-2 block w-full rounded-input border border-line-input p-3"
              rows={3}
              required
              maxLength={200}
              value={reason}
              onChange={(e) => setReason(e.target.value)}
            />
          </label>
          {create.isError && (
            <p role="alert" className="text-danger">
              {getErrorMessage(create.error)}
            </p>
          )}
          {create.isSuccess && (
            <p role="status" className="text-primary">
              투표 요청을 등록했어요. 아래 목록에서 투표해 주세요.
            </p>
          )}
          <Button
            type="submit"
            variant="primary"
            disabled={
              create.isPending || !selectedTarget || administrators.isError || !reason.trim()
            }
          >
            관리자 권한 회수 투표 요청
          </Button>
        </form>
      )}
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
        <p className="border border-line p-6">{action} 투표 요청이 없습니다.</p>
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
            {r.reason && <p className="text-small break-words">사유: {r.reason}</p>}
            <p className="text-small">
              {roleRevocation
                ? ({
                    PENDING: '투표 중',
                    APPROVED: '관리자 권한 회수 완료',
                    REJECTED: '부결',
                    EXPIRED: '만료',
                    RESOLVED: '대상 권한 변경',
                  }[r.status] ?? r.status)
                : (statusNames[r.status] ?? r.status)}{' '}
              · 찬성 {r.approvals}/{r.requiredApprovals} · 반대 {r.rejections}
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
                  {action} 찬성
                </Button>
                <Button
                  disabled={vote.isPending}
                  onClick={() => {
                    vote.reset()
                    setConfirm({ request: r, approve: false })
                  }}
                >
                  {action} 반대
                </Button>
              </div>
            )}
            {confirm?.request.id === r.id && (
              <div className="space-y-3 bg-surface-sub p-4" role="group" aria-label="투표 확인">
                <p>
                  {r.targetNickname}님의 {action}에 {confirm.approve ? '찬성' : '반대'}
                  할까요? 제출한 표는 변경할 수 없습니다.
                </p>
                {vote.isError && (
                  <p role="alert" className="text-danger">
                    {getErrorMessage(vote.error, '투표를 저장하지 못했어요.')}
                  </p>
                )}
                <div className="flex gap-2">
                  <Button
                    variant="primary"
                    disabled={vote.isPending}
                    onClick={() => vote.mutate(confirm)}
                  >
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
