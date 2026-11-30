export function mapCapabilityStatus(status: string | undefined | null): string {
    if (!status) {
        return '能力状态未知'
    }
    if (status === 'HUAWEI_MAAS_ONLINE') {
        return '华为云 MaaS 在线'
    }
    if (status === 'LOCAL_FALLBACK_READY') {
        return '本地兜底就绪（未配置 MaaS）'
    }
    return '能力状态未知'
}

export function completenessLabel(completeness: string | undefined | null): string {
    switch (completeness) {
        case 'FULL':
            return '完整实验状态已装载'
        case 'PARTIAL':
            return '部分实验状态已装载'
        case 'NONE':
            return '未使用实验状态'
        default:
            return '未使用实验状态'
    }
}

export function buildDiagnosisQuery(sessionId: string, labCode?: string | null): string {
    const params = new URLSearchParams()
    params.set('sessionId', sessionId)
    if (labCode) {
        params.set('labCode', labCode)
    }
    return `/diagnosis?${params.toString()}`
}