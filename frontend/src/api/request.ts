import axios, { type AxiosInstance, type InternalAxiosRequestConfig, type AxiosResponse } from 'axios'
import type { ApiResponse } from '../types/api'

const viteEnv = (import.meta as ImportMeta & { env?: Record<string, string | undefined> }).env
const apiBase = viteEnv?.VITE_API_BASE_URL || ''

const OPERATOR_ID_KEY = 'operatorId'
const OPERATOR_ROLE_KEY = 'operatorRole'

/** 操作者身份统一从本地存储读取，供 axios 与流式请求共用。 */
function operatorHeaders(): Record<string, string> {
    const storage = typeof localStorage === 'undefined' ? null : localStorage
    return {
        'X-Operator-Id': storage?.getItem(OPERATOR_ID_KEY) || 'student-1',
        'X-Operator-Role': storage?.getItem(OPERATOR_ROLE_KEY) || 'STUDENT',
    }
}

const request: AxiosInstance = axios.create({
    baseURL: apiBase,
    timeout: 30000,
})

request.interceptors.request.use(
    (config: InternalAxiosRequestConfig) => {
        Object.entries(operatorHeaders()).forEach(([name, value]) => config.headers.set(name, value))
        return config
    },
    (error) => Promise.reject(error),
)

request.interceptors.response.use(
    (response: AxiosResponse<ApiResponse>) => {
        const body = response.data
        if (body && typeof body.code === 'number' && body.code !== 200) {
            return Promise.reject(new Error(body.message || '请求失败'))
        }
        return response
    },
    (error) => {
        const msg = error.response?.data?.message || error.message || '网络错误'
        return Promise.reject(new Error(msg))
    },
)

export interface StreamRequestInit {
    method?: string
    body?: unknown
    signal?: AbortSignal
}

/**
 * 流式（SSE）请求的统一出入口。
 *
 * <p>页面与业务 api 不得自行 fetch 后端地址，必须经此方法，以复用 baseURL、操作者身份头与统一错误语义。
 */
export async function openStream(path: string, init: StreamRequestInit = {}): Promise<ReadableStream<Uint8Array>> {
    const response = await fetch(`${apiBase}${path}`, {
        method: init.method || 'POST',
        headers: {
            'Content-Type': 'application/json',
            ...operatorHeaders(),
        },
        body: init.body === undefined ? undefined : JSON.stringify(init.body),
        signal: init.signal,
    })

    const contentType = response.headers.get('content-type') || ''
    if (!response.ok) {
        let message = `请求失败（HTTP ${response.status}）`
        try {
            const body = (await response.json()) as { message?: string }
            if (body?.message) message = body.message
        } catch {
            // 非 JSON 错误响应，保留默认提示
        }
        throw new Error(message)
    }

    if (!contentType.includes('text/event-stream')) {
        const text = await response.text()
        let body: { code?: number; message?: string; traceId?: string } | null = null
        try {
            body = JSON.parse(text) as { code?: number; message?: string; traceId?: string }
        } catch {
            body = null
        }
        if (body && typeof body.code === 'number' && body.code !== 200) {
            const trace = body.traceId ? `（traceId: ${body.traceId}）` : ''
            throw new Error(`${body.message || `请求失败（业务码 ${body.code}）`}${trace}`)
        }
        throw new Error('服务端未返回流式响应（Content-Type 不是 text/event-stream）')
    }

    if (!response.body) {
        throw new Error('流式响应为空')
    }
    return response.body
}

export default request