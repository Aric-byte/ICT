import { useCallback, useEffect, useState } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import {
    advanceSession,
    getSessionContext,
    getTimeline,
    type ContextView,
    type TimelineItem,
} from '../api/session'
import { buildDiagnosisQuery } from '../lib/contextPresentation'
import { LoadingState, ErrorState } from '../components/Stateful'
import { formatDateTime } from '../utils/time'

const STATE_BADGE_CLASS: Record<string, string> = {
    IN_PROGRESS: 'state-badge--in_progress',
    PAUSED: 'state-badge--paused',
    BLOCKED: 'state-badge--blocked',
    COMPLETED: 'state-badge--completed',
    ABANDONED: 'state-badge--abandoned',
}

const STATE_LABEL: Record<string, string> = {
    IN_PROGRESS: '进行中',
    PAUSED: '已暂停',
    BLOCKED: '已阻塞',
    COMPLETED: '已完成',
    ABANDONED: '已放弃',
}

function SessionDetail() {
    const { sessionId } = useParams<{ sessionId: string }>()
    const navigate = useNavigate()
    const [ctx, setCtx] = useState<ContextView | null>(null)
    const [timeline, setTimeline] = useState<TimelineItem[]>([])
    const [advancing, setAdvancing] = useState(false)
    const [error, setError] = useState<Error | null>(null)

    const refresh = useCallback(() => {
        if (!sessionId) return
        Promise.all([getSessionContext(sessionId), getTimeline(sessionId)])
            .then(([c, t]) => {
                setCtx(c)
                setTimeline(t)
            })
            .catch((err) => setError(err instanceof Error ? err : new Error(String(err))))
    }, [sessionId])

    useEffect(() => {
        refresh()
    }, [refresh])

    const handleAdvance = () => {
        if (!ctx || !sessionId || advancing) return
        setAdvancing(true)
        advanceSession(sessionId, ctx.currentStepNo)
            .then(() => {
                setAdvancing(false)
                refresh()
            })
            .catch((err) => {
                setError(err instanceof Error ? err : new Error(String(err)))
                setAdvancing(false)
            })
    }

    const handleDiagnose = () => {
        if (!ctx || !sessionId) return
        navigate(buildDiagnosisQuery(sessionId, ctx.labCode))
    }

    if (error) return <div className="page-shell"><ErrorState message={error.message} onRetry={refresh} /></div>
    if (!ctx) return <div className="page-shell"><LoadingState label="加载会话状态..." /></div>

    const badgeClass = STATE_BADGE_CLASS[ctx.stateLabel] || 'state-badge--abandoned'
    const stateText = STATE_LABEL[ctx.stateLabel] || ctx.stateLabel
    const progressPct = ctx.totalSteps > 0 ? Math.round((ctx.completedSteps.length / ctx.totalSteps) * 100) : 0
    const canAdvance = ctx.stateLabel === 'IN_PROGRESS' && !ctx.readOnly

    return (
        <div className="page-shell">
            <div className="page-header">
                <div>
                    <h1>会话执行驾驶舱</h1>
                    <div className="page-header-subtitle">{ctx.objective}</div>
                </div>
            </div>

            <div className="session-status-bar">
                <span className={`state-badge ${badgeClass}`}>{stateText}</span>
                <div className="progress-track">
                    <div className="progress-fill" style={{ width: `${progressPct}%` }} />
                </div>
                <span className="progress-label">{ctx.completedSteps.length}/{ctx.totalSteps}</span>
            </div>

            {ctx.overdueFlag && (
                <div className="alert-bar alert-bar--warning">⚠ 此会话已超时，请尽快处理</div>
            )}
            {ctx.blockedFlag && (
                <div className="alert-bar alert-bar--danger">⛔ 此会话被阻塞，请解除阻塞后继续</div>
            )}

            <div className="split-layout">
                <div>
                    <div className="panel-card">
                        <div className="panel-card-header">
                            <div className="panel-title">📝 当前步骤</div>
                        </div>
                        <div className="step-item-instruction">
                            步骤 {ctx.currentStepNo} / {ctx.totalSteps}
                        </div>
                        <div className="step-item-criteria">
                            已完成: {ctx.completedSteps.join(', ') || '无'}
                        </div>
                        <div className="session-actions mt-1">
                            <button
                                className={`btn btn-primary${advancing ? ' is-loading' : ''}`}
                                onClick={handleAdvance}
                                disabled={!canAdvance || advancing}
                            >
                                {advancing ? '处理中...' : '完成当前步骤'}
                            </button>
                            <button className="btn btn-secondary" onClick={handleDiagnose}>
                                携带当前实验状态去诊断
                            </button>
                        </div>
                    </div>
                </div>

                <div>
                    <div className="panel-card">
                        <div className="panel-card-header">
                            <div className="panel-title">📜 执行时间线</div>
                        </div>
                        {timeline.length === 0 ? (
                            <div className="step-item-criteria">暂无执行记录</div>
                        ) : (
                            <div className="exec-timeline">
                                {timeline.map((t) => (
                                    <div key={t.recordId} className="exec-timeline-item">
                                        <div>
                                            <div className="exec-timeline-time">
                                                {formatDateTime(t.occurredAt)}
                                            </div>
                                            <div className="exec-timeline-summary">
                                                <span className="exec-timeline-type">[{t.eventType}]</span>{' '}
                                                {t.summary}
                                            </div>
                                        </div>
                                    </div>
                                ))}
                            </div>
                        )}
                    </div>
                </div>
            </div>
        </div>
    )
}

export default SessionDetail