import { expect, test } from '@playwright/test'
import { openStream } from '../src/api/request'

const originalFetch = globalThis.fetch

test.afterEach(() => {
    globalThis.fetch = originalFetch
})

function jsonResponse(body: unknown, status = 200) {
    return new Response(JSON.stringify(body), {
        status,
        headers: { 'content-type': 'application/json' },
    })
}

test('HTTP 200 业务错误 JSON 抛出 message 与 traceId', async () => {
    globalThis.fetch = (async () => jsonResponse({ code: 400, message: '参数不合法', traceId: 't-1' })) as typeof fetch

    await expect(openStream('/api/v1/diagnosis/questions/stream', { body: { question: 'x' } })).rejects.toThrow(
        '参数不合法（traceId: t-1）',
    )
})

test('HTTP 200 非事件流抛出明确错误', async () => {
    globalThis.fetch = (async () => jsonResponse({ code: 200, data: null })) as typeof fetch

    await expect(openStream('/api/v1/diagnosis/questions/stream')).rejects.toThrow('服务端未返回流式响应')
})

test('非 2xx 响应读取 message', async () => {
    globalThis.fetch = (async () => jsonResponse({ message: '服务端错误' }, 500)) as typeof fetch

    await expect(openStream('/api/v1/diagnosis/questions/stream')).rejects.toThrow('服务端错误')
})

test('事件流响应返回原始 ReadableStream', async () => {
    const body = new ReadableStream<Uint8Array>({
        start(controller) {
            controller.enqueue(new TextEncoder().encode('event: final\ndata: {}\n\n'))
            controller.close()
        },
    })
    globalThis.fetch = (async () =>
        new Response(body, {
            status: 200,
            headers: { 'content-type': 'text/event-stream' },
        })) as typeof fetch

    const stream = await openStream('/api/v1/diagnosis/questions/stream')
    const reader = stream.getReader()
    const first = await reader.read()

    expect(new TextDecoder().decode(first.value)).toContain('event: final')
})