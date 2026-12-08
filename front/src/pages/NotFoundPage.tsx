import { Link } from 'react-router'

// 없는 주소 안내 화면 (GNB-01 비고, #249). 라우터의 마지막 '*' 경로가 쓴다.
export default function NotFoundPage() {
  return (
    <main className="px-4 py-24 text-center">
      <title>페이지를 찾을 수 없어요 | 공방</title>
      <h1 className="text-title font-bold text-text">페이지를 찾을 수 없어요</h1>
      <p className="mt-3 text-body text-text-sub">주소가 바뀌었거나 삭제된 페이지예요</p>
      <Link
        to="/"
        className="mt-8 inline-flex h-11 items-center justify-center rounded-full bg-primary px-5 text-[17px] font-bold text-surface hover:bg-primary-hover"
      >
        메인으로
      </Link>
    </main>
  )
}
