export interface SseParserHandlers<TFinal = unknown, TNextStep = unknown> {
    onContext?: (data: Record<string, unknown>) => void
    onChunk?: (data: { section: string; delta: string }) => void
    onNextStep?: (data: TNextStep) => void
    onDegraded?: (data: { generationStatus: string }) => void
    onFinal?: (data: TFinal) => void
    onError?: (err: Error, meta?: { errorCode?: string; retryAfterSeconds?: number }) => void
}

export interface SseParser {
    feed(chunk: string): void
    flush(): void
    hasFinal(): boolean
    hasError(): boolean
}

/**
 * 纯函数式 SSE 解析器：不依赖 DOM、fetch、React 或状态库，便于离线单测。
 *
 * <p>兼容 `\n\n` 与 `\r\n\r\n` 分帧、多行 data、心跳注释，以及 `error` / `degraded` 事件语义。
 */
export function createSseParser<TFinal = unknown, TNextStep = unknown>(
    handlers: SseParserHandlers<TFinal, TNextStep>,
): SseParser {
    let buffer = ''
    let finalReceived = false
    let failed = false

    const dispatch = (event: string, payload: unknown) => {
        if (failed && event !== 'final') {
            return
        }
        switch (event) {
            case 'context':
                handlers.onContext?.(payload as Record<string, unknown>)
                break
            case 'chunk':
                handlers.onChunk?.(payload as { section: string; delta: string })
                break
            case 'next_step':
                handlers.onNextStep?.(payload as TNextStep)
                break
            case 'degraded': {
                const data = (payload ?? {}) as { generationStatus?: string }
                handlers.onDegraded?.({ generationStatus: data.generationStatus || 'UNKNOWN' })
                break
            }
            case 'final':
                finalReceived = true
                handlers.onFinal?.(payload as TFinal)
                break
            case 'error': {
                const data = (payload ?? {}) as {
                    message?: string
                    errorCode?: string
                    retryAfterSeconds?: number
                }
                failed = true
                handlers.onError?.(new Error(data.message || '诊断流返回错误'), {
                    errorCode: data.errorCode,
                    retryAfterSeconds: data.retryAfterSeconds,
                })
                break
            }
            default:
                break
        }
    }

    const parseFrame = (rawFrame: string) => {
        const lines = rawFrame.split('\n')
        let event = ''
        const dataLines: string[] = []
        for (const line of lines) {
            if (!line || line.startsWith(':')) {
                continue
            }
            if (line.startsWith('event:')) {
                event = line.substring(6).trim()
            } else if (line.startsWith('data:')) {
                dataLines.push(line.substring(5).replace(/^ /, ''))
            }
        }
        if (!event || dataLines.length === 0) {
            return
        }
        let parsed: unknown
        try {
            parsed = JSON.parse(dataLines.join('\n'))
        } catch {
            return
        }
        const payload =
            parsed && typeof parsed === 'object' && 'data' in parsed
                ? (parsed as { data: unknown }).data
                : parsed
        dispatch(event, payload)
    }

    const drain = (flushRemaining: boolean) => {
        buffer = buffer.replace(/\r\n/g, '\n')
        const parts = buffer.split('\n\n')
        buffer = parts.pop() ?? ''
        for (const part of parts) {
            if (part.trim()) {
                parseFrame(part)
            }
        }
        if (flushRemaining && buffer.trim()) {
            parseFrame(buffer)
            buffer = ''
        }
    }

    return {
        feed(chunk: string) {
            buffer += chunk
            drain(false)
        },
        flush() {
            drain(true)
        },
        hasFinal() {
            return finalReceived
        },
        hasError() {
            return failed
        },
    }
}