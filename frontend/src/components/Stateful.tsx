import { type ReactNode } from 'react'

export function Skeleton({ lines = 3, height }: { lines?: number; height?: string }) {
    return (
        <div className="skeleton" aria-busy="true" aria-label="加载中">
            {Array.from({ length: lines }).map((_, i) => (
                <div
                    key={i}
                    className="skeleton-line"
                    style={height ? { height } : undefined}
                />
            ))}
        </div>
    )
}

export function LoadingState({ label = '加载中...' }: { label?: string }) {
    return (
        <div className="state-loading" role="status" aria-live="polite">
            <div className="state-spinner" aria-hidden="true" />
            <span>{label}</span>
        </div>
    )
}

export function EmptyState({
    title = '暂无数据',
    description,
    action,
    icon = '∅',
}: {
    title?: string
    description?: string
    action?: ReactNode
    icon?: ReactNode
}) {
    return (
        <div className="state-empty" role="status">
            <div className="state-icon" aria-hidden="true">
                {icon}
            </div>
            <div className="state-title">{title}</div>
            {description && <div className="state-description">{description}</div>}
            {action && <div className="state-action">{action}</div>}
        </div>
    )
}

export function ErrorState({
    message,
    traceId,
    onRetry,
}: {
    message: string
    traceId?: string
    onRetry?: () => void
}) {
    return (
        <div className="state-error" role="alert">
            <div className="state-icon state-icon-error" aria-hidden="true">
                ⚠
            </div>
            <div className="state-title">出错了</div>
            <div className="state-description">{message}</div>
            {traceId && (
                <div className="state-trace" title="点击复制 traceId">
                    traceId: {traceId}
                </div>
            )}
            {onRetry && (
                <button className="state-retry-btn" onClick={onRetry}>
                    重试
                </button>
            )}
        </div>
    )
}

export interface StatefulProps {
    loading: boolean
    error: Error | null
    empty: boolean
    children: ReactNode
    emptyTitle?: string
    emptyDescription?: string
    emptyAction?: ReactNode
    emptyIcon?: ReactNode
    onRetry?: () => void
    skeletonLines?: number
}

export function Stateful({
    loading,
    error,
    empty,
    children,
    emptyTitle,
    emptyDescription,
    emptyAction,
    emptyIcon,
    onRetry,
    skeletonLines,
}: StatefulProps) {
    if (loading) {
        return <Skeleton lines={skeletonLines ?? 3} />
    }
    if (error) {
        const traceId =
            'traceId' in error ? (error as { traceId?: string }).traceId : undefined
        return <ErrorState message={error.message} traceId={traceId} onRetry={onRetry} />
    }
    if (empty) {
        return (
            <EmptyState
                title={emptyTitle}
                description={emptyDescription}
                action={emptyAction}
                icon={emptyIcon}
            />
        )
    }
    return <>{children}</>
}