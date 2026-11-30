import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { listLabs, type LabSummary } from '../api/lab'
import { Stateful } from '../components/Stateful'

const TECH_CLASS: Record<string, string> = {
    JAVA: 'tech-badge--java',
    SPRING: 'tech-badge--spring',
    MYBATIS: 'tech-badge--mybatis',
    OPENGAUSS: 'tech-badge--opengauss',
    MYSQL: 'tech-badge--mysql',
}

const DIFF_STARS: Record<string, string> = {
    EASY: '★',
    MEDIUM: '★★',
    HARD: '★★★',
}

function LabList() {
    const [labs, setLabs] = useState<LabSummary[]>([])
    const [loading, setLoading] = useState(true)
    const [error, setError] = useState<Error | null>(null)

    useEffect(() => {
        listLabs()
            .then((data) => setLabs(data.items))
            .catch((e) => setError(e instanceof Error ? e : new Error(String(e))))
            .finally(() => setLoading(false))
    }, [])

    return (
        <div className="page-shell">
            <div className="page-header">
                <div>
                    <h1>实验任务与题库</h1>
                    <div className="page-header-subtitle">选择实验，开始 Java 诊断与状态感知核验</div>
                </div>
            </div>

            <Stateful
                loading={loading}
                error={error}
                empty={labs.length === 0}
                emptyTitle="暂无已发布实验"
                emptyDescription="请先运行 dev Seeder 或创建实验"
                emptyIcon="📚"
                skeletonLines={6}
            >
                <div className="grid-cards">
                    {labs.map((lab) => {
                        const unpublished = lab.effectiveVersionNo === null
                        const cardClass = `lab-card${unpublished ? ' is-disabled' : ''}`
                        const techClass = TECH_CLASS[lab.techStack] || 'tech-badge--mysql'
                        const stars = DIFF_STARS[lab.difficulty] || ''
                        return (
                            <Link key={lab.labCode} to={`/labs/${lab.labCode}`} className={cardClass}>
                                <div className="lab-card-title">{lab.name}</div>
                                <div className="lab-card-objective">{lab.objective}</div>
                                <div className="lab-card-meta">
                                    <span className={`tech-badge ${techClass}`}>{lab.techStack}</span>
                                    {stars && <span className="difficulty-stars">{stars}</span>}
                                    {unpublished ? (
                                        <span className="unpublished-tag">未发布</span>
                                    ) : (
                                        <span className="version-tag">v{lab.effectiveVersionNo}</span>
                                    )}
                                </div>
                                {lab.tags.length > 0 && (
                                    <div className="lab-tags">
                                        {lab.tags.map((tag) => (
                                            <span key={tag} className="lab-tag">{tag}</span>
                                        ))}
                                    </div>
                                )}
                            </Link>
                        )
                    })}
                </div>
            </Stateful>
        </div>
    )
}

export default LabList