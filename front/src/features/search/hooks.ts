import { useInfiniteQuery, useQuery } from '@tanstack/react-query'
import { useViewer, type Viewer } from '../contest/hooks'
import { fetchPopularContests, fetchSearch } from './api'
import type { SearchParams } from './types'

const SEARCH_PAGE_SIZE = 20
// SRCH-02 ④: 결과가 없을 때 추천하는 인기 공모전 수 (API 명세서 기본값)
const POPULAR_SIZE = 5
// #201 D7: 인기 공모전은 1분 캐시한다 (검색은 마이페이지 북마크 해제·게시글 작성/삭제 즉시 반영을 위해 기본값 0 유지, #203)
const POPULAR_STALE_TIME_MS = 60_000

// 공모전 카드의 북마크 표시가 로그인 계정별로 달라서 키에 viewer를 넣는다 (MAIN-06 ③)
// #201 D5·D7: 토큰 갱신을 기다리지 않고 먼저 조회하며, 같은 검색 조건에서 guest → member 전환 시에만 이전 결과를 유지한다.
export function useSearch(params: SearchParams) {
  const { viewer } = useViewer()
  return useInfiniteQuery({
    queryKey: ['search', params, viewer] as const,
    queryFn: ({ pageParam }) => fetchSearch({ ...params, page: pageParam, size: SEARCH_PAGE_SIZE }),
    initialPageParam: 0,
    // 공모전·모집글·게시글 중 하나라도 남았으면 다음 페이지를 부른다 (세 목록은 같은 page로 함께 넘어간다)
    getNextPageParam: (lastPage) =>
      lastPage.contests.hasNext || lastPage.posts.hasNext || lastPage.boardPosts.hasNext
        ? lastPage.contests.page + 1
        : undefined,
    placeholderData: (previousData, previousQuery) => {
      if (!previousQuery || viewer === 'guest') return undefined
      const [, prevParams, prevViewer] = previousQuery.queryKey as readonly [
        string,
        SearchParams,
        Viewer,
      ]
      if (prevViewer !== 'guest' && prevViewer !== 'member') return undefined
      return prevParams.keyword === params.keyword &&
        prevParams.type === params.type &&
        prevParams.sort === params.sort &&
        prevParams.includeClosed === params.includeClosed
        ? previousData
        : undefined
    },
    retry: false,
  })
}

export function usePopularContests(enabled: boolean) {
  const { viewer } = useViewer()
  return useQuery({
    queryKey: ['contests', 'popular', POPULAR_SIZE, viewer] as const,
    queryFn: () => fetchPopularContests(POPULAR_SIZE),
    enabled,
    staleTime: POPULAR_STALE_TIME_MS,
    placeholderData: (previousData, previousQuery) => {
      if (!previousQuery || viewer === 'guest') return undefined
      const [, , , prevViewer] = previousQuery.queryKey as readonly [string, string, number, Viewer]
      return prevViewer === 'guest' || prevViewer === 'member' ? previousData : undefined
    },
  })
}
