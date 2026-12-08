import { Button } from '../../../../components/ui/Button'
import { Modal } from '../../../../components/ui/Modal'
import { formatNoticeDateTime } from '../format'
import type { NoticeReader, NoticeUnreader } from '../types'

interface NoticeReadStatusModalProps {
  readCount: number
  totalCount: number
  readers: NoticeReader[]
  unreaders: NoticeUnreader[]
  onClose: () => void
}

// NTC-07 팀장용 공지 읽음 확인 모달 (현재 팀원만 나오므로 나간 팀원 표시는 붙이지 않는다)
export function NoticeReadStatusModal({
  readCount,
  totalCount,
  readers,
  unreaders,
  onClose,
}: NoticeReadStatusModalProps) {
  const unreadCount = totalCount - readCount

  return (
    <Modal
      open
      size="sm"
      title="읽음 확인"
      description={`읽음 ${readCount} / ${totalCount}명`}
      onClose={onClose}
      footer={
        <Button size="lg" onClick={onClose}>
          닫기
        </Button>
      }
    >
      <div className="flex flex-col gap-6">
        <section>
          <h3 className="text-small font-bold text-text">읽은 팀원 {readCount}명</h3>
          {readers.length === 0 ? (
            <p className="mt-2 text-small text-text-sub">아직 읽은 팀원이 없어요</p>
          ) : (
            <ul className="mt-2 divide-y divide-divider">
              {readers.map((reader) => (
                <li
                  key={reader.memberId}
                  className="flex items-center justify-between gap-3 py-2.5 text-body"
                >
                  <span className="min-w-0 truncate text-text">{reader.nickname}</span>
                  <span className="shrink-0 text-small text-text-sub">
                    {formatNoticeDateTime(reader.readAt)}
                  </span>
                </li>
              ))}
            </ul>
          )}
        </section>

        <section className="border-t border-divider pt-5">
          <h3 className="text-small font-bold text-text">안 읽은 팀원 {unreadCount}명</h3>
          {unreaders.length === 0 ? (
            <p className="mt-2 text-small text-text-sub">모든 팀원이 읽었어요</p>
          ) : (
            <ul className="mt-2 divide-y divide-divider">
              {unreaders.map((unreader) => (
                <li key={unreader.memberId} className="py-2.5 text-body text-text">
                  <span className="block truncate">{unreader.nickname}</span>
                </li>
              ))}
            </ul>
          )}
        </section>
      </div>
    </Modal>
  )
}
