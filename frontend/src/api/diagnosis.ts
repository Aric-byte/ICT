import request, { openStream } from './request'
import { createSseParser } from './sseParser'
import type { ApiResponse, AnswerView, NextStepView } from '../types/api'

export type { AnswerView, CitationView, CauseView, NextStepView, SessionContextSummaryView } from '../types/api'

export interface DiagnosisContext {
    sessionId?: string
    labCode?: string
}

export interface CapabilitiesView {
    provider: string
    configured: boolean
    status: string
    streamVersion: string
    events: string[]
    note: string
}

export function getCapabilities() {
    return request.get<ApiResponse<CapabilitiesView>>('/api/v1/diagnosis/capabilities').then((r) => r.data.data)
}

export function ask(question: string, techStack?: string, context?: DiagnosisContext) {
    return request
        .post<ApiResponse<AnswerView>>('/api/v1/diagnosis/questions', {
            question,
            techStack,
            sessionId: context?.sessionId,
            labCode: context?.labCode,
        })
        .then((r) => r.data.data)
}

export interface StreamHandlers {
    onContext?: (data: Record<string, unknown>) => void
    onChunk?: (data: { section: string; delta: string }) => void
    onNextStep?: (data: NextStepView) => void
    onDegraded?: (data: { generationStatus: string }) => void
    onFinal?: (data: AnswerView) => void
    onError?: (err: Error, meta?: { errorCode?: string; retryAfterSeconds?: number }) => void
}

/**
 * 流式诊断问答。
 *
 * <p>必须经 request.ts 的 openStream 统一封装；断流但未收到 final 事件时，明确回调错误，避免 UI 永久停留在推理中。
 */
export async function askStream(
    question: string,
    techStack: string | undefined,
    handlers: StreamHandlers,
    context?: DiagnosisContext,
    signal?: AbortSignal,
) {
    try {
        const stream = await openStream('/api/v1/diagnosis/questions/stream', {
            body: {
                question,
                techStack,
                sessionId: context?.sessionId,
                labCode: context?.labCode,
            },
            signal,
        })
        const parser = createSseParser<AnswerView, NextStepView>(handlers)
        const reader = stream.getReader()
        const decoder = new TextDecoder()
        for (;;) {
            const { done, value } = await reader.read()
            if (done) {
                break
            }
            parser.feed(decoder.decode(value, { stream: true }))
        }
        parser.flush()
        if (!parser.hasFinal() && !parser.hasError()) {
            handlers.onError?.(new Error('流式响应提前结束：未收到最终诊断结论，请重试'))
        }
    } catch (e) {
        if (e instanceof Error && e.name === 'AbortError') {
            return
        }
        handlers.onError?.(e instanceof Error ? e : new Error(String(e)))
    }
}