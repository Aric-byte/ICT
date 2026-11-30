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

function SessionDetail() {
    const { sessionId } = useParams<{ sessionId: string }>()
    const navigate = useNavigate()
    const [ctx, setCtx] = useState<ContextView | null>(null)
    const [timeline, setTimeline] = useState<TimelineItem[]>([])
    const [error, setError] = useState('')

    const refresh = useCallback(() => {
        if (!sessionId) return
        Promise.all([getSessionContext(sessionId), getTimeline(sessionId)])
            .then(([c, t]) => {
                setCtx(c)
                setTimeline(t)
            })
            .catch((err) => setError(err.message))
    }, [sessionId])

    useEffect(() => {
        refresh()
    }, [refresh])

    const handleAdvance = () => {
        if (!ctx || !sessionId) return
        advanceSession(sessionId, ctx.currentStepNo)
            .then(() => refresh())
            .catch((err) => setError(err.message))
    }

    const handleDiagnose = () => {
        if (!ctx || !sessionId) return
        navigate(buildDiagnosisQuery(sessionId, ctx.labCode))
    }

    if (error) return <div style={{ padding: '2rem', color: 'red' }}>错误: {error}</div>
    if (!ctx) return <div style={{ padding: '2rem' }}>加载中...</div>

    return (
        <div style={{ padding: '2rem' }}>
            <h1>会话状态</h1>
            <p>
                状态: <b>{ctx.stateLabel}</b> | 当前步骤: {ctx.currentStepNo}/{ctx.totalSteps}
            </p>
            <p>已完成步骤: {ctx.completedSteps.join(', ') || '无'}</p>
            <p>实验目标: {ctx.objective}</p>
            <button onClick={handleAdvance} disabled={ctx.stateLabel !== 'IN_PROGRESS'}>
                完成当前步骤
            </button>
            <button onClick={handleDiagnose} style={{ marginLeft: '0.75rem' }}>
                携带当前实验状态去诊断
            </button>
            <h3>时间线</h3>
            <ul>
                {timeline.map((t) => (
                    <li key={t.recordId}>
                        {t.occurredAt} - [{t.eventType}] {t.summary}
                    </li>
                ))}
            </ul>
        </div>
    )
}

export default SessionDetail