import { useEffect } from 'react'
import { useUiStore } from '../store/ui'

export default function ToastContainer() {
    const toasts = useUiStore((s) => s.toasts)
    const dismiss = useUiStore((s) => s.dismissToast)

    useEffect(() => {
        function onKey(e: KeyboardEvent) {
            if (e.key === 'Escape' && toasts.length > 0) {
                dismiss(toasts[toasts.length - 1].id)
            }
        }
        window.addEventListener('keydown', onKey)
        return () => window.removeEventListener('keydown', onKey)
    }, [toasts, dismiss])

    if (toasts.length === 0) return null

    return (
        <div className="toast-container" role="region" aria-label="通知">
            {toasts.map((t) => (
                <div key={t.id} className={`toast toast-${t.kind}`} role="alert">
                    <div className="toast-icon">
                        {t.kind === 'success' && '✓'}
                        {t.kind === 'error' && '✕'}
                        {t.kind === 'info' && 'ℹ'}
                    </div>
                    <div className="toast-body">
                        <div className="toast-message">{t.message}</div>
                        {t.traceId && (
                            <div className="toast-trace" title="点击复制 traceId">
                                traceId: {t.traceId}
                            </div>
                        )}
                    </div>
                    <button
                        className="toast-close"
                        aria-label="关闭通知"
                        onClick={() => dismiss(t.id)}
                    >
                        ×
                    </button>
                </div>
            ))}
        </div>
    )
}