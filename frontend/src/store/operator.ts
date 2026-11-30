import { create } from 'zustand'

const OPERATOR_ID_KEY = 'operatorId'
const OPERATOR_ROLE_KEY = 'operatorRole'

export type OperatorRole = 'STUDENT' | 'TEACHER'

export interface OperatorState {
    operatorId: string
    role: OperatorRole
    setOperator: (id: string, role: OperatorRole) => void
}

function readOperatorId(): string {
    if (typeof localStorage === 'undefined') return 'student-1'
    return localStorage.getItem(OPERATOR_ID_KEY) || 'student-1'
}

function readOperatorRole(): OperatorRole {
    if (typeof localStorage === 'undefined') return 'STUDENT'
    const v = localStorage.getItem(OPERATOR_ROLE_KEY)
    return v === 'TEACHER' ? 'TEACHER' : 'STUDENT'
}

export const useOperatorStore = create<OperatorState>((set) => ({
    operatorId: readOperatorId(),
    role: readOperatorRole(),
    setOperator: (id, role) => {
        if (typeof localStorage !== 'undefined') {
            localStorage.setItem(OPERATOR_ID_KEY, id)
            localStorage.setItem(OPERATOR_ROLE_KEY, role)
        }
        set({ operatorId: id, role })
    },
}))