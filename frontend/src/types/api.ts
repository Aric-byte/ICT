export interface ApiResponse<T = unknown> {
    code: number
    message: string
    data: T
    traceId?: string
}
export interface CitationView {
    sourceType: string
    sourceRef: string
    title: string
    excerpt: string
}

export interface CauseView {
    text: string
    confidence: string
    citations: CitationView[]
}

export interface NextStepView {
    action: string
    expectedObservation: string
    riskLevel: string
    citations: CitationView[]
}

export interface SessionContextSummaryView {
    sessionId: string
    experimentName: string | null
    currentStepNo: number | null
    totalSteps: number | null
    completedSteps: number | null
    stateLabel: string | null
    envItemCount: number
    recentRecordCount: number
    contextCompleteness: string
    unavailableReason: string | null
}

export interface AnswerView {
    questionId: string
    generationStatus: string
    restate: string
    explanation: string
    causes: CauseView[]
    nextStep: NextStepView
    citations: CitationView[]
    confidence: string
    confidenceReason: string
    evidenceGaps: string[]
    safetyNotice: string
    techStack: string
    contextCompleteness: string
    sessionContext?: SessionContextSummaryView | null
}

export interface LabSummary {
    labCode: string
    name: string
    techStack: string
    difficulty: string
    objective: string
    status: string
    effectiveVersionNo: number | null
    tags: string[]
}

export interface StepView {
    stepNo: number
    title: string
    instruction: string
    completionCriteria: string
    hint: string
}

export interface PreconditionView {
    sortNo: number
    type: string
    level: string
    description: string
}

export interface LabDetail {
    labId: number
    labCode: string
    name: string
    techStack: string
    difficulty: string
    objective: string
    estimatedMinutes: number | null
    tags: string[]
    versionNo: number
    steps: StepView[]
    preconditions: PreconditionView[]
}

export interface PagedLab {
    items: LabSummary[]
    total: number
    page: number
    size: number
}

export interface EligibilityView {
    labCode: string
    versionNo: number
    canStart: boolean
    blockReasons: string[]
    preconditions: PreconditionView[]
}

export interface SessionView {
    sessionId: string
    labId: number
    versionNo: number
    status: string
    stateLabel: string
    currentStepNo: number
    totalSteps: number
    blockedFlag: boolean
    startedAt: string
    lastActiveAt: string
    overdueFlag: boolean
    duplicated: boolean
}

export interface TimelineItem {
    recordId: string
    eventType: string
    occurredAt: string
    summary: string
    stepNo: number | null
    result: string
}

export interface ContextView {
    sessionId: string
    labId: number
    versionNo: number
    objective: string
    currentStepNo: number
    totalSteps: number
    completedSteps: number[]
    recentRecords: TimelineItem[]
    stateLabel: string
    blockedFlag: boolean
    overdueFlag: boolean
    readOnly: boolean
    labCode?: string | null
    experimentName?: string | null
}