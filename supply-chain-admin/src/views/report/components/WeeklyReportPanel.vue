<template>
  <div class="weekly">
    <div class="weekly-bar">
      <div class="weekly-nav">
        <el-button size="small" @click="shiftWeek(-7)">前一周</el-button>
        <el-date-picker
          v-model="anchor"
          size="small"
          type="date"
          placeholder="选择周内任意一天"
          value-format="YYYY-MM-DD"
          :disabled-date="afterToday"
          style="width: 170px"
        />
        <el-button size="small" @click="shiftWeek(7)">后一周</el-button>
        <el-button size="small" text bg @click="jumpToThisWeek">本周</el-button>
      </div>
      <el-button
        v-permission="'report:export'"
        size="small"
        type="primary"
        plain
        :loading="exporting"
        @click="download"
      >
        导出周报
      </el-button>
    </div>

    <p v-if="loading" class="weekly-hint">正在按各报表口径汇总本周数字</p>
    <p v-else-if="!report" class="weekly-hint">这一周的数没取到，换个日期再试一次</p>

    <template v-else>
      <div class="weekly-receipt">
        <span class="receipt-item">{{ rangeText }}</span>
        <span class="receipt-item">环比基准 {{ report.prevStart }} 至 {{ report.prevEnd }}</span>
        <span v-if="report.weekClosed === false" class="receipt-item is-open">该周尚未结束，只统计到 {{ report.weekEnd }}</span>
      </div>

      <div class="overview-block">
        <span class="overview-label">本周结论</span>
        <p class="overview-body">{{ report.overview }}</p>
      </div>

      <div v-if="summary" class="summary-block">
        <div class="summary-head">
          <span class="summary-label">模型摘要</span>
          <AiDraftBadge code="weekly_summary" />
          <span v-if="footLine" class="summary-foot">{{ footLine }}</span>
        </div>
        <p class="summary-body">{{ summary }}</p>
      </div>

      <div v-else class="summary-tools">
        <el-button
          v-if="aiVisible"
          size="small"
          type="primary"
          plain
          :loading="summarizing"
          @click="generate"
        >
          {{ summarizing ? '正在起草，通常需要十几秒' : '生成模型摘要' }}
        </el-button>
        <span v-if="summaryError" class="weekly-hint">{{ summaryError }}</span>
        <span v-else-if="!aiVisible" class="weekly-hint">
          下面的数字与上面那句结论都由服务端算出，不经过模型
        </span>
      </div>

      <el-table :data="report.metrics || []" size="small" class="metric-table">
        <el-table-column label="指标" min-width="130">
          <template #default="{ row }">
            <span class="metric-label">{{ row.label }}</span>
            <span v-if="row.band" class="metric-band">{{ row.band }}</span>
          </template>
        </el-table-column>
        <el-table-column label="本期" width="130" align="right">
          <template #default="{ row }">{{ metricText(row.value, row.unit) }}</template>
        </el-table-column>
        <el-table-column label="上期" width="130" align="right">
          <template #default="{ row }">{{ row.previous == null ? '—' : metricText(row.previous, row.unit) }}</template>
        </el-table-column>
        <el-table-column label="环比" width="130" align="right">
          <template #default="{ row }">{{ deltaText(row) }}</template>
        </el-table-column>
        <el-table-column label="口径" min-width="240" prop="basis" />
      </el-table>

      <ul v-if="report.notes?.length" class="weekly-notes">
        <li v-for="note in report.notes" :key="note">{{ note }}</li>
      </ul>
    </template>
  </div>
</template>

<script setup lang="ts">
/**
 * 运营周报：数字全部由服务端调现有报表接口取，本组件只做展示与换算，不重算任何一个指标。
 * 模型摘要只在页面出现、不进导出文件，因此取数与摘要分成两次调用——换周时先看数，
 * 需要那段话时再调用模型，AI 关闸时这一栏整体不出现而周报照常可用。
 */
