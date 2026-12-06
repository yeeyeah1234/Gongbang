import gongbangIcon from '../../assets/gongbang-icon.png'

/** 기존 공방 아이콘을 관리자 식별 표시로 재사용한다. */
export function AdminBadge({ label = '관리자' }: { label?: string }) {
  return (
    <span className="inline-flex shrink-0 items-center gap-1 text-caption font-medium whitespace-nowrap text-primary">
      <img src={gongbangIcon} alt="" className="size-5 shrink-0 object-contain" />
      <span>{label}</span>
    </span>
  )
}
