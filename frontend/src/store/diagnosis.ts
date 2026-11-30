import { create } from 'zustand'
import type { AnswerView } from '../types/api'

export interface DiagnosisMessage {
    id: string
    question: string
    answer: AnswerView | null
    streaming: boolean
    error: string
}

export interface DiagnosisState {
    threadId: string | null
    messages: DiagnosisMessage[]
    streaming: boolean
    abortController: AbortController | null
    lastExplanation: string
    setThreadId: (id: string | null) => void
    startStreaming: (question: string) => string
    finishStreaming: (messageId: string, answer: AnswerView) => void
    failStreaming: (messageId: string, error: string) => void
    appendExplanation: (delta: string) => void
    setAbortController: (c: AbortController | null) => void
    reset: () => void
}

let seq = 0
function nextId(): string {
    seq += 1
    return `msg-${Date.now()}-${seq}`
}

function loadInitial(): { threadId: string | null; lastExplanation: string } {
    if (typeof sessionStorage === 'undefined') return { threadId: null, lastExplanation: '' }
    return {
        threadId: sessionStorage.getItem('diagnosis.threadId') || null,
        lastExplanation: sessionStorage.getItem('diagnosis.lastExplanation') || '',
    }
}

const initial = loadInitial()

export const useDiagnosisStore = create<DiagnosisState>((set) => ({
    threadId: initial.threadId,
    messages: [],
    streaming: false,
    abortController: null,
    lastExplanation: initial.lastExplanation,
    setThreadId: (id) => {
        if (typeof sessionStorage !== 'undefined') {
            if (id) sessionStorage.setItem('diagnosis.threadId', id)
            else sessionStorage.removeItem('diagnosis.threadId')
        }
        set({ threadId: id })
    },
    startStreaming: (question) => {
        const id = nextId()
        const msg: DiagnosisMessage = { id, question, answer: null, streaming: true, error: '' }
        set((s) => ({
            messages: [...s.messages, msg],
            streaming: true,
            lastExplanation: '',
        }))
        return id
    },
    finishStreaming: (messageId, answer) => {
        set((s) => ({
            messages: s.messages.map((m) => (m.id === messageId ? { ...m, answer, streaming: false } : m)),
            streaming: false,
            abortController: null,
        }))
        if (typeof sessionStorage !== 'undefined') {
            sessionStorage.setItem('diagnosis.lastExplanation', answer.explanation || '')
        }
    },
    failStreaming: (messageId, error) => {
        set((s) => ({
            messages: s.messages.map((m) =>
                m.id === messageId ? { ...m, streaming: false, error } : m,
            ),
            streaming: false,
            abortController: null,
        }))
    },
    appendExplanation: (delta) => set((s) => ({ lastExplanation: s.lastExplanation + delta })),
    setAbortController: (c) => set({ abortController: c }),
    reset: () =>
        set({
            messages: [],
            streaming: false,
            abortController: null,
            lastExplanation: '',
        }),
}))