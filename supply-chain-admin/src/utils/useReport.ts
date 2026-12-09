import { ref, computed } from 'vue'
import { ElMessage } from 'element-plus'
import { reportApi } from '@/api'
import { formatDate } from './date'
import { saveBlobAsFile, exportFileDate } from './download'

/**
 * 报表页面共享的时间范围筛选逻辑
 */
export function useReportTimeRange(defaultRange = 'month') {
  const timeRange = ref(defaultRange)
  const dateRange = ref<Date[]>([])
  const exportLoading = ref(false)

  const currentDateRange = computed(() => {
    const now = new Date()
    if (timeRange.value === 'custom' && dateRange.value.length === 2) {
      return {
        startDate: formatDate(dateRange.value[0]),
        endDate: formatDate(dateRange.value[1]),
      }
    }
    const params: { startDate: string; endDate: string } = {
      startDate: '',
      endDate: formatDate(now),
    }
    if (timeRange.value === 'week') {
      // 「近 7 天」含今天，起点因此是六天前；退七天会变成 8 个自然日，与看板上回显的区间对不上
      const d = new Date(now)
      d.setDate(d.getDate() - 6)
      params.startDate = formatDate(d)
    } else if (timeRange.value === 'month') {
      params.startDate = formatDate(new Date(now.getFullYear(), now.getMonth(), 1))
    } else if (timeRange.value === 'quarter') {
      const qStart = new Date(now.getFullYear(), Math.floor(now.getMonth() / 3) * 3, 1)
      params.startDate = formatDate(qStart)
    } else if (timeRange.value === 'year') {
      params.startDate = `${now.getFullYear()}-01-01`
    }
    return params
  })

  const handleTimeRangeChange = (callback?: () => void) => {
    if (timeRange.value !== 'custom') {
      dateRange.value = []
    }
    callback?.()
  }

  /**
   * 自定义区间未选完时统一拦截。
   * 否则查询会静默退化为「无起点 ~ 今天」，与导出处的拦截行为不一致，报表口径不可信。
   */
  const ensureDateRange = (): boolean => {
    if (timeRange.value === 'custom' && dateRange.value.length !== 2) {
      ElMessage.warning('请选择完整的日期范围')
      return false
    }
    return true
  }

  const handleExport = async (reportType: string) => {
    if (exportLoading.value) return
    if (!ensureDateRange()) {
      return
    }
    exportLoading.value = true
    try {
      const params = { reportType, ...currentDateRange.value }
      const response = await reportApi.exportReport(params)
      // 检测错误响应（服务端返回 JSON 错误信息时被当作 blob 接收）
      saveBlobAsFile(response, `报表_${reportType}_${exportFileDate()}.xlsx`)
    } catch {
      ElMessage.error('导出报表失败，请稍后重试')
    } finally {
      exportLoading.value = false
    }
  }

  /** 格式化金额（万元/元） */
  const formatMoney = (val: number | string): string => {
    const n = Number(val)
    if (isNaN(n)) return '0'
    if (n >= 100000000) return (n / 100000000).toFixed(2) + '亿'
    if (n >= 10000) return (n / 10000).toFixed(1) + 'w'
    return n.toLocaleString(undefined, { minimumFractionDigits: 2 })
  }

  return {
    timeRange,
    dateRange,
    exportLoading,
    currentDateRange,
    ensureDateRange,
    handleTimeRangeChange,
    handleExport,
    formatMoney,
  }
}
