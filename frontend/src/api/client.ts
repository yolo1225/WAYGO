import { invalidateCollection } from '../composables/collectionCache'
import axios, { type InternalAxiosRequestConfig } from 'axios'

export const apiClient = axios.create({
  baseURL: '/api/v1',
  withCredentials: true,
  headers: { Accept: 'application/json' },
})

interface CsrfContext {
  token: string
  userId: string | null
}

interface SessionRequestConfig extends InternalAxiosRequestConfig {
  sessionVersion?: number
  csrfRequest?: Promise<CsrfContext>
  csrfRetried?: boolean
}

let sessionVersion = 0
let csrfRequest: Promise<CsrfContext> | null = null
let session: { userId: () => string | undefined; expire: () => void } | undefined

export function setSessionHandlers(handlers: NonNullable<typeof session>) {
  session = handlers
}

export function clearCsrfToken() {
  csrfRequest = null
}

function sessionChanged() {
  sessionVersion++
  clearCsrfToken()
}

function getCsrfContext(): Promise<CsrfContext> {
  if (!csrfRequest) {
    const request = apiClient
      .get<CsrfContext>('/auth/csrf')
      .then(response => response.data)
      .catch(error => {
        if (csrfRequest === request) clearCsrfToken()
        throw error
      })
    csrfRequest = request
  }
  return csrfRequest
}

apiClient.interceptors.request.use(async (config: SessionRequestConfig) => {
  config.sessionVersion ??= sessionVersion
  if (config.sessionVersion !== sessionVersion) throw new Error('登录状态已变更，请重试。')
  if (config.method && !['get', 'head', 'options'].includes(config.method.toLowerCase())) {
    const request = getCsrfContext()
    config.csrfRequest = request
    const context = await request
    if (config.sessionVersion !== sessionVersion) throw new Error('登录状态已变更，请重试。')
    const currentUser = session?.userId()
    if (currentUser && currentUser !== context.userId) {
      sessionChanged()
      session?.expire()
      throw new Error('登录状态已变更，请重新登录。')
    }
    config.headers.set('X-CSRF-Token', context.token)
  }
  return config
})

apiClient.interceptors.response.use(
  response => {
    const method = response.config.method?.toLowerCase()
    const path = response.config.url || ''
    if (method && !['get', 'head', 'options'].includes(method)) {
      if (/^\/(trips|trip-drafts|applications|participations)(?:\/|$)/.test(path)) {
        for (const prefix of ['/trips', '/me/trips', '/trip-drafts', '/me/applications']) invalidateCollection(prefix)
      }
      if (/^\/me\/blocks(?:\/|$)/.test(path)) {
        for (const prefix of ['/trips', '/me/trips', '/me/applications']) invalidateCollection(prefix)
      }
    }
    if (
      response.config.method === 'post'
      && ['/auth/login', '/auth/logout', '/auth/password/reset'].includes(response.config.url ?? '')
    ) sessionChanged()
    return response
  },
  error => {
    if (!axios.isAxiosError<{ code: string }>(error)) throw error
    const { response } = error
    const config = error.config as SessionRequestConfig | undefined
    if (config && config.sessionVersion === sessionVersion) {
      if (response?.status === 403 && response.data?.code === 'CSRF_INVALID' && config.csrfRequest) {
        if (config.csrfRequest === csrfRequest) clearCsrfToken()
        if (!config.csrfRetried) {
          config.csrfRetried = true
          return apiClient.request(config)
        }
      }
      if (response?.status === 401 && response.data?.code === 'AUTH_REQUIRED') {
        sessionChanged()
        session?.expire()
      }
    }
    throw error
  },
)
