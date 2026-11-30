import { expect, test } from '@playwright/test'
import { buildDiagnosisQuery, completenessLabel, mapCapabilityStatus } from '../src/lib/contextPresentation'

test('能力状态文案映射', () => {
    expect(mapCapabilityStatus('HUAWEI_MAAS_ONLINE')).toBe('华为云 MaaS 在线')
    expect(mapCapabilityStatus('LOCAL_FALLBACK_READY')).toBe('本地兜底就绪（未配置 MaaS）')
    expect(mapCapabilityStatus('UNKNOWN_STATE')).toBe('能力状态未知')
    expect(mapCapabilityStatus(undefined)).toBe('能力状态未知')
    expect(mapCapabilityStatus(null)).toBe('能力状态未知')
})

test('完整度展示状态映射', () => {
    expect(completenessLabel('FULL')).toBe('完整实验状态已装载')
    expect(completenessLabel('PARTIAL')).toBe('部分实验状态已装载')
    expect(completenessLabel('NONE')).toBe('未使用实验状态')
    expect(completenessLabel(undefined)).toBe('未使用实验状态')
})

test('跳转诊断 URL 携带 sessionId 与 labCode', () => {
    expect(buildDiagnosisQuery('s-1', 'LAB-1')).toBe('/diagnosis?sessionId=s-1&labCode=LAB-1')
})

test('labCode 缺失时仅携带 sessionId', () => {
    expect(buildDiagnosisQuery('s-2')).toBe('/diagnosis?sessionId=s-2')
    expect(buildDiagnosisQuery('s-2', null)).toBe('/diagnosis?sessionId=s-2')
})