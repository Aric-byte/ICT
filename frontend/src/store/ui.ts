import { create } from 'zustand'

export type ToastKind = 'success' | 'error' | 'info'

export interface ToastItem {
    id: string
    kind: ToastKind
    message: string
    traceId?: string
    durationMs: number
}

export type HealthStatus = 'up' | 'down' | 'unknown'

export interface UiState {
    toasts: ToastItem[]
    health: HealthStatus
    pushToast: (toast: Omit<ToastItem, 'id' | 'durationMs'> & { durationMs?: number }) => void
    dismissToast: (id: string) => void
    setHealth: (status: HealthStatus) => void
}

let seq = 0
function nextId(): string {
    seq += 1
    return `toast-${Date.now()}-${seq}`
}

export const useUiStore = create<UiState>((set) => ({
    toasts: [],
    health: 'unknown',
    pushToast: (toast) => {
        const item: ToastItem = {
            id: nextId(),
            kind: toast.kind,
            message: toast.message,
            traceId: toast.traceId,
            durationMs: toast.durationMs ?? 4000,
        }
        set((s) => ({ toasts: [...s.toasts, item] }))
        if (item.durationMs > 0) {
            setTimeout(() => {
                set((s) => ({ toasts: s.toasts.filter((t) => t.id !== item.id) }))
            }, item.durationMs)
        }
    },
    dismissToast: (id) => set((s) => ({ toasts: s.toasts.filter((t) => t.id !== id) })),
    setHealth: (status) => set({ health: status }),
}))

export function toastSuccess(message: string) {
    useUiStore.getState().pushToast({ kind: 'success', message })
}

export function toastError(message: string, traceId?: string) {
    useUiStore.getState().pushToast({ kind: 'error', message, traceId, durationMs: 6000 })
}

export function toastInfo(message: string) {
    useUiStore.getState().pushToast({ kind: 'info', message })
}