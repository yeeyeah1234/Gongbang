// API 명세서 PST-001 GET /api/posts

// DB 명세서 recruit_post.status. CLOSED는 관리자 숨김(ADM-05 ②)이며, 복원해도 상태는 남는다 (ADM-03 ⑦)
export type PostStatus = 'RECRUITING' | 'COMPLETED' | 'CLOSED'

export interface PostContestInfo {
  contestId: number | null // 외부 공모전이면 null
  title: string
  categoryName: string | null
  isExternal: boolean // 직접 입력한 외부 공모전이면 화면에 「외부」 표시 (PST-001 ②)
  deadline: string // YYYY-MM-DD
}

export interface PostAuthor {
  memberId: number
  nickname: string | null // 탈퇴한 회원은 서버가 「탈퇴한 사용자」로 준다
}

export interface PostListItem {
  postId: number
  title: string
  contest: PostContestInfo | null
  author: PostAuthor
  createdAt: string // 한국 시간 YYYY-MM-DDTHH:mm:ss
  viewCount: number
  currentCount: number // 작성자 포함 확정 팀원 수 (PST-001 ③)
  targetCount: number
  status: PostStatus
  recruitEndDate: string // YYYY-MM-DD. 모집중인데 지났으면 「모집마감」으로 보여 준다 (PST-001 ④)
}

// API 명세서 PST-002 POST /api/posts. contestId와 external 중 하나만 보낸다.
export interface PostExternalContestInput {
  title: string
  categoryCode: string
  deadline: string // YYYY-MM-DD
  url?: string
}

export interface PostCreateRequest {
  contestId?: number
  external?: PostExternalContestInput
  title: string
  targetCount: number
  recruitEndDate: string // YYYY-MM-DD. 모집 시작일은 서버가 등록일로 저장한다
  relatedUrl?: string
  content: string
}

export interface PostCreateResponse {
  postId: number
}

// API 명세서 PST-005 GET /api/posts/{postId}. myStatus로 버튼을 나눈다 (PST-006).
export type PostMyStatus = 'NONE' | 'PENDING' | 'ACCEPTED' | 'REJECTED' | 'AUTHOR' | 'LEFT'

export interface PostDetailContest {
  contestId: number | null // 외부 공모전이면 null
  title: string
  categoryName: string | null
  isExternal: boolean
  deadline: string // YYYY-MM-DD
  dDay: number // 마감 당일 0, 지나면 음수
  url: string | null // 외부 공모전 링크 (서비스 공모전이면 null)
}

// API 명세서 PST-007 공모전 사진 (외부 공모전 모집글만, 최대 3장, 첫 장이 대표)
export interface PostImage {
  imageId: number
  url: string
}

export interface PostImagesResponse {
  images: PostImage[]
}

export interface PostDetail {
  postId: number
  title: string
  content: string
  contest: PostDetailContest
  imageUrl: string | null // 대표 이미지: 올린 사진 첫 장 → og:image → 서비스 공모전 썸네일
  images: PostImage[] // 올린 공모전 사진 (서비스 공모전이면 [])
  author: PostAuthor & { profileImageUrl: string | null }
  createdAt: string // 한국 시간 YYYY-MM-DDTHH:mm:ss
  viewCount: number
  currentCount: number
  targetCount: number
  status: PostStatus
  recruitStartDate: string
  recruitEndDate: string
  relatedUrl: string | null
  myStatus: PostMyStatus
  myApplicationId: number | null
  // 지원자 관리·모집 완료를 맡은 사람인지: 팀이 있으면 현재 팀장, 없으면 작성자 (#255)
  canManageApplicants: boolean
}

// API 명세서 REC-001
export interface ApplicationCreateResponse {
  applicationId: number
}

// API 명세서 PST-003 PATCH /api/posts/{postId}. 보내지 않은 칸은 그대로, relatedUrl ''은 지운다.
export interface PostUpdateRequest {
  title?: string
  targetCount?: number
  recruitEndDate?: string
  relatedUrl?: string
  content?: string
}

// REC-003 지원자 목록 탭
export type ApplicantStatus = 'PENDING' | 'ACCEPTED' | 'REJECTED'

export interface ApplicantMember {
  memberId: number
  // 탈퇴 회원은 null → 「탈퇴한 사용자」
  nickname: string | null
  profileImageUrl: string | null
  major: string | null
  bio: string | null
}

export interface Applicant {
  applicationId: number
  member: ApplicantMember
  // 지원 일시
  createdAt: string
}

export interface ApplicantList {
  counts: { pending: number; accepted: number; rejected: number }
  items: Applicant[]
}

// REC-004 수락 응답
export interface ApplicationAcceptResponse {
  teamId: number
  currentCount: number
  targetCount: number
  postStatus: PostDetail['status']
}

// REC-006 모집 완료 응답: 자동으로 거절된 대기 지원 수
export interface PostCompleteResponse {
  autoRejectedCount: number
}
