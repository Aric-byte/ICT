import axios, { type AxiosInstance, type InternalAxiosRequestConfig, type AxiosResponse } from 'axios'
import type { ApiResponse } from '../types/api'

const viteEnv = (import.meta as ImportMeta & { env?: Record<string, string | undefined> }).env
const apiBase = viteEnv?.VITE_API_BASE_URL || ''

const OPERATOR_ID_KEY = 'operatorId'
const OPERATOR_ROLE_KEY = 'operatorRole'

export interface ApiErrorOptions {
    code?: number
    traceId?: string
    retryAfterSeconds?: number
    httpStatus?: number
}

export class ApiError extends Error {
    code?: number
    traceId?: string
    retryAfterSeconds?: number
    httpStatus?: number

    constructor(message: string, opts?: ApiErrorOptions) {
        super(message)
        this.name = 'ApiError'
        this.code = opts?.code
        this.traceId = opts?.traceId
        this.retryAfterSeconds = opts?.retryAfterSeconds
        this.httpStatus = opts?.httpStatus
    }
}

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
            throw new ApiError(body.message || '请求失败', {
                code: body.code,
                traceId: body.traceId,
            })
        }
        return response
    },
    (error) => {
        const body = error.response?.data
        const traceId = body?.traceId
        const retryAfter = error.response?.headers?.['retry-after']
        const retryAfterSeconds = retryAfter ? Number(retryAfter) : undefined
        const msg = body?.message || error.message || '网络错误'
        throw new ApiError(msg, {
            code: body?.code,
            traceId,
            retryAfterSeconds: Number.isFinite(retryAfterSeconds) ? retryAfterSeconds : undefined,
            httpStatus: error.response?.status,
        })
    },
)

export interface StreamRequestInit {
    method?: string
    body?: unknown
    signal?: AbortSignal
}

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
        let traceId: string | undefined
        try {
            const body = (await response.json()) as { message?: string; traceId?: string }
            if (body?.message) message = body.message
            traceId = body?.traceId
        } catch {
            // 非 JSON 错误响应，保留默认提示
        }
        throw new ApiError(message, { traceId, httpStatus: response.status })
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
            throw new ApiError(body.message || `请求失败（业务码 ${body.code}）`, {
                code: body.code,
                traceId: body.traceId,
            })
        }
        throw new ApiError('服务端未返回流式响应（Content-Type 不是 text/event-stream）')
    }

    if (!response.body) {
        throw new ApiError('流式响应为空')
    }
    return response.body
}

export default request