import { useState } from 'react'
import { useLocation, useNavigate, useSearchParams } from 'react-router'
import { getApiError } from '../../api/errors'
import { useContestDetail } from '../../features/contest/hooks'
import { ContestPicker } from '../../features/post/components/ContestPicker'
import { PostForm } from '../../features/post/components/PostForm'
import { PostImagePicker } from '../../features/post/components/PostImagePicker'
import { useCreatePost, useSavePostImages } from '../../features/post/hooks'
import {
  EMPTY_POST_FORM,
  MESSAGES,
  toCreateRequest,
  validatePostForm,
} from '../../features/post/postForm'
import type { PostFormErrors, PostFormValues, SelectedContest } from '../../features/post/postForm'
import { POST_IMAGE_MESSAGES } from '../../features/post/postImages'
import type { PostImageDraft } from '../../features/post/postImages'

// 서버가 막은 이유를 해당 칸 아래에 보여 준다 (PST-002 ⑥)
function serverErrorToField(code: string | null, message: string | null): PostFormErrors | null {
  switch (code) {
    case 'CONTEST_REQUIRED':
      return { contest: MESSAGES.contestRequired }
    case 'CONTEST_ENDED':
      return { contest: MESSAGES.contestEnded, externalDeadline: MESSAGES.contestEnded }
    case 'CONTEST_NOT_FOUND':
      return { contest: message ?? MESSAGES.contestRequired }
    case 'INVALID_PERIOD':
      return { period: MESSAGES.invalidPeriod }
    default:
      return null
  }
}

// PST-002 모집글 작성 / Figma 02-1·02-2·02-3. 로그인 회원만 들어온다 (RequireLogin).
export default function PostCreatePage() {
  const navigate = useNavigate()
  const location = useLocation()
  const [searchParams] = useSearchParams()
  const createPost = useCreatePost()
  const saveImages = useSavePostImages()
  // MAIN-02 ⑩ 공모전 상세에서 넘어온 경우 해당 공모전을 미리 채운다 (새로고침·직접 링크는 contestId 쿼리로 조회)
  const initialContest =
    (location.state as { prefillContest?: SelectedContest } | null)?.prefillContest ?? null
  const contestIdParam = Number(searchParams.get('contestId'))
  const prefillQuery = useContestDetail(
    contestIdParam,
    initialContest === null && Number.isInteger(contestIdParam) && contestIdParam > 0,
  )
  // PST-007 외부 공모전 사진 (등록한 뒤 차례로 올린다)
  const [images, setImages] = useState<PostImageDraft[]>([])
  const [values, setValues] = useState<PostFormValues>(() => ({
    ...EMPTY_POST_FORM,
    contest: initialContest,
  }))
  const [contestTouched, setContestTouched] = useState(false)
  const [submitted, setSubmitted] = useState(false)
  const [serverErrors, setServerErrors] = useState<PostFormErrors>({})
  const [formError, setFormError] = useState<string | null>(null)

  const prefilledContest: SelectedContest | null =
    !contestTouched && !values.contest && prefillQuery.data && !prefillQuery.data.isClosed
      ? {
          contestId: prefillQuery.data.contestId,
          title: prefillQuery.data.title,
          categoryName: prefillQuery.data.categoryName,
          deadline: prefillQuery.data.deadline,
        }
      : null
  const effectiveValues: PostFormValues = prefilledContest
    ? { ...values, contest: prefilledContest }
    : values

  // 한 번 「등록」을 누른 뒤부터는 고칠 때마다 다시 검사해 안내를 바로 지운다
  const errors: PostFormErrors = submitted
    ? { ...validatePostForm(effectiveValues), ...serverErrors }
    : {}

  const update = (patch: Partial<PostFormValues>) => {
    if ('contest' in patch || 'contestMode' in patch) setContestTouched(true)
    setValues((prev) => ({ ...prev, ...patch }))
    setServerErrors({})
    setFormError(null)
  }

  const submit = () => {
    setSubmitted(true)
    setServerErrors({})
    setFormError(null)
    if (Object.keys(validatePostForm(effectiveValues)).length > 0) return

    createPost.mutate(toCreateRequest(effectiveValues), {
      // ⑦ 등록하면 상세 화면으로. 외부 공모전 사진이 있으면 다 올린 뒤에 간다 (PST-007)
      onSuccess: ({ postId }) => {
        const detailPath = `/posts/${postId}`
        if (effectiveValues.contestMode !== 'external' || images.length === 0) {
          navigate(detailPath, { replace: true })
          return
        }
        // 글은 이미 등록됐으므로 사진을 일부 못 올려도 상세로 가서 알린다
        const goDetail = (failed: number) =>
          navigate(detailPath, {
            replace: true,
            state: failed > 0 ? { notice: POST_IMAGE_MESSAGES.failed } : undefined,
          })
        saveImages.mutate(
          { postId, saved: [], drafts: images },
          { onSuccess: ({ failed }) => goDetail(failed), onError: () => goDetail(1) },
        )
      },
      onError: (error) => {
        const { code, message } = getApiError(error)
        const fieldErrors = serverErrorToField(code, message)
        if (fieldErrors) setServerErrors(fieldErrors)
        else setFormError(message ?? '잠시 후 다시 시도해 주세요')
      },
    })
  }

  return (
    <main className="mx-auto max-w-[1680px] px-4 py-8 md:px-6 md:py-12 lg:px-12 xl:px-[120px]">
      <title>모집글 작성 | 공방</title>
      <h1 className="text-title font-bold text-text">모집글 작성</h1>
      <PostForm
        contestField={<ContestPicker values={effectiveValues} errors={errors} onChange={update} />}
        imageField={
          effectiveValues.contestMode === 'external' && (
            <PostImagePicker drafts={images} onChange={setImages} />
          )
        }
        values={effectiveValues}
        contestDeadline={
          effectiveValues.contestMode === 'service'
            ? effectiveValues.contest?.deadline
            : effectiveValues.externalDeadline
        }
        errors={errors}
        onChange={update}
        formError={formError}
        submitLabel="등록"
        submitting={createPost.isPending || saveImages.isPending}
        onSubmit={submit}
        onCancel={() => navigate('/posts')}
      />
    </main>
  )
}
