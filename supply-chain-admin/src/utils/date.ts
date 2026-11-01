/**
 * 日期格式化工具函数
 * 
 * 不要用 Date.toISOString() 格式化日期：它按 UTC 输出，在中国（UTC+8）选择 2026-06-27
 * 会变成 2026-06-26T16:00:00.000Z。日期统一走 formatDate() 或 extractDateRange()
 */

/**
 * 将 Date 对象格式化为 YYYY-MM-DD 格式的字符串（使用本地时间，避免时区问题）
 * @param date - Date 对象或日期字符串
 * @returns 格式化后的日期字符串，如 "2026-06-27"
 */
export function formatDate(date: Date | string | null | undefined): string {
  if (!date) return ''
  
  const d = typeof date === 'string' ? new Date(date) : date
  
  const year = d.getFullYear()
  const month = String(d.getMonth() + 1).padStart(2, '0')
  const day = String(d.getDate()).padStart(2, '0')
  
  return `${year}-${month}-${day}`
}

/**
 * 将 Date 对象格式化为 YYYY-MM-DD HH:mm:ss 格式的字符串（使用本地时间）
 * @param date - Date 对象或日期字符串
 * @returns 格式化后的日期时间字符串，如 "2026-06-27 14:30:00"
 */
export function formatDateTime(date: Date | string | null | undefined): string {
  if (!date) return ''
  
  const d = typeof date === 'string' ? new Date(date) : date
  
  const year = d.getFullYear()
  const month = String(d.getMonth() + 1).padStart(2, '0')
  const day = String(d.getDate()).padStart(2, '0')
  const hours = String(d.getHours()).padStart(2, '0')
  const minutes = String(d.getMinutes()).padStart(2, '0')
  const seconds = String(d.getSeconds()).padStart(2, '0')
  
  return `${year}-${month}-${day} ${hours}:${minutes}:${seconds}`
}

/**
 * 将 Date 对象格式化为 YYYY-MM-DD HH:mm 格式（精确到分钟，使用本地时间）。
 * 用于列表与详情中的业务时间列，避免秒级数字造成视觉噪音。
 * @param date - Date 对象或日期字符串
 * @returns 格式化后的日期时间字符串，如 "2026-06-27 14:30"
 */
export function formatDateTimeMinute(date: Date | string | null | undefined): string {
  const full = formatDateTime(date)
  return full ? full.substring(0, 16) : ''
}

/**
 * 从日期范围数组中提取开始和结束日期
 * @param range - 日期范围数组 [startDate, endDate]
 * @returns 包含 startDate 和 endDate 的对象，如果范围无效则返回 null
 */
export function extractDateRange(range: Date[] | null | undefined): { startDate: string; endDate: string } | null {
  if (!range || range.length !== 2) {
    return null
  }
  
  return {
    startDate: formatDate(range[0]),
    endDate: formatDate(range[1])
  }
}
