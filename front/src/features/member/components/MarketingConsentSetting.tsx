import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { apiClient } from '../../../api/client'
import type { ApiResponse } from '../../../api/types'
import { getErrorMessage } from '../../../api/errors'
import { Button } from '../../../components/ui/Button'
import { Toggle } from '../../../components/ui/Toggle'

const key = ['member', 'marketing-consent']
const url = '/api/members/me/marketing-consent'
type Consent = { agreed: boolean }

export function MarketingConsentSetting({ onToast }: { onToast: (message: string) => void }) {
  const client = useQueryClient()
  const query = useQuery({
    queryKey: key,
    queryFn: async () => (await apiClient.get<ApiResponse<Consent>>(url)).data.data,
  })
  const mutation = useMutation({
    mutationFn: async (agreed: boolean) =>
      (await apiClient.put<ApiResponse<Consent>>(url, { agreed })).data.data,
    onSuccess: (data) => {
      client.setQueryData(key, data)
      onToast('저장했어요')
    },
    onError: (error) => onToast(getErrorMessage(error)),
  })
  return (
    <section className="mb-4 rounded-input border border-line bg-surface p-5">
      <h3 className="text-body font-bold">관심 분야 신규 공모전 이메일 (선택)</h3>
      <p className="my-2 text-small text-text-sub">
        선택한 관심 분야의 신규 공모전을 매일 오전 9시(한국 시간)에 모아 보내 드려요. 신규 공모전이
        없으면 보내지 않아요. 아래 일반 알림 설정과 별도로 저장돼요.
      </p>
      {query.isError ? (
        <Button onClick={() => query.refetch()}>수신 설정 다시 불러오기</Button>
      ) : (
        <Toggle
          label="관심 분야 신규 공모전 이메일 수신 동의"
          checked={query.data?.agreed ?? false}
          disabled={!query.data || mutation.isPending}
          onChange={(agreed) => mutation.mutate(agreed)}
        />
      )}
    </section>
  )
}
