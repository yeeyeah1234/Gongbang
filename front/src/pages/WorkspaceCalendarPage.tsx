import type FullCalendar from '@fullcalendar/react'
import { useQueryClient } from '@tanstack/react-query'
import axios from 'axios'
import { useCallback, useEffect, useRef, useState } from 'react'
import { useLocation, useSearchParams } from 'react-router'
import { getApiError, getErrorMessage } from '../api/errors'
import { Button } from '../components/ui/Button'
import { Toast } from '../components/ui/Toast'
import { fetchEvents, getEvent } from '../features/workspace/calendar/api'
import { CalendarToolbar } from '../features/workspace/calendar/components/CalendarToolbar'
import { DayEventsModal } from '../features/workspace/calendar/components/DayEventsModal'
import { EventFormModal } from '../features/workspace/calendar/components/EventFormModal'
import { TeamCalendar } from '../features/workspace/calendar/components/TeamCalendar'
import {
  datePart,
  eventsOnDay,
  formatMonthTitle,
  rangeFromView,
} from '../features/workspace/calendar/dates'
import {
  calendarKeys,
  useCalendarEvents,
  type CalendarRange,
} from '../features/workspace/calendar/hooks'
import type { CalendarEventData } from '../features/workspace/calendar/types'
import { GONE_MESSAGE, useCalendarDialog } from '../features/workspace/calendar/useCalendarDialog'
import { useWorkspace } from '../features/workspace/context'
import { LAUNCHER_SAFE_SCROLL_PB_BELOW_XL_CLASS } from '../features/workspace/floatingLauncher'
import { workspaceKeys } from '../features/workspace/hooks'
import { NoticeConfirmModal } from '../features/workspace/notice/components/NoticeConfirmModal'
import { useLeftMemberCheck } from '../features/workspace/useLeftMemberCheck'
import { useTimedToast } from '../hooks/useTimedToast'

const NO_EVENTS: CalendarEventData[] = []

// 양의 정수 문자열만 eventId로 인정한다 (빈 값·문자·음수·소수 무시)
function parseEventId(raw: string | null) {
  if (!raw || !/^[1-9]\d*$/.test(raw)) return null
  const id = Number(raw)
  return Number.isSafeInteger(id) ? id : null
}

// CAL-01·03·04·05·07·08 캘린더 탭: /workspaces/:teamId/calendar (월간 보기만, 주간 보기 CAL-02는 2차)
export default function WorkspaceCalendarPage() {
  const { teamId } = useWorkspace()
  // 팀이 바뀌면 보던 달·모달·토스트까지 처음부터
  return <CalendarTab key={teamId} />
}

