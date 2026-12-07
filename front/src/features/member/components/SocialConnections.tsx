import { useState } from 'react'
import { useQuery, useMutation } from '@tanstack/react-query'
import { useSearchParams } from 'react-router'
import { apiClient } from '../../../api/client'
import type { ApiResponse } from '../../../api/types'
import { getErrorMessage } from '../../../api/errors'
import { Button } from '../../../components/ui/Button'
import { fetchOAuthProviders, PROVIDER_LABEL, type OAuthProvider } from '../../auth/oauth'

export function SocialConnections() {
  const [params] = useSearchParams()
  const [starting, setStarting] = useState(false)
  const connections = useQuery({
    queryKey: ['member', 'social-connections'],
    queryFn: async () =>
      (
        await apiClient.get<ApiResponse<Record<OAuthProvider, boolean>>>(
          '/api/me/social-connections',
        )
      ).data.data,
    staleTime: 0,
  })
  const providers = useQuery({ queryKey: ['oauth-providers'], queryFn: fetchOAuthProviders })
  const link = useMutation({
    mutationFn: async (provider: OAuthProvider) =>
      (
        await apiClient.post<ApiResponse<{ url: string }>>(
          `/api/me/social-connections/${provider}/start`,
        )
      ).data.data,
    onSuccess: ({ url }) => {
      setStarting(true)
      window.location.assign(`${import.meta.env.VITE_API_BASE_URL ?? ''}${url}`)
    },
  })
  return (
    <section className="w-full min-w-0 space-y-6 rounded-card border border-line bg-surface p-4 sm:p-6">
      <h2 className="text-subheading font-bold">소셜 로그인 연결</h2>
      <p className="text-small text-text-sub">
        현재 계정에 카카오·구글 로그인을 추가할 수 있어요. 연결 후에는 해당 버튼으로 같은 계정에
        로그인할 수 있습니다. 다른 회원에게 연결된 계정은 추가할 수 없어요.
      </p>
      {params.get('link') === 'success' && (
        <p role="status" className="text-primary">
          소셜 계정 연결을 완료했어요.
        </p>
      )}
      {params.get('link') === 'failed' && (
        <p role="alert" className="text-danger">
          연결하지 못했어요. 이미 다른 회원에게 연결됐거나 인증 시간이 지났을 수 있습니다. 다시
          시도해 주세요.
        </p>
      )}
      {(connections.isPending || providers.isPending) && (
        <p role="status">연결 정보를 불러오는 중…</p>
      )}
      {(connections.isError || providers.isError) && (
        <div role="alert">
          <p>연결 정보를 불러오지 못했어요.</p>
          <Button
            onClick={() => {
              void connections.refetch()
              void providers.refetch()
            }}
          >
            다시 시도
          </Button>
        </div>
      )}
      {link.isError && (
        <p role="alert" className="text-danger">
          {getErrorMessage(link.error, '연결을 시작하지 못했어요.')}
        </p>
      )}
      {connections.data &&
        providers.data &&
        (['kakao', 'google'] as const).map((provider) => (
          <div
            key={provider}
            className="flex flex-wrap items-center justify-between gap-4 border-b border-divider py-4"
          >
            <span>{PROVIDER_LABEL[provider]}</span>
            <Button
              disabled={
                connections.data[provider] ||
                !providers.data.includes(provider) ||
                link.isPending ||
                starting
              }
              onClick={() => link.mutate(provider)}
            >
              {connections.data[provider]
                ? '연결됨'
                : providers.data.includes(provider)
                  ? `${PROVIDER_LABEL[provider]} 연결`
                  : '준비 중'}
            </Button>
          </div>
        ))}
    </section>
  )
}
