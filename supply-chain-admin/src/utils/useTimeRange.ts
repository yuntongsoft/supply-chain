import { ref, computed } from 'vue'
import { ElMessage } from 'element-plus'
import { reportApi } from '@/api'
import { formatDate } from './date'
import { saveBlobAsFile, exportFileDate } from './download'

export function useTimeRange(defaultRange = 'month') {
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
      const d = new Date(now)
      d.setDate(d.getDate() - 7)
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
      callback?.()
    }
  }

  const handleExport = async (reportType: string) => {
    if (exportLoading.value) return
    if (timeRange.value === 'custom' && dateRange.value.length !== 2) {
      ElMessage.warning('请选择日期范围')
      return
    }
    exportLoading.value = true
    try {
      const response = await reportApi.exportReport({ reportType, ...currentDateRange.value })
      saveBlobAsFile(response, `${reportType}_${exportFileDate()}.xlsx`)
    } catch {
      ElMessage.error('导出失败，请稍后重试')
    } finally {
      exportLoading.value = false
    }
  }

  return { timeRange, dateRange, exportLoading, currentDateRange, handleTimeRangeChange, handleExport }
}