import { computed, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { reportApi } from '@/api'
import AiDraftBadge from '@/components/AiDraftBadge.vue'
import { useAiEntrances } from '@/utils/useAiEntrances'
import { formatDate, formatDateTimeMinute } from '@/utils/date'
import { formatMoney } from '@/utils/format'
import { exportFileDate, saveBlobAsFile } from '@/utils/download'
import type { WeeklyMetric, WeeklyReport } from '@/types'

const WEEKLY_TASK = 'weekly_summary'

const { visible } = useAiEntrances()
const aiVisible = computed(() => visible(WEEKLY_TASK))

const loading = ref(false)
const exporting = ref(false)
const summarizing = ref(false)
const report = ref<WeeklyReport | null>(null)
const summary = ref('')
const summaryError = ref('')
/** 模型名与生成时间只随摘要接口返回，取数接口不带这两个字段，所以单独存 */
const footLine = ref('')

/** 默认落在上一个整周：本周没过完时本期只有几天，与上一整周的环比没有可比性 */
const anchor = ref(lastWeekAnchor())

let reportSeq = 0

function mondayOf(date: Date): Date {
  const offset = (date.getDay() + 6) % 7
  return new Date(date.getFullYear(), date.getMonth(), date.getDate() - offset)
}

function lastWeekAnchor(): string {
  const date = mondayOf(new Date())
  date.setDate(date.getDate() - 7)
  return formatDate(date)
}

function shiftWeek(days: number) {
  const date = new Date(`${anchor.value}T00:00:00`)
  date.setDate(date.getDate() + days)
  anchor.value = formatDate(date)
}

function jumpToThisWeek() {
  anchor.value = formatDate(mondayOf(new Date()))
}

function afterToday(date: Date) {
  const today = new Date()
  today.setHours(23, 59, 59, 999)
  return date.getTime() > today.getTime()
}

const rangeText = computed(() =>
  report.value ? `${report.value.weekStart} 至 ${report.value.weekEnd}` : ''
)

function metricText(value?: number | null, unit?: string): string {
  if (value == null) return '—'
  if (unit === '元') return formatMoney(value)
  if (unit === '%') return `${value.toFixed(1)}%`
  return `${value} ${unit || ''}`.trim()
}

/** 涨跌只用箭头不用红绿：采购额上升既可能是备货也可能是涨价，配色会把中性变化读成好坏判断 */
function deltaText(row: WeeklyMetric): string {
  if (!row.direction) return '—'
  if (row.deltaPercent == null) {
    return row.direction === 'UP' ? '上期无发生额' : '基本持平'
  }
  if (row.direction === 'FLAT') return '基本持平'
  return `${row.direction === 'UP' ? '↑' : '↓'} ${Math.abs(row.deltaPercent).toFixed(1)}%`
}

async function load() {
  const token = ++reportSeq
  loading.value = true
  summary.value = ''
  summaryError.value = ''
  footLine.value = ''
  try {
    const data = (await reportApi.getWeekly({ weekStart: anchor.value })) as WeeklyReport
    if (token === reportSeq) report.value = data
  } catch {
    if (token === reportSeq) report.value = null
  } finally {
    if (token === reportSeq) loading.value = false
  }
}

/**
 * 摘要按发起时那一周判定是否还有效：换周后取数接口已经重跑，把上一周的摘要落到当前周
 * 会让「本周结论」和下面那段话说的不是同一批数。取数与摘要各自独立，所以不能用同一个
 * 递增号——换周会把摘要的号一起跳过，摘要就永远停在「正在起草」。
 */
async function generate() {
  if (summarizing.value) return
  const week = anchor.value
  summarizing.value = true
  summaryError.value = ''
  try {
    const data = (await reportApi.weeklySummary(week)) as WeeklyReport
    if (anchor.value !== week) return
    if (data?.summary) {
      summary.value = data.summary
      footLine.value = [data.model, data.generatedTime ? formatDateTimeMinute(data.generatedTime) : '']
        .filter(Boolean)
        .join(' · ')
    } else {
      summaryError.value = data?.aiMessage || '这次没有产出摘要，下面的数字不受影响'
    }
  } catch {
    if (anchor.value === week) summaryError.value = '摘要这次没拿到，下面的数字不受影响'
  } finally {
    summarizing.value = false
  }
}

async function download() {
  exporting.value = true
  try {
    const blob = (await reportApi.exportReport({
      reportType: 'weekly',
      startDate: anchor.value,
    })) as Blob
    const name = `运营周报_${report.value?.weekStart || anchor.value}_${exportFileDate()}.xlsx`
    saveBlobAsFile(blob, name)
  } catch {
    ElMessage.error('导出周报失败，请稍后重试')
  } finally {
    exporting.value = false
  }
}

watch(anchor, load)
load()
</script>

<style scoped>
.weekly-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}

.weekly-nav {
  display: flex;
  align-items: center;
  gap: 6px;
}

.weekly-hint {
  margin: 10px 0 0;
  font-size: 12px;
  color: #5c6679;
}

.weekly-receipt {
  display: flex;
  gap: 6px;
  flex-wrap: wrap;
  margin-top: 14px;
}

.receipt-item {
  font-size: 12px;
  color: #5c6679;
  background: #eef1f7;
  border-radius: 4px;
  padding: 1px 7px;
}

.receipt-item.is-open {
  color: #b54708;
  background: #fdf3e3;
}

.overview-block {
  margin-top: 12px;
  padding: 10px 12px;
  background: #f7f9fc;
  border-left: 3px solid #006be6;
}

.overview-label {
  font-size: 12px;
  color: #8a94a6;
}

.overview-body {
  margin: 4px 0 0;
  font-size: 14px;
  line-height: 1.75;
  color: #1b2233;
}

.summary-block {
  margin-top: 12px;
  padding: 10px 12px;
  background: #fbfcff;
  border: 1px solid #e0e4ef;
  border-left: 3px solid #6172f3;
}

.summary-head {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.summary-label {
  font-size: 12px;
  color: #8a94a6;
}

.summary-foot {
  font-size: 12px;
  color: #8a94a6;
}

.summary-body {
  margin: 5px 0 0;
  font-size: 14px;
  line-height: 1.75;
  color: #1b2233;
}

.summary-tools {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  margin-top: 12px;
}

.metric-table {
  margin-top: 16px;
}

.metric-label {
  font-weight: 600;
  color: #1b2233;
}

.metric-band {
  display: block;
  font-size: 12px;
  color: #8a94a6;
}

.weekly-notes {
  margin: 12px 0 0;
  padding-left: 18px;
  font-size: 12px;
  line-height: 1.7;
  color: #8a94a6;
}
</style>
