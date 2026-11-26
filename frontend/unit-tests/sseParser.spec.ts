import { expect, test } from '@playwright/test'
import { createSseParser } from '../src/api/sseParser'

test('解析正常事件流并标记 final', () => {
    const events: string[] = []
    let final: unknown
    const parser = createSseParser({
        onContext: (data) => events.push(`context:${String(data.techStack)}`),
        onChunk: (data) => events.push(`chunk:${data.delta}`),
        onNextStep: (data) => events.push(`next:${JSON.stringify(data)}`),
        onFinal: (data) => {
            final = data
        },
    })

    parser.feed('event: stream_version\ndata: {"streamVersion":"2.0"}\n\n')
    parser.feed('event: context\ndata: {"data":{"techStack":"JAVA"}}\n\n')
    parser.feed('event: chunk\ndata: {"data":{"section":"EXPLANATION","delta":"你好"}}\n\n')
    parser.feed('event: next_step\ndata: {"data":{"action":"fix"}}\n\n')
    parser.feed('event: final\ndata: {"data":{"questionId":"q1"}}\n\n')
    parser.flush()

    expect(parser.hasFinal()).toBe(true)
    expect(parser.hasError()).toBe(false)
    expect(events).toEqual(['context:JAVA', 'chunk:你好', 'next:{"action":"fix"}'])
    expect(final).toEqual({ questionId: 'q1' })
})

test('兼容 CRLF 分帧与分行', () => {
    let final: unknown
    const parser = createSseParser({
        onFinal: (data) => {
            final = data
        },
    })

    parser.feed('event: final\r\ndata: {"data":{"questionId":"q-crlf"}}\r\n\r\n')
    parser.flush()

    expect(parser.hasFinal()).toBe(true)
    expect(final).toEqual({ questionId: 'q-crlf' })
})

test('兼容跨 chunk 的 CRLF 拆分', () => {
    let final: unknown
    const parser = createSseParser({
        onFinal: (data) => {
            final = data
        },
    })

    parser.feed('event: final\r\ndata: {"data":{"quest')
    parser.feed('ionId":"q-split"}}\r\n\r\n')
    parser.flush()

    expect(final).toEqual({ questionId: 'q-split' })
})

test('拼接多行 data', () => {
    let final: unknown
    const parser = createSseParser({
        onFinal: (data) => {
            final = data
        },
    })

    parser.feed('event: final\ndata: {"data":\ndata: {"questionId":"q-multi"}}\n\n')
    parser.flush()

    expect(final).toEqual({ questionId: 'q-multi' })
})

test('跳过心跳注释且不影响后续事件', () => {
    const events: string[] = []
    const parser = createSseParser({
        onChunk: (data) => events.push(data.delta),
        onFinal: () => events.push('final'),
    })

    parser.feed(':heartbeat\n\n')
    parser.feed('event: chunk\ndata: {"data":{"section":"X","delta":"a"}}\n\n')
    parser.feed('event: final\ndata: {"data":{"questionId":"q"}}\n\n')

    expect(events).toEqual(['a', 'final'])
})

test('解析 degraded 事件', () => {
    let status = ''
    const parser = createSseParser({
        onDegraded: (data) => {
            status = data.generationStatus
        },
    })

    parser.feed('event: degraded\ndata: {"data":{"generationStatus":"KNOWLEDGE_FALLBACK"}}\n\n')

    expect(status).toBe('KNOWLEDGE_FALLBACK')
})

test('error 事件携带错误码并忽略后续 chunk', () => {
    const chunks: string[] = []
    let meta: { errorCode?: string; retryAfterSeconds?: number } | undefined
    const parser = createSseParser({
        onChunk: (data) => chunks.push(data.delta),
        onError: (_err, details) => {
            meta = details
        },
    })

    parser.feed(
        'event: error\ndata: {"data":{"message":"limited","errorCode":"DIAGNOSIS_RATE_LIMITED","retryAfterSeconds":60}}\n\n',
    )
    parser.feed('event: chunk\ndata: {"data":{"section":"X","delta":"ignored"}}\n\n')

    expect(parser.hasError()).toBe(true)
    expect(meta).toEqual({ errorCode: 'DIAGNOSIS_RATE_LIMITED', retryAfterSeconds: 60 })
    expect(chunks).toEqual([])
})

test('未收到 final 时 hasFinal 为 false', () => {
    const parser = createSseParser({})

    parser.feed('event: chunk\ndata: {"data":{"section":"X","delta":"a"}}\n\n')
    parser.flush()

    expect(parser.hasFinal()).toBe(false)
})

test('非法 JSON 数据被丢弃且不抛错', () => {
    let called = false
    const parser = createSseParser({
        onFinal: () => {
            called = true
        },
    })

    parser.feed('event: final\ndata: not-json\n\n')
    parser.flush()

    expect(called).toBe(false)
})