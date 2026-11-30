import { create } from 'zustand'
import type { ContextView, SessionView } from '../types/api'

export interface SessionState {
    currentSession: SessionView | null
    currentContext: ContextView | null
    loading: boolean
    setSession: (s: SessionView | null) => void
    setContext: (c: ContextView | null) => void
    setLoading: (v: boolean) => void
    clear: () => void
}

export const useSessionStore = create<SessionState>((set) => ({
    currentSession: null,
    currentContext: null,
    loading: false,
    setSession: (s) => set({ currentSession: s }),
    setContext: (c) => set({ currentContext: c }),
    setLoading: (v) => set({ loading: v }),
    clear: () => set({ currentSession: null, currentContext: null, loading: false }),
}))