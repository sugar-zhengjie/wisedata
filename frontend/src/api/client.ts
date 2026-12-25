import axios from 'axios'
import { message } from 'antd'
import type { ApiResponse } from './types'

const API_KEY_STORAGE = 'wisedata-api-key'
const AUTH_TOKEN_STORAGE = 'wisedata-auth-token'
const PROJECT_CODE_STORAGE = 'wisedata-project-code'

export function getProjectCode(): string {
  return localStorage.getItem(PROJECT_CODE_STORAGE) || 'default'
}

export function setProjectCode(code: string) {
  localStorage.setItem(PROJECT_CODE_STORAGE, code)
  window.dispatchEvent(new Event('wisedata-project-change'))
}

export type ProjectChoice = { code: string; name?: string }

/** 若当前缓存项目不在可访问列表中则返回 false，需重新选择 */
export function isProjectAllowed(code: string, accessible: ProjectChoice[]): boolean {
  return accessible.some((p) => p.code === code)
}

/**
 * 登录后解析应进入的项目：唯一则自动选中；已缓存且仍有效则保留；否则需选择页。
 */
export function resolveProjectAfterLogin(accessible: ProjectChoice[]): 'pick' | 'ok' {
  if (!accessible.length) {
    return 'pick'
  }
  const current = getProjectCode()
  if (current && isProjectAllowed(current, accessible)) {
    return 'ok'
  }
  if (accessible.length === 1) {
    setProjectCode(accessible[0].code)
    return 'ok'
  }
  return 'pick'
}
const API_KEY_STORAGE_LEGACY = 'shupilot-api-key'
const API_KEY_STORAGE_LEGACY2 = 'data-agent-api-key'

export function getApiKey(): string {
  return (
    localStorage.getItem(API_KEY_STORAGE) ||
    localStorage.getItem(API_KEY_STORAGE_LEGACY) ||
    localStorage.getItem(API_KEY_STORAGE_LEGACY2) ||
    import.meta.env.VITE_API_KEY ||
    'dev-api-key-change-me'
  )
}

export function setApiKey(key: string) {
  localStorage.setItem(API_KEY_STORAGE, key)
}

export function getAuthToken(): string {
  return localStorage.getItem(AUTH_TOKEN_STORAGE) || ''
}

export function setAuthToken(token: string) {
  localStorage.setItem(AUTH_TOKEN_STORAGE, token)
}

export function clearAuthToken() {
  localStorage.removeItem(AUTH_TOKEN_STORAGE)
}

/** 问数 / 直接问数 / 再检查等长耗时编排（与后端同步执行一致） */
export const CONVERSATION_LONG_MS = 600_000

export type HttpConfigWithToast = import('axios').AxiosRequestConfig & { skipErrorToast?: boolean }

export function conversationLongHttpConfig(): HttpConfigWithToast {
  return { timeout: CONVERSATION_LONG_MS, skipErrorToast: true }
}

export function isHttpTimeoutError(e: unknown): boolean {
  const ax = e as { code?: string; message?: string }
  return ax.code === 'ECONNABORTED' || /timeout/i.test(ax.message ?? '')
}

export const http = axios.create({
  baseURL: '/api',
  timeout: 120000,
})

http.interceptors.request.use((config) => {
  config.headers['X-API-Key'] = getApiKey()
  config.headers['X-Project-Code'] = getProjectCode()
  const token = getAuthToken()
  if (token) {
    config.headers.Authorization = `Bearer ${token}`
  }
  return config
})

http.interceptors.response.use(
  (response) => {
    if (response.config.responseType === 'blob' || response.config.responseType === 'arraybuffer') {
      return response
    }
    const body = response.data as ApiResponse<unknown>
    if (body && typeof body.code === 'number' && body.code !== 200) {
      message.error(body.message || '请求失败')
      return Promise.reject(new Error(body.message || '请求失败'))
    }
    return response
  },
  (error) => {
    if ((error.config as { skipErrorToast?: boolean } | undefined)?.skipErrorToast) {
      return Promise.reject(error)
    }
    const msg = error.code === 'ECONNABORTED'
      ? '请求超时，请稍后重试'
      : (error.response?.data?.message || error.message || '网络错误')
    message.error(msg)
    return Promise.reject(error)
  },
)

export async function unwrap<T>(promise: Promise<{ data: ApiResponse<T> }>): Promise<T> {
  const { data } = await promise
  return data.data
}
