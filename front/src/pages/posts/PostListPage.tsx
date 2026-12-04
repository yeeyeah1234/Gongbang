import { useState } from 'react'
import { Link, Navigate, useNavigate, useSearchParams } from 'react-router'
import { Button } from '../../components/ui/Button'
import { useIsLoggedIn } from '../../features/auth/store'
import { useContestDetail } from '../../features/contest/hooks'
import { CommunityTabs } from '../../features/board/components/CommunityTabs'
import { LoginRequiredModal } from '../../features/post/components/LoginRequiredModal'
import { PostPagination } from '../../features/post/components/PostPagination'
import { PostTable } from '../../features/post/components/PostTable'
import { usePostList } from '../../features/post/hooks'

const WRITE_PATH = '/posts/new'

// 주소의 ?page=는 1부터. 잘못된 값이면 첫 페이지.
function readPage(value: string | null) {
  const page = Number(value)
  return Number.isInteger(page) && page >= 1 ? page - 1 : 0
}

// ⑩ 주소의 ?contestId=. 잘못된 값이면 거르지 않는다.
function readContestId(value: string | null) {
  const contestId = Number(value)
  return value !== null && Number.isInteger(contestId) && contestId > 0 ? contestId : null
}

// ⑩ 공모전으로 거른 목록 위에 어떤 공모전인지와 거르기 해제를 보여 준다
function ContestFilter({ contestId }: { contestId: number }) {
  const { data } = useContestDetail(contestId)
  return (
    <div className="mt-6 flex flex-wrap items-center gap-x-4 gap-y-2 rounded-input bg-surface-sub px-4 py-3">
      <p className="min-w-0 flex-1 text-body text-text">
        {data ? (
          <>
            <Link to={`/contests/${contestId}`} className="font-bold hover:underline">
              {data.title}
            </Link>{' '}
            모집글
          </>
        ) : (
          '이 공모전의 모집글'
        )}
      </p>
      <Link to="/posts" className="shrink-0 text-small text-primary hover:underline">
        전체 모집글 보기
      </Link>
    </div>
  )
}

// PST-001 커뮤니티 모집글 목록 / Figma WF-01. 비회원도 본다 (⑤).
export default function PostListPage() {
  const navigate = useNavigate()
  const isLoggedIn = useIsLoggedIn()
  const [searchParams, setSearchParams] = useSearchParams()
  const [loginModalOpen, setLoginModalOpen] = useState(false)
  // 페이지를 주소에 남겨, 상세에 갔다가 뒤로 오면 보던 페이지로 돌아온다
  const page = readPage(searchParams.get('page'))
  const contestId = readContestId(searchParams.get('contestId'))
  const { data, isLoading, isError, refetch } = usePostList(page, contestId)

  const totalPages = data ? Math.max(1, Math.ceil(data.totalCount / data.size)) : 1
  const isEmpty = data !== undefined && data.totalCount === 0
  // 주소의 ?page=가 마지막 페이지를 넘으면 빈 표 대신 마지막 페이지로 옮긴다
  const isPastLastPage = data !== undefined && data.totalCount > 0 && page >= totalPages

  const lastPageParams = new URLSearchParams(searchParams)
  if (totalPages > 1) lastPageParams.set('page', String(totalPages))
  else lastPageParams.delete('page')

  // ⑥: 회원은 작성 화면으로, 비회원은 「로그인이 필요해요」 모달
  const write = () => {
    if (isLoggedIn) navigate(WRITE_PATH)
    else setLoginModalOpen(true)
  }

  const changePage = (next: number) => {
    setSearchParams({
      ...(contestId === null ? {} : { contestId: String(contestId) }),
      ...(next === 0 ? {} : { page: String(next + 1) }),
    })
    window.scrollTo({ top: 0 })
  }

  return (
    <main className="mx-auto max-w-[1680px] px-4 py-8 md:px-6 md:py-12 lg:px-12 xl:px-[120px]">
      <title>커뮤니티 | 공방</title>
      {/* ① 위쪽 탭으로 커뮤니티 게시판(BRD-001)과 오간다 */}
      <CommunityTabs />
      <div className="mt-8 flex items-center justify-between gap-6">
        <h1 className="text-title font-bold text-text">팀원 모집</h1>
        {/* 빈 화면에서는 안내 아래 버튼 하나만 둔다 (한 화면에 Primary 하나) */}
        {!isEmpty && (
          <Button variant="primary" onClick={write}>
            글쓰기
          </Button>
        )}
      </div>
      {contestId !== null && <ContestFilter contestId={contestId} />}

      <section className="mt-8" aria-label="모집글 목록">
        {isLoading ? (
          <div className="flex flex-col gap-2" aria-busy="true">
            <div className="h-14 animate-pulse rounded-input bg-surface-sub" />
            {Array.from({ length: 6 }, (_, i) => (
              <div key={i} className="h-[60px] animate-pulse rounded-input bg-surface-sub" />
            ))}
          </div>
        ) : isError ? (
          <div className="flex flex-col items-center gap-4 py-24">
            <p className="text-body text-text-sub">모집글을 불러오지 못했어요.</p>
            <Button variant="outline" onClick={() => void refetch()}>
              다시 불러오기
            </Button>
          </div>
        ) : isEmpty ? (
          // ⑧ 글이 없을 때
          <div className="flex flex-col items-center gap-4 py-24">
            <p className="text-body text-text-sub">아직 모집글이 없어요</p>
            <Button variant="primary" onClick={write}>
              글쓰기
            </Button>
          </div>
        ) : isPastLastPage ? (
          <Navigate to={{ search: lastPageParams.toString() }} replace />
        ) : (
          data && (
            <>
              <PostTable posts={data.items} />
              <PostPagination page={page} totalPages={totalPages} onChange={changePage} />
            </>
          )
        )}
      </section>

      <LoginRequiredModal
        open={loginModalOpen}
        onClose={() => setLoginModalOpen(false)}
        redirectTo={WRITE_PATH}
      />
    </main>
  )
}
