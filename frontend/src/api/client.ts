import axios from 'axios'

export const apiClient = axios.create({
  baseURL: '/api/v1',
  withCredentials: true,
  headers: { Accept: 'application/json' },
})

apiClient.interceptors.request.use(async config => {
  if (config.method && !['get', 'head', 'options'].includes(config.method.toLowerCase())) {
    const csrf = await apiClient.get<{ token: string }>('/auth/csrf')
    config.headers.set('X-CSRF-Token', csrf.data.token)
  }
  return config
})
