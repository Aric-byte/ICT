import { create } from 'zustand'

interface AppState {
    appName: string
}

export const useAppStore = create<AppState>(() => ({
    appName: 'CloudLab Copilot',
}))
export { useOperatorStore, type OperatorRole, type OperatorState } from './operator'
export {
    useUiStore,
    type ToastKind,
    type ToastItem,
    type HealthStatus,
    type UiState,
    toastSuccess,
    toastError,
    toastInfo,
} from './ui'
export { useDiagnosisStore, type DiagnosisMessage, type DiagnosisState } from './diagnosis'
export { useSessionStore, type SessionState } from './session'