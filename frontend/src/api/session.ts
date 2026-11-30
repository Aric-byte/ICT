import request from './request'
import type { ApiResponse, SessionView, TimelineItem, ContextView } from '../types/api'

export type { SessionView, TimelineItem, ContextView } from '../types/api'

export function startSession(labId: number, versionNo: number) {
    return request
        .post<ApiResponse<SessionView>>('/api/v1/sessions', {
            labId,
            versionNo,
            preconditionConfirmed: true,
        })
        .then((r) => r.data.data)
}

export function advanceSession(sessionId: string, expectStepNo: number) {
    return request
        .post<ApiResponse<SessionView>>(`/api/v1/sessions/${sessionId}/advance`, { expectStepNo })
        .then((r) => r.data.data)
}

export function getSessionStatus(sessionId: string) {
    return request
        .get<ApiResponse<SessionView>>(`/api/v1/sessions/${sessionId}`)
        .then((r) => r.data.data)
}

export function getSessionContext(sessionId: string) {
    return request
        .get<ApiResponse<ContextView>>(`/api/v1/sessions/${sessionId}/context`)
        .then((r) => r.data.data)
}

export function getTimeline(sessionId: string) {
    return request
        .get<ApiResponse<TimelineItem[]>>(`/api/v1/sessions/${sessionId}/timeline`)
        .then((r) => r.data.data)
}