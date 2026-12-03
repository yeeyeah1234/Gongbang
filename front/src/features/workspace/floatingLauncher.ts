/**
 * 전역 채팅 런처(features/chat/components/FloatingChatMessenger.tsx) 회피용 안전 여백 상수.
 *
 * 출처:
 * - FloatingChatMessenger.tsx: `fixed right-5 bottom-5 z-40 flex h-14 w-14` (bottom 20px, 높이 56px)
 * - 안 읽음 배지: `-top-1 -right-1` (상단 4px 돌출 → 점유 높이 80px)
 * - 여유 8px 포함 안전 여백: 88px (미니 채팅창·ChatToastStack의 `bottom-[88px]`와 동일 기준)
 */
export const FLOATING_CHAT_LAUNCHER_SAFE_PX = 88

/** 1024px 미만 우하단 오버레이(문서·화이트보드 저장 상태) 하단 오프셋. 1024px 이상은 기존 위치 유지 */
export const LAUNCHER_SAFE_BOTTOM_BELOW_LG_CLASS = 'max-lg:bottom-[88px]'

/** 스크롤 영역 맨 아래 안쪽 여백 (전 폭 적용: 문서 본문·공지 상세·팀 목록) */
export const LAUNCHER_SAFE_SCROLL_PB_CLASS = 'pb-[88px]'

/** 1024px 미만 스크롤 영역 맨 아래 안쪽 여백 (1024px 이상은 왼쪽 사이드바라 겹치지 않는 목록용) */
export const LAUNCHER_SAFE_SCROLL_PB_BELOW_LG_CLASS = 'max-lg:pb-[88px]'

/** 1280px 미만 스크롤 영역 맨 아래 안쪽 여백 (1280px 이상은 xl:px-[120px]로 런처가 카드 바깥에 위치) */
export const LAUNCHER_SAFE_SCROLL_PB_BELOW_XL_CLASS = 'max-xl:pb-[88px]'
