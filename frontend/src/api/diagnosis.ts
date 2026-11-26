import request, { openStream } from './request'
import type { ApiResponse } from '../types/api'

export interface CitationView {
    sourceType: string
    sourceRef: string
    title: string
    excerpt: string
}

export interface CauseView {
    text: string
    confidence: string
    citations: CitationView[]
}

export interface NextStepView {
    action: string
    expectedObservation: string
    riskLevel: string
    citations: CitationView[]
}

export interface AnswerView {
    questionId: string
    generationStatus: string
    restate: string
    explanation: string
    causes: CauseView[]
    nextStep: NextStepView
    citations: CitationView[]
    confidence: string
    confidenceReason: string
    evidenceGaps: string[]
    safetyNotice: string
    techStack: string
    contextCompleteness: string
}

export function ask(question: string, techStack?: string) {
    return request
        .post<ApiResponse<AnswerView>>('/api/v1/diagnosis/questions', { question, techStack })
        .then((r) => r.data.data)
}

export interface StreamHandlers {
    onContext?: (data: Record<string, unknown>) => void
    onChunk?: (data: { section: string; delta: string }) => void
    onNextStep?: (data: NextStepView) => void
    onFinal?: (data: AnswerView) => void
    onError?: (err: Error) => void
}

/**
 * 流式诊断问答。
 *
 * <p>必须经 request.ts 的 openStream 统一封装；断流但未收到 final 事件时，明确回调错误，避免 UI 永久停留在推理中。
 */
export async function askStream(question: string, techStack: string | undefined, handlers: StreamHandlers) {
    let receivedFinal = false
    try {
        const stream = await openStream('/api/v1/diagnosis/questions/stream', {
            body: { question, techStack },
        })
        const reader = stream.getReader()
        const decoder = new TextDecoder()
        let buffer = ''
        for (; ;) {
            const { done, value } = await reader.read()
            if (done) break
            buffer += decoder.decode(value, { stream: true })
            const parts = buffer.split('\n\n')
            buffer = parts.pop() || ''
            for (const part of parts) {
                if (parseEvent(part, handlers)) receivedFinal = true
            }
        }
        if (buffer.trim() && parseEvent(buffer, handlers)) {
            receivedFinal = true
        }
        if (!receivedFinal) {
            handlers.onError?.(new Error('流式响应提前结束：未收到最终诊断结论，请重试'))
        }
    } catch (e) {
        handlers.onError?.(e instanceof Error ? e : new Error(String(e)))
    }
}

function parseEvent(raw: string, handlers: StreamHandlers): boolean {
    const lines = raw.split('\n')
    let event = ''
    let data = ''
    for (const line of lines) {
        if (line.startsWith('event:')) event = line.substring(6).trim()
        else if (line.startsWith('data:')) data += line.substring(5).trim()
    }
    if (!event || !data) return false
    try {
        const parsed = JSON.parse(data)
        const payload =
            parsed && typeof parsed === 'object' && 'data' in parsed ? (parsed as { data: unknown }).data : parsed
        if (event === 'context') handlers.onContext?.(payload as Record<string, unknown>)
        else if (event === 'chunk') handlers.onChunk?.(payload as { section: string; delta: string })
        else if (event === 'next_step') handlers.onNextStep?.(payload as NextStepView)
        else if (event === 'final') {
            handlers.onFinal?.(payload as AnswerView)
            return true
        }
    } catch {
        // ignore malformed event
    }
    return false
}