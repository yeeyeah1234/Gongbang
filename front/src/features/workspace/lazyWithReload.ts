import { lazy, type ComponentType, type LazyExoticComponent } from 'react'

const RELOAD_STORAGE_KEY = 'gongbang:chunk-reload-at'
const RELOAD_COOLDOWN_MS = 10_000

/**
 * 배포 직후 옛 해시 청크(404)로 동적 import가 실패하면 한 번만 새로고침해 최신 번들을 받는다.
 * 오프라인이거나 10초 내 이미 새로고침했거나 sessionStorage를 못 쓰면 에러를 그대로 던진다.
 */
export function lazyWithReload<P extends object = Record<string, never>>(
  factory: () => Promise<{ default: ComponentType<P> }>,
): LazyExoticComponent<ComponentType<P>> {
  return lazy(() =>
    factory().catch((error: unknown) => {
      if (typeof navigator !== 'undefined' && navigator.onLine === false) {
        throw error
      }

      const now = Date.now()
      let shouldReload = false
      try {
        const raw = window.sessionStorage.getItem(RELOAD_STORAGE_KEY)
        const lastReloadAt = raw !== null && raw !== '' ? Number(raw) : Number.NaN
        if (!Number.isFinite(lastReloadAt) || now - lastReloadAt >= RELOAD_COOLDOWN_MS) {
          window.sessionStorage.setItem(RELOAD_STORAGE_KEY, String(now))
          shouldReload = true
        }
      } catch {
        // 저장소를 못 쓰면 무한 새로고침을 막기 위해 새로고침하지 않는다
        shouldReload = false
      }

      if (!shouldReload) {
        throw error
      }

      window.location.reload()
      return new Promise<{ default: ComponentType<P> }>(() => {})
    }),
  )
}
