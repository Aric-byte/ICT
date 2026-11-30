import { useEffect, useState } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { checkEligibility, getLabDetail, type LabDetail as LabDetailType, type EligibilityView } from '../api/lab'
import { startSession } from '../api/session'
import { LoadingState, ErrorState } from '../components/Stateful'

function LabDetail() {
    const { labCode } = useParams<{ labCode: string }>()
    const navigate = useNavigate()
    const [lab, setLab] = useState<LabDetailType | null>(null)
    const [eligibility, setEligibility] = useState<EligibilityView | null>(null)
    const [starting, setStarting] = useState(false)
    const [error, setError] = useState<Error | null>(null)

    useEffect(() => {
        if (!labCode) return
        Promise.all([getLabDetail(labCode), checkEligibility(labCode)])
            .then(([d, e]) => {
                setLab(d)
                setEligibility(e)
            })
            .catch((err) => setError(err instanceof Error ? err : new Error(String(err))))
    }, [labCode])

    const handleStart = () => {
        if (!lab || starting) return
        setStarting(true)
        startSession(lab.labId, lab.versionNo)
            .then((s) => navigate(`/sessions/${s.sessionId}`))
            .catch((err) => {
                setError(err instanceof Error ? err : new Error(String(err)))
                setStarting(false)
            })
    }

    if (error) return <div className="page-shell"><ErrorState message={error.message} /></div>
    if (!lab || !eligibility) return <div className="page-shell"><LoadingState label="加载实验详情..." /></div>

    const canStart = eligibility.canStart
    const blockReasons = eligibility.blockReasons

    return (
        <div className="page-shell">
            <div className="page-header">
                <div>
                    <h1>{lab.name}</h1>
                    <div className="page-header-subtitle">{lab.objective}</div>
                </div>
            </div>

            <div className="split-layout">
                <div>
                    <div className="panel-card mb-2">
                        <div className="panel-card-header">
                            <div className="panel-title">📋 实验信息</div>
                        </div>
                        <div className="lab-card-meta">
                            <span className="tech-badge tech-badge--java">{lab.techStack}</span>
                            <span className="version-tag">难度: {lab.difficulty}</span>
                            <span className="version-tag">v{lab.versionNo}</span>
                            {lab.estimatedMinutes && (
                                <span className="version-tag">预计 {lab.estimatedMinutes} 分钟</span>
                            )}
                        </div>
                        {lab.tags.length > 0 && (
                            <div className="lab-tags mt-1">
                                {lab.tags.map((tag) => (
                                    <span key={tag} className="lab-tag">{tag}</span>
                                ))}
                            </div>
                        )}
                    </div>

                    <h3 className="section-heading">
                        实验步骤
                    </h3>
                    <div className="step-timeline">
                        {lab.steps.map((s) => (
                            <div key={s.stepNo} className="step-item" data-step={s.stepNo}>
                                <div className="step-item-body">
                                    <div className="step-item-title">{s.title}</div>
                                    <div className="step-item-instruction">{s.instruction}</div>
                                    <div className="step-item-criteria">完成标准: {s.completionCriteria}</div>
                                    {s.hint && <div className="step-hint">💡 {s.hint}</div>}
                                </div>
                            </div>
                        ))}
                    </div>
                </div>

                <div className="eligibility-panel">
                    <div className="eligibility-panel-title">前置条件核验</div>
                    <ul className="precondition-list">
                        {lab.preconditions.map((p) => (
                            <li key={p.sortNo} className="precondition-item">
                                <span className="precondition-icon">○</span>
                                <span>[{p.level}] {p.description}</span>
                            </li>
                        ))}
                    </ul>
                    {blockReasons.length > 0 && (
                        <div className="eligibility-block-reasons">
                            {blockReasons.map((r, i) => (
                                <div key={i}>✕ {r}</div>
                            ))}
                        </div>
                    )}
                    <button
                        className="btn btn-primary btn-lg"
                        onClick={handleStart}
                        disabled={!canStart || starting}
                    >
                        {starting ? '正在开始...' : '🚀 开始实验'}
                    </button>
                </div>
            </div>
        </div>
    )
}

export default LabDetail