function CalendarTab() {
  const { teamId, summary } = useWorkspace()
  const queryClient = useQueryClient()
  const [searchParams, setSearchParams] = useSearchParams()
  const location = useLocation()
  const toast = useTimedToast()
  const { show: showToast } = toast
  const dialog = useCalendarDialog({ showToast })
  const calendarRef = useRef<FullCalendar>(null)
  const [range, setRange] = useState<CalendarRange | null>(null)
  const [title, setTitle] = useState('')

  const aliveRef = useRef(true)
  const handledKeyRef = useRef<string | null>(null)
  const requestSeqRef = useRef(0)
  const openEventRef = useRef(dialog.openDay)

  useEffect(() => {
    openEventRef.current = dialog.openDay
  }, [dialog.openDay])

  useEffect(() => {
    aliveRef.current = true
    return () => {
      aliveRef.current = false
    }
  }, [])

  const query = useCalendarEvents(teamId, range)
  const events = query.data ?? NO_EVENTS
  const isLeftMember = useLeftMemberCheck(teamId)

  // 팀에서 빠졌으면 레이아웃이 권한 없음 화면으로 바꾼다
  const notMember = query.isError && getApiError(query.error).code === 'NOT_TEAM_MEMBER'
  useEffect(() => {
    if (notMember) void queryClient.invalidateQueries({ queryKey: workspaceKeys.summary(teamId) })
  }, [notMember, teamId, queryClient])

  const handleDatesSet = useCallback((next: CalendarRange, monthStart: Date) => {
    setRange((current) => (current?.from === next.from && current.to === next.to ? current : next))
    setTitle(formatMonthTitle(monthStart))
  }, [])

  const calendarApi = () => calendarRef.current?.getApi()
  const cancelAlarmLink = () => {
    requestSeqRef.current += 1
  }

  // CAL-07 ④·CAL-03 ⑧: 알림 링크(?eventId=)로 들어오면 해당 달로 옮기고 그 일정 카드를 선택해 연다
  const rawEventId = searchParams.get('eventId')
  useEffect(() => {
    if (rawEventId === null) {
      handledKeyRef.current = null
      return
    }

    // 같은 내비게이션(StrictMode 이중 실행 포함)에서 같은 eventId를 두 번 처리하지 않는다
    const token = `${location.key}:${rawEventId}`
    if (handledKeyRef.current === token) return
    handledKeyRef.current = token

    // 처리 시작 시 URL에서 eventId만 지운다 (다른 쿼리는 유지)
    setSearchParams(
      (prev) => {
        if (!prev.has('eventId')) return prev
        const next = new URLSearchParams(prev)
        next.delete('eventId')
        return next
      },
      { replace: true },
    )

    const eventId = parseEventId(rawEventId)
    if (eventId === null) return

    const seq = ++requestSeqRef.current

    void (async () => {
      let event: CalendarEventData
      try {
        event = await getEvent(eventId)
      } catch (error) {
        if (!aliveRef.current || seq !== requestSeqRef.current) return
        const { code } = getApiError(error)
        const status = axios.isAxiosError(error) ? error.response?.status : undefined
        if (code === 'NOT_TEAM_MEMBER') {
          // 현재 팀에서 빠졌으면 summary가 403이 되어 WorkspaceLayout이 권한 없음 화면으로 바꾼다.
          // 현재 팀원이 그대로면 다른 팀 일정이므로 삭제된 일정 안내를 띄운다.
          void queryClient
            .invalidateQueries({ queryKey: workspaceKeys.summary(teamId) })
            .then(() => {
              if (!aliveRef.current || seq !== requestSeqRef.current) return
              if (queryClient.getQueryState(workspaceKeys.summary(teamId))?.status === 'success') {
                showToast(GONE_MESSAGE)
              }
            })
          return
        }
        if (code === 'RESOURCE_NOT_FOUND' || status === 404 || status === 403) {
          showToast(GONE_MESSAGE)
          return
        }
        showToast(getErrorMessage(error))
        return
      }

      if (!aliveRef.current || seq !== requestSeqRef.current) return

      const api = calendarApi()
      if (!api) return

      const startDay = datePart(event.startAt)
      const prevDate = api.getDate()

      // FullCalendar를 시작일이 있는 달로 이동하고, TeamCalendar datesSet과 같은 helper로 range를 구한다
      api.gotoDate(startDay)
      const targetRange = rangeFromView(api.view.activeStart, api.view.activeEnd)
      setRange((current) =>
        current?.from === targetRange.from && current.to === targetRange.to ? current : targetRange,
      )

      let monthEvents: CalendarEventData[]
      try {
        monthEvents = await queryClient.fetchQuery({
          queryKey: calendarKeys.range(teamId, targetRange),
          queryFn: () => fetchEvents(teamId, targetRange.from, targetRange.to),
        })
      } catch {
        // 목록 조회 실패는 useCalendarEvents의 기존 오류 배너·NOT_TEAM_MEMBER 처리에 맡긴다
        return
      }

      if (!aliveRef.current || seq !== requestSeqRef.current) return

      if (!monthEvents.some((item) => item.id === event.id)) {
        // 다른 팀 일정(두 팀 모두 속한 경우)이거나 방금 삭제된 일정: 원래 보던 달 유지 + 안내
        api.gotoDate(prevDate)
        showToast(GONE_MESSAGE)
        return
      }

      // 일정 막대 클릭(onEventClick)과 같은 흐름으로 그날 팝업과 일정 카드 선택을 연다
      openEventRef.current(startDay, event.id)
    })()
  }, [rawEventId, location.key, setSearchParams, teamId, queryClient, showToast])

  // CAL-01 ⑥: 일정이 있는 날은 그날 팝업, 빈 날은 그 날짜로 새 일정
  const handleDayClick = (day: string) => {
    cancelAlarmLink()
    if (eventsOnDay(events, day).length > 0) dialog.openDay(day)
    else dialog.openCreate(day)
  }

  const handleEventClick = (day: string, eventId: number) => {
    cancelAlarmLink()
    dialog.openDay(day, eventId)
  }

  const handleMoreClick = (day: string) => {
    cancelAlarmLink()
    dialog.openDay(day)
  }

  const { state } = dialog
  // 다시 불러온 뒤 그날 일정이 모두 없어졌으면 팝업을 그리지 않는다 (다음에 열 때 상태가 바뀐다)
  const dayEvents = state?.kind === 'day' ? eventsOnDay(events, state.day) : NO_EVENTS
  const showing = state?.kind === 'day' && dayEvents.length === 0 ? null : state

  const renderModal = () => {
    switch (showing?.kind) {
      case 'day':
        return (
          <DayEventsModal
            day={showing.day}
            events={dayEvents}
            selectedId={showing.selectedId}
            contestId={summary.contestId}
            isLeftMember={isLeftMember}
            onSelect={dialog.select}
            onEdit={dialog.openEdit}
            onDelete={(event) => dialog.requestDelete(event, showing.day)}
            onClose={dialog.close}
          />
        )
      case 'form':
        return (
          <EventFormModal
            editing={showing.form.eventId !== null}
            values={showing.form.values}
            titleTouched={showing.form.titleTouched}
            busy={dialog.busy}
            onChange={dialog.change}
            onSubmit={dialog.submit}
            onClose={dialog.requestClose}
          />
        )
      case 'discard':
        return (
          <NoticeConfirmModal
            title="작성 중인 일정"
            question="작성 중인 일정이 사라져요. 닫을까요?"
            confirmLabel="닫기"
            onConfirm={dialog.close}
            onCancel={dialog.keepEditing}
          />
        )
      case 'delete':
        return (
          <NoticeConfirmModal
            title="일정 삭제"
            question={`‘${showing.event.title}’ 일정을 삭제할까요?`}
            note="삭제하면 되돌릴 수 없어요"
            confirmLabel="삭제"
            danger
            busy={dialog.busy}
            onConfirm={dialog.confirmDelete}
            onCancel={dialog.cancelDelete}
          />
        )
      default:
        return null
    }
  }

  return (
    <>
      {/* inert: 공통 Modal에 포커스 가두기가 없어 Tab으로 뒤쪽 버튼을 누르지 못하게 */}
      <div
        inert={showing !== null}
        className={`flex flex-1 flex-col gap-4 ${LAUNCHER_SAFE_SCROLL_PB_BELOW_XL_CLASS} lg:min-h-0 lg:overflow-y-auto`}
      >
        <CalendarToolbar
          title={title}
          onToday={() => {
            cancelAlarmLink()
            calendarApi()?.today()
          }}
          onPrev={() => {
            cancelAlarmLink()
            calendarApi()?.prev()
          }}
          onNext={() => {
            cancelAlarmLink()
            calendarApi()?.next()
          }}
          onCreate={() => {
            cancelAlarmLink()
            dialog.openCreate()
          }}
        />
        {query.isError && !notMember && (
          // WS-07 ③ 불러오기 실패
          <div
            role="alert"
            className="flex flex-wrap items-center justify-between gap-3 rounded-popover border border-danger bg-surface px-5 py-4"
          >
            <div>
              <p className="text-body font-bold text-danger">불러오지 못했어요</p>
              <p className="text-small text-text-sub">인터넷 연결을 확인하고 다시 시도해 주세요.</p>
            </div>
            <Button size="sm" loading={query.isFetching} onClick={() => query.refetch()}>
              다시 시도
            </Button>
          </div>
        )}
        <section
          aria-label="팀 캘린더"
          aria-busy={query.isFetching}
          className="shrink-0 overflow-hidden rounded-card border border-line bg-surface"
        >
          <TeamCalendar
            calendarRef={calendarRef}
            events={events}
            onDatesSet={handleDatesSet}
            onDayClick={handleDayClick}
            onEventClick={handleEventClick}
            onMoreClick={handleMoreClick}
          />
        </section>
      </div>
      {renderModal()}
      {/* Modal과 z-index가 같아 뒤에 그려야 위에 보인다 */}
      <Toast message={toast.message} />
    </>
  )
}
