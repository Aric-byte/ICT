import request from './request'
import type { ApiResponse, LabDetail, PagedLab, EligibilityView } from '../types/api'

export type {
    LabSummary,
    StepView,
    PreconditionView,
    LabDetail,
    PagedLab,
    EligibilityView,
} from '../types/api'

export function listLabs(params?: {
    techStack?: string
    difficulty?: string
    keyword?: string
    page?: number
    size?: number
}) {
    return request
        .get<ApiResponse<PagedLab>>('/api/v1/labs', { params })
        .then((r) => r.data.data)
}

export function getLabDetail(labCode: string) {
    return request.get<ApiResponse<LabDetail>>(`/api/v1/labs/${labCode}`).then((r) => r.data.data)
}

export function checkEligibility(labCode: string) {
    return request
        .get<ApiResponse<EligibilityView>>(`/api/v1/labs/${labCode}/start-eligibility`)
        .then((r) => r.data.data)
}