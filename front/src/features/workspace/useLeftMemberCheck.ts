import { useCallback, useMemo } from 'react'
import { useTeamMembers } from '../chat/hooks'

export const LEFT_MEMBER_SUFFIX = ' (나간 팀원)'
export const WITHDRAWN_USER_LABEL = '탈퇴한 사용자'

export type LeftMemberChecker = (
  memberId: number | null | undefined,
  nickname?: string | null,
) => boolean

/**
 * WS-06 ③: 항목의 작성자·수정자가 현재 팀원 목록에 없으면 「(나간 팀원)」을 붙일지 판단한다.
 * - 기존 useTeamMembers(teamId) 캐시를 그대로 재사용한다.
 * - 팀원 목록을 불러오는 중·실패·빈 목록이면 false(잘못 표시 방지).
 * - memberId가 null/undefined이거나 이미 「탈퇴한 사용자」·「-」로 내려온 경우 false.
 */
export function useLeftMemberCheck(teamId: number): LeftMemberChecker {
  const membersQuery = useTeamMembers(teamId)
  const members = !membersQuery.isError ? membersQuery.data : undefined

  const activeMemberIds = useMemo(() => {
    if (!members || members.length === 0) return null
    return new Set(members.map((member) => member.memberId))
  }, [members])

  return useCallback(
    (memberId: number | null | undefined, nickname?: string | null): boolean => {
      if (!activeMemberIds || memberId == null) return false
      if (nickname === WITHDRAWN_USER_LABEL || nickname === '-') return false
      return !activeMemberIds.has(memberId)
    },
    [activeMemberIds],
  )
}

export function formatMemberName(nickname: string, isLeft: boolean): string {
  if (!isLeft || !nickname || nickname === WITHDRAWN_USER_LABEL || nickname === '-') {
    return nickname
  }
  return `${nickname}${LEFT_MEMBER_SUFFIX}`
}
