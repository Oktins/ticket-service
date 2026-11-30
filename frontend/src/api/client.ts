import { useSession } from './session'
import { ApiError, type AuthResponse, type FieldError } from './types'

type RequestOptions = {
  method?: string
  body?: unknown
  query?: Record<string, string | number | boolean | Array<string | number> | null | undefined>
  retry?: boolean
}

let refreshInFlight: Promise<boolean> | null = null
let onUnauthorized: (next: string) => void = (next) => {
  const target = `/login?next=${encodeURIComponent(next)}`
  if (window.location.pathname + window.location.search !== target) {
    window.location.assign(target)
  }
}

export function setUnauthorizedHandler(handler: (next: string) => void) {
  onUnauthorized = handler
}

function endSession() {
  useSession.getState().clear()
  onUnauthorized(window.location.pathname + window.location.search)
}

export async function restoreSession(): Promise<boolean> {
  return refreshSession()
}

export async function api<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const response = await apiResponse(path, options)
  if (response.status === 204) {
    return undefined as T
  }
  const text = await response.text()
  return (text ? JSON.parse(text) : undefined) as T
}

export async function apiResponse(path: string, options: RequestOptions = {}): Promise<Response> {
  const response = await send(path, options)
  if (response.status === 401 && !path.startsWith('/auth/')) {
    discardBody(response)
    if (!options.retry) {
      const restored = await refreshSession()
      if (!restored) {
        endSession()
        throw new ApiError(401, 'UNAUTHORIZED', 'Сессия завершена')
      }
      return apiResponse(path, { ...options, retry: true })
    }
    endSession()
    throw new ApiError(401, 'UNAUTHORIZED', 'Сессия завершена')
  }
  if (!response.ok) {
    throw await toApiError(response)
  }
  return response
}

async function send(path: string, options: RequestOptions): Promise<Response> {
  const headers = new Headers()
  const token = useSession.getState().accessToken
  if (token) {
    headers.set('Authorization', `Bearer ${token}`)
  }
  if (options.body !== undefined) {
    headers.set('Content-Type', 'application/json')
  }
  try {
    return await fetch(`/api/v1${path}${toQuery(options.query)}`, {
      method: options.method ?? (options.body === undefined ? 'GET' : 'POST'),
      headers,
      body: options.body === undefined ? undefined : JSON.stringify(options.body),
      credentials: 'include',
    })
  } catch {
    throw new ApiError(0, 'NETWORK', 'Сервис временно недоступен')
  }
}

async function refreshSession(): Promise<boolean> {
  if (!refreshInFlight) {
    refreshInFlight = withRefreshLock(performRefresh).finally(() => {
      refreshInFlight = null
    })
  }
  return refreshInFlight
}

function withRefreshLock(task: () => Promise<boolean>): Promise<boolean> {
  const locks = typeof navigator === 'undefined' ? undefined : navigator.locks
  if (!locks) {
    return task()
  }
  // В типах TypeScript callback замка не возвращает Promise, хотя браузер его дожидается.
  const request = locks.request.bind(locks) as (
    name: string,
    callback: () => Promise<boolean>,
  ) => Promise<boolean>
  return request('tf-refresh', task)
}

async function performRefresh(): Promise<boolean> {
  let response: Response
  try {
    response = await fetch('/api/v1/auth/refresh', { method: 'POST', credentials: 'include' })
  } catch {
    throw new ApiError(0, 'NETWORK', 'Сервис временно недоступен')
  }
  if (response.status === 401) {
    discardBody(response)
    useSession.getState().clear()
    return false
  }
  if (!response.ok) {
    throw await toApiError(response)
  }
  const body = (await response.json()) as AuthResponse
  useSession.getState().setSession(body)
  return true
}

/** Тело ответа 401 не читается; без отмены запрос остаётся незавершённым и держит соединение. */
function discardBody(response: Response) {
  void response.body?.cancel().catch(() => undefined)
}

async function toApiError(response: Response): Promise<ApiError> {
  let payload: {
    status?: number
    code?: string
    detail?: string
    title?: string
    errors?: FieldError[]
    traceId?: string
  } = {}
  try {
    payload = (await response.json()) as typeof payload
  } catch {
    payload = {}
  }
  const status = payload.status ?? response.status
  const detail =
    status >= 500
      ? 'Сервис временно недоступен'
      : (payload.detail ?? payload.title ?? 'Запрос не выполнен')
  return new ApiError(
    status,
    payload.code ?? 'ERROR',
    detail,
    payload.errors ?? [],
    payload.traceId,
  )
}

function toQuery(query: RequestOptions['query']): string {
  if (!query) {
    return ''
  }
  const params = new URLSearchParams()
  for (const [key, value] of Object.entries(query)) {
    if (value === undefined || value === null || value === '') {
      continue
    }
    if (Array.isArray(value)) {
      for (const item of value) {
        params.append(key, String(item))
      }
    } else {
      params.set(key, String(value))
    }
  }
  const text = params.toString()
  return text ? `?${text}` : ''
}
