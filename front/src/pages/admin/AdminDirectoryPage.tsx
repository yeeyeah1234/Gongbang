import { useState } from 'react'
import { Link } from 'react-router'
import { useQuery } from '@tanstack/react-query'
import { Button } from '../../components/ui/Button'
import { AdminBadge } from '../../features/admin/AdminBadge'
import { readAdmin } from '../../features/admin/operations'
import { getErrorMessage } from '../../api/errors'

interface Administrator {
  id: number
  nickname: string | null
  seniorAdmin: boolean
}

export default function AdminDirectoryPage() {
  const [keyword, setKeyword] = useState('')
  const query = useQuery({
    queryKey: ['admin', 'administrators'],
    queryFn: () => readAdmin<Administrator[]>('member-management/administrators'),
    retry: false,
  })
  const all = query.data ?? []
  const visible = all.filter((member) =>
    (member.nickname ?? '').toLocaleLowerCase().includes(keyword.trim().toLocaleLowerCase()),
  )
  return (
    <section className="min-w-0 space-y-6">
      <header className="flex flex-wrap items-start justify-between gap-4">
        <div>
          <h1 className="text-heading font-bold">관리자 명단</h1>
          <p className="mt-2 text-small text-text-sub">
            현재 관리자 권한을 가진 활성 회원을 총관리자와 일반관리자로 나누어 표시합니다.
          </p>
        </div>
        <Button disabled={query.isFetching} onClick={() => query.refetch()}>
          새로고침
        </Button>
      </header>
      {query.isPending && <p role="status">관리자 명단을 불러오는 중입니다…</p>}
      {query.isError && (
        <p role="alert" className="text-danger">
          {getErrorMessage(query.error, '관리자 명단을 불러오지 못했어요.')}
        </p>
      )}
      {query.isSuccess && (
        <>
          <label className="block text-small font-bold">
            관리자 닉네임 검색
            <input
              className="mt-2 block h-12 w-full rounded-input border border-line-input px-4 font-normal"
              value={keyword}
              onChange={(event) => setKeyword(event.target.value)}
              maxLength={100}
              placeholder="닉네임으로 검색"
              type="search"
            />
          </label>
          {[true, false].map((senior) => {
            const group = visible.filter((m) => m.seniorAdmin === senior)
            const total = all.filter((m) => m.seniorAdmin === senior).length
            const title = senior ? '총관리자' : '일반관리자'
            return (
              <section
                key={title}
                aria-label={`${title} 명단`}
                className="min-w-0 rounded-card border border-line bg-surface p-4 sm:p-6"
              >
                <h2 className="text-subheading font-bold">
                  {title} · {total}명
                </h2>
                {senior && (
                  <p className="mt-2 text-small text-text-sub">
                    총관리자는 5명 체계이며 권한 회수 대상에 포함되지 않습니다.
                  </p>
                )}
                {senior && total !== 5 && (
                  <p role="status" className="mt-2 text-small text-warning">
                    현재 조회된 총관리자는 {total}명입니다. 권한 회수 투표를 요청하려면 총관리자
                    5명이 등록되어 있어야 합니다.
                  </p>
                )}
                {group.length === 0 ? (
                  <p className="py-6 text-small text-text-sub">
                    {keyword.trim() ? '검색 결과가 없습니다.' : `등록된 ${title}가 없습니다.`}
                  </p>
                ) : (
                  <ul className="mt-4 divide-y divide-divider">
                    {group.map((member) => (
                      <li
                        key={member.id}
                        className="flex min-w-0 flex-wrap items-center justify-between gap-4 py-4"
                      >
                        <div className="min-w-0">
                          <div className="flex flex-wrap items-center gap-2">
                            <span className="font-bold [overflow-wrap:anywhere]">
                              {member.nickname ?? '닉네임 없음'}
                            </span>
                            <AdminBadge label={title} />
                          </div>
                          <p className="mt-1 text-caption text-text-sub">회원 #{member.id}</p>
                        </div>
                        {!senior && (
                          <Link
                            to={`/admin/role-revocation-votes?targetId=${member.id}`}
                            className="inline-flex min-h-11 shrink-0 items-center rounded-full bg-primary px-4 text-small font-bold text-surface transition-colors hover:bg-primary-hover focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-primary"
                          >
                            관리자 권한 회수
                          </Link>
                        )}
                      </li>
                    ))}
                  </ul>
                )}
              </section>
            )
          })}
        </>
      )}
    </section>
  )
}
