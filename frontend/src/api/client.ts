import axios from 'axios'

export const apiClient = axios.create({
  baseURL: '/api/v1',
  withCredentials: true,
  headers: { Accept: 'application/json' },
})

let cachedCsrfToken: string | null = null
let csrfInflight: Promise<string> | null = null

export function clearCsrfToken() {
  cachedCsrfToken = null
  csrfInflight = null
}

async function getCsrfToken(): Promise<string> {
  if (cachedCsrfToken) return cachedCsrfToken
  if (!csrfInflight) {
    csrfInflight = apiClient
      .get<{ token: string }>('/auth/csrf')
      .then(res => {
        cachedCsrfToken = res.data.token
        return cachedCsrfToken
      })
      .finally(() => {
        csrfInflight = null
      })
  }
  return csrfInflight
}

apiClient.interceptors.request.use(async config => {
  if (config.method && !['get', 'head', 'options'].includes(config.method.toLowerCase())) {
    const token = await getCsrfToken()
    config.headers.set('X-CSRF-Token', token)
  }
  return config
})

apiClient.interceptors.response.use(
  response => response,
  async error => {
    const status = error?.response?.status
    const config = error?.config as (typeof error.config & { _csrfRetried?: boolean }) | undefined
    if (status === 403 && config && !config._csrfRetried && config.url !== '/auth/csrf') {
      clearCsrfToken()
      config._csrfRetried = true
      const token = await getCsrfToken()
      config.headers.set('X-CSRF-Token', token)
      return apiClient.request(config)
    }
    if (status === 401) {
      clearCsrfToken()
    }
    return Promise.reject(error)
  },
)
