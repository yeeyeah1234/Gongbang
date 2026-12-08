import type { PinnedNotice } from '../types'

// GET /api/teams/{teamId}/notices 항목 (NoticeListItemResponse)
export interface NoticeListItemData {
  noticeId: number
  title: string
  // 내용 첫 줄, 최대 100자. 말줄임표는 화면이 붙인다
  preview: string
  author: PinnedNotice['author']
  createdAt: string
  isRequired?: boolean
  isPinned: boolean
  isEdited: boolean
  // 내가 쓴 공지는 항상 false
  isUnread: boolean
}

// GET /api/notices/{noticeId}. 고정 배너와 같은 DTO(NoticeDetailResponse)
export type NoticeDetailData = PinnedNotice

// NTC-03 PATCH /api/notices/{noticeId}. 고정은 바꿀 수 없다
export interface NoticeUpdateRequest {
  title: string
  content: string
}

// NTC-02 POST /api/teams/{teamId}/notices
export interface NoticeCreateRequest extends NoticeUpdateRequest {
  required?: boolean
  pinned: boolean
}

// NTC-07 GET /api/notices/{noticeId}/reads
export interface NoticeReader {
  memberId: number
  nickname: string
  readAt: string
}

export interface NoticeUnreader {
  memberId: number
  nickname: string
}

export interface NoticeReadStatusData {
  readCount: number
  totalCount: number
  // 팀장이 아니면 서버가 null을 내려준다
  readers: NoticeReader[] | null
  unreaders: NoticeUnreader[] | null
}
