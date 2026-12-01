import {
  useInfiniteQuery,
  useMutation,
  useQuery,
  useQueryClient,
  type InfiniteData,
  type QueryClient,
} from '@tanstack/react-query'
import type { PageResponse } from '../../api/types'
import { useIsLoggedIn } from '../auth/store'
import {
  deleteNotification,
  deleteReadNotifications,
  fetchNotifications,
  fetchUnreadCount,
  markAllRead,
  markRead,
} from './api'
import type { NotificationCategory, NotificationItem } from './types'

export const notificationKeys = {
  all: ['notifications'] as const,
  unread: ['notifications', 'unread-count'] as const,
  recent: ['notifications', 'recent'] as const,
  list: (filter: { unreadOnly: boolean; category?: NotificationCategory }) =>
    ['notifications', 'list', filter] as const,
}

// NOTI-03 ③ 새 알림이 오면 숫자가 바로 올라간다.
// 개인 채널 NOTIFICATION_CREATED로 실시간 갱신, 5분 폴링은 연결 장애·신호 누락 보정용.
export function useUnreadCount() {
  const loggedIn = useIsLoggedIn()
  return useQuery({
    queryKey: notificationKeys.unread,
    queryFn: fetchUnreadCount,
    enabled: loggedIn,
    refetchInterval: 300_000,
  })
}

export function refreshNotificationData(client: QueryClient) {
  return Promise.all([
    client.invalidateQueries({ queryKey: notificationKeys.unread }),
    client.invalidateQueries({ queryKey: notificationKeys.recent }),
    client.invalidateQueries({ queryKey: ['notifications', 'list'] }),
  ])
}

// NOTI-02 ① 최근 5개
export function useRecentNotifications(enabled: boolean) {
  return useQuery({
    queryKey: notificationKeys.recent,
    queryFn: () => fetchNotifications({ page: 0, size: 5 }),
    retry: false,
    enabled,
  })
}

// NOTI-01 ⑤ 20개씩 더 불러오기
export function useNotificationList(filter: {
  unreadOnly: boolean
  category?: NotificationCategory
}) {
  return useInfiniteQuery({
    queryKey: notificationKeys.list(filter),
    queryFn: ({ pageParam }) => fetchNotifications({ page: pageParam, size: 20, ...filter }),
    initialPageParam: 0,
    getNextPageParam: (last) => (last.hasNext ? last.page + 1 : undefined),
  })
}

function useInvalidateAll() {
  const queryClient = useQueryClient()
  return () => queryClient.invalidateQueries({ queryKey: notificationKeys.all })
}

export function useMarkRead() {
  const syncRead = useSyncRead()
  return useMutation({ mutationFn: markRead, onSuccess: (_, id) => syncRead(id) })
}

export function useMarkAllRead() {
  const syncRead = useSyncRead()
  return useMutation({ mutationFn: markAllRead, onSuccess: () => syncRead() })
}

// 서버 저장 성공 뒤 캐시를 먼저 갱신한다. 진행 중인 이전 조회가 읽음 표시를 되돌리지 않게 취소한다.
function useSyncRead() {
  const client = useQueryClient()
  return async (id?: number) => {
    await client.cancelQueries({ queryKey: notificationKeys.all })
    let wasUnread = false
    const updatePage = (page: PageResponse<NotificationItem>, unreadOnly = false) => {
      const items = page.items.map((item) => {
        if (id !== undefined && item.notificationId !== id) return item
        if (!item.isRead) wasUnread = true
        return { ...item, isRead: true }
      })
      return { ...page, items: unreadOnly ? items.filter((item) => !item.isRead) : items }
    }
    client.setQueryData<PageResponse<NotificationItem>>(notificationKeys.recent, (page) =>
      page ? updatePage(page) : page,
    )
    for (const [key] of client.getQueriesData({ queryKey: ['notifications', 'list'] })) {
      const filter = key[2] as { unreadOnly: boolean }
      client.setQueryData<InfiniteData<PageResponse<NotificationItem>>>(key, (data) =>
        data
          ? { ...data, pages: data.pages.map((page) => updatePage(page, filter.unreadOnly)) }
          : data,
      )
    }
    client.setQueryData<number>(notificationKeys.unread, (count) =>
      id === undefined ? 0 : count === undefined ? count : Math.max(0, count - (wasUnread ? 1 : 0)),
    )
    // 그동안 도착한 새 알림과 페이지 정보는 서버 값으로 다시 맞춘다.
    await client.invalidateQueries({ queryKey: notificationKeys.all })
  }
}

export function useDeleteNotification() {
  const invalidate = useInvalidateAll()
  return useMutation({ mutationFn: deleteNotification, onSuccess: invalidate })
}

export function useDeleteReadNotifications() {
  const invalidate = useInvalidateAll()
  return useMutation({ mutationFn: deleteReadNotifications, onSuccess: invalidate })
}
