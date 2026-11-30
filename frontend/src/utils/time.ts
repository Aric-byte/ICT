export const SHANGHAI_TZ = 'Asia/Shanghai'

const datetimeFormatter = new Intl.DateTimeFormat('zh-CN', {
    timeZone: SHANGHAI_TZ,
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
    second: '2-digit',
    hour12: false,
})

const dateFormatter = new Intl.DateTimeFormat('zh-CN', {
    timeZone: SHANGHAI_TZ,
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
})

const timeFormatter = new Intl.DateTimeFormat('zh-CN', {
    timeZone: SHANGHAI_TZ,
    hour: '2-digit',
    minute: '2-digit',
    hour12: false,
})

export function formatDateTime(input: string | Date | null | undefined): string {
    if (!input) return '-'
    const d = typeof input === 'string' ? new Date(input) : input
    if (Number.isNaN(d.getTime())) return '-'
    return datetimeFormatter.format(d)
}

export function formatDate(input: string | Date | null | undefined): string {
    if (!input) return '-'
    const d = typeof input === 'string' ? new Date(input) : input
    if (Number.isNaN(d.getTime())) return '-'
    return dateFormatter.format(d)
}

export function formatTime(input: string | Date | null | undefined): string {
    if (!input) return '-'
    const d = typeof input === 'string' ? new Date(input) : input
    if (Number.isNaN(d.getTime())) return '-'
    return timeFormatter.format(d)
}

export function formatRelative(input: string | Date | null | undefined): string {
    if (!input) return '-'
    const d = typeof input === 'string' ? new Date(input) : input
    if (Number.isNaN(d.getTime())) return '-'
    const diffMs = Date.now() - d.getTime()
    const sec = Math.floor(diffMs / 1000)
    if (sec < 0) return formatDateTime(d)
    if (sec < 60) return `${sec} 秒前`
    const min = Math.floor(sec / 60)
    if (min < 60) return `${min} 分钟前`
    const hour = Math.floor(min / 60)
    if (hour < 24) return `${hour} 小时前`
    const day = Math.floor(hour / 24)
    if (day < 30) return `${day} 天前`
    return formatDate(d)
}