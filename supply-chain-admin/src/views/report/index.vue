<template>
  <div class="report">
    <PageHeader title="数据报表" description="多维度供应链业务分析报表，支持导出与可视化展示" />

    <!-- 时间切换：周报按自然周取数，区间由周报面板自己选，不跟着这里的相对区间走 -->
    <FilterBar>
      <el-radio-group v-if="activeTab !== 'weekly'" v-model="timeRange" @change="handleTimeRangeChange">
        <el-radio-button value="week">本周</el-radio-button>
        <el-radio-button value="month">本月</el-radio-button>
        <el-radio-button value="quarter">本季度</el-radio-button>
        <el-radio-button value="year">本年</el-radio-button>
        <el-radio-button value="custom">自定义</el-radio-button>
      </el-radio-group>
      <el-date-picker
        v-if="activeTab !== 'weekly' && timeRange === 'custom'"
        v-model="dateRange"
        type="daterange"
        range-separator="至"
        start-placeholder="开始日期"
        end-placeholder="结束日期"
        @change="fetchCurrentTabData"
        style="width: 260px"
      />
      <template #extra>
        <el-button v-if="activeTab !== 'weekly'" v-permission="'report:export'" type="primary" plain :loading="exportLoading" @click="handleExport">导出当前报表</el-button>
      </template>
    </FilterBar>

    <!-- 标签页 -->
    <ContentCard>
      <ReportAskPanel
        v-if="activeTab !== 'weekly'"
        :start-date="currentDateRange.startDate"
        :end-date="currentDateRange.endDate"
      />
      <el-tabs v-model="activeTab" @tab-change="handleTabChange">
        <!-- 门店报表 -->
        <el-tab-pane label="门店多维分析" name="store">
          <el-row :gutter="20" style="margin-bottom:24px">
            <el-col :span="6" v-for="s in storeStats" :key="s.label">
              <StatCard
                :label="s.label"
                :value="s.value"
                :color="s.color"
                :icon="s.icon"
              />
            </el-col>
          </el-row>
          <div class="table-section">
            <div class="section-title">门店采购排行</div>
            <el-table :data="storeTable" border stripe highlight-current-row>
              <el-table-column type="index" label="排名" width="80" align="center">
                <template #default="{ $index }">
                  <el-tag :type="$index < 3 ? 'danger' : 'info'" effect="dark" round size="small">{{ $index + 1 }}</el-tag>
                </template>
              </el-table-column>
              <el-table-column prop="name" label="门店名称" min-width="160" />
              <el-table-column prop="requestCount" label="要货数量" width="120" align="center" />
              <el-table-column prop="amount" label="采购金额(元)" width="160" align="right">
                <template #default="{ row }">{{ row.amount.toLocaleString(undefined, { minimumFractionDigits: 2 }) }}</template>
              </el-table-column>
              <el-table-column prop="orderCount" label="订单总数" width="120" align="center" />
            </el-table>
          </div>
          <div class="chart-section">
            <div class="section-title">采购金额分布趋势</div>
            <div ref="storeChartRef" style="height:350px"></div>
          </div>
        </el-tab-pane>

        <!-- 采购报表 -->
        <el-tab-pane label="采购品类分析" name="purchase">
          <el-row :gutter="20" style="margin-bottom:24px">
            <el-col :span="6" v-for="s in purchaseStats" :key="s.label">
              <StatCard
                :label="s.label"
                :value="s.value"
                :color="s.color"
                :icon="s.icon"
              />
            </el-col>
          </el-row>
          <div class="table-section">
            <div class="section-title">品类采购统计</div>
            <el-table :data="purchaseTable" border stripe highlight-current-row>
              <el-table-column prop="category" label="品类名称" min-width="150" />
              <el-table-column prop="amount" label="采购金额(元)" width="180" align="right">
                <template #default="{ row }">{{ row.amount.toLocaleString(undefined, { minimumFractionDigits: 2 }) }}</template>
              </el-table-column>
              <el-table-column prop="orderCount" label="订单数" width="120" align="center" />
              <el-table-column prop="supplierCount" label="供应商数" width="120" align="center" />
            </el-table>
          </div>
          <div class="chart-section">
            <div class="section-title">品类占比分析</div>
            <div ref="purchaseChartRef" style="height:350px"></div>
          </div>
        </el-tab-pane>

        <!-- 供应商报表 -->
        <el-tab-pane label="供应商绩效分析" name="supplier">
          <el-row :gutter="20" style="margin-bottom:24px">
            <el-col :span="6" v-for="s in supplierStats" :key="s.label">
              <StatCard
                :label="s.label"
                :value="s.value"
                :color="s.color"
                :icon="s.icon"
              />
            </el-col>
          </el-row>
          <div class="chart-section">
            <div class="section-title">供应商中标率排行</div>
            <div ref="supplierChartRef" style="height:350px"></div>
          </div>
          <div class="table-section">
            <div class="section-title">供应商履约排行</div>
            <el-table :data="supplierTable" border stripe highlight-current-row>
              <el-table-column type="index" label="排名" width="80" align="center">
                <template #default="{ $index }">
                  <el-tag :type="$index < 3 ? 'success' : 'info'" effect="dark" round size="small">{{ $index + 1 }}</el-tag>
                </template>
              </el-table-column>
              <el-table-column prop="name" label="供应商名称" min-width="200" />
              <el-table-column prop="quoteCount" label="报价次数" width="200" align="center" />
              <el-table-column prop="winCount" label="中标次数" width="200" align="center" />
              <el-table-column prop="winRate" label="中标率" width="200" align="center">
                <template #default="{ row }">
                  <div class="rate-cell">
<!--                    <span class="rate-value">{{ row.winRate }}%</span>-->
                    <el-progress :percentage="row.winRate" :stroke-width="8" />
                  </div>
                </template>
              </el-table-column>
              <el-table-column prop="totalAmount" label="成交总金额(元)" width="200" align="right">
                <template #default="{ row }">¥{{ row.totalAmount.toLocaleString(undefined, { minimumFractionDigits: 2 }) }}</template>
              </el-table-column>
            </el-table>
          </div>
        </el-tab-pane>

        <!-- 运营周报 -->
        <el-tab-pane label="运营周报" name="weekly">
          <WeeklyReportPanel />
        </el-tab-pane>
      </el-tabs>
    </ContentCard>
  </div>
</template>

<script setup lang="ts">
import { ref, shallowRef, onMounted, onUnmounted, nextTick, computed } from 'vue'
import type { Component } from 'vue'
import * as echarts from 'echarts'
import { ElMessage } from 'element-plus'
import { reportApi } from '@/api'
import PageHeader from '@/components/PageHeader.vue'
import ContentCard from '@/components/ContentCard.vue'
import FilterBar from '@/components/FilterBar.vue'
import StatCard from '@/components/StatCard.vue'
import ReportAskPanel from '@/components/ReportAskPanel.vue'
import WeeklyReportPanel from './components/WeeklyReportPanel.vue'
import { 
  Shop, 
  ShoppingCart, 
  UserFilled, 
  TrendCharts,
  Money,
  DataAnalysis,
  Box
} from '@element-plus/icons-vue'
import { useDict } from '@/utils/dict'
import { formatDate } from '@/utils/date'
import { escapeHtml } from '@/utils/html'

const { getDictLabel } = useDict()
const timeRange = ref('month')
const dateRange = ref<Date[]>([])
const activeTab = ref('store')
const loading = ref(false)
const exportLoading = ref(false)
const storeChartRef = ref<HTMLDivElement>()
const purchaseChartRef = ref<HTMLDivElement>()
const supplierChartRef = ref<HTMLDivElement>()
let storeChart: echarts.ECharts | null = null
let purchaseChart: echarts.ECharts | null = null
let supplierChart: echarts.ECharts | null = null

/** 统计卡片 */
interface StatItem {
  label: string
  value: string | number
  color: string
  icon: Component
}

/** 门店采购排行行 */
interface StoreReportRow {
  name: string
  requestCount: number
  amount: number
  orderCount: number
}

/** 品类采购统计行 */
interface PurchaseReportRow {
  category: string
  amount: number
  orderCount: number
  supplierCount: number
}

/** 供应商履约排行行 */
interface SupplierReportRow {
  name: string
  quoteCount: number
  winCount: number
  winRate: number
  totalAmount: number
}

interface StoreStatsData {
  activeStoreCount?: number
  totalRequestCount?: number
  totalAmount?: number
  fulfillmentRate?: number
}

interface PurchaseStatsData {
  totalAmount?: number
  totalOrderCount?: number
  categoryCount?: number
  abnormalRate?: number
}

interface SupplierStatsData {
  activeSupplierCount?: number
  newSupplierCount?: number
  avgScore?: number
  onTimeDeliveryRate?: number
}

interface StoreReportResponse {
  stats?: StoreStatsData
  records?: StoreReportRow[]
}

interface PurchaseReportResponse {
  stats?: PurchaseStatsData
  records?: PurchaseReportRow[]
}

interface SupplierReportResponse {
  stats?: SupplierStatsData
  records?: SupplierReportRow[]
}

/** tooltip 入参：axis 触发为数组、item 触发为单个对象，统一取第一个 */
const firstTooltipParam = (params: echarts.TooltipComponentFormatterCallbackParams) =>
  Array.isArray(params) ? params[0] : params

const currentDateRange = computed(() => {
  const now = new Date()
  if (timeRange.value === 'custom' && dateRange.value?.length === 2) {
    return {
      startDate: formatDate(dateRange.value[0]),
      endDate: formatDate(dateRange.value[1])
    }
  }
  const params: { startDate: string; endDate: string } = {
    startDate: '',
    endDate: formatDate(now)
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

const storeStats = shallowRef<StatItem[]>([
  { label: '活跃门店数', value: 0, color: '#006be6', icon: Shop },
  { label: '本月要货总量', value: 0, color: '#3d8ee8', icon: Box },
  { label: '本月采购总额', value: '¥0', color: '#2b6cb0', icon: Money },
  { label: '订单履约率', value: '0%', color: '#6aabef', icon: DataAnalysis },
])

const purchaseStats = shallowRef<StatItem[]>([
  { label: '采购总额', value: '¥0', color: '#006be6', icon: ShoppingCart },
  { label: '订单总数', value: 0, color: '#3d8ee8', icon: TrendCharts },
  { label: '覆盖品类', value: 0, color: '#2b6cb0', icon: Box },
  { label: '异常单率', value: '0%', color: '#e53e3e', icon: DataAnalysis },
])

const supplierStats = shallowRef<StatItem[]>([
  { label: '合作供应商', value: 0, color: '#006be6', icon: UserFilled },
  { label: '本月新增入驻', value: 0, color: '#3d8ee8', icon: Shop },
  { label: '平均评分', value: 0, color: '#065f46', icon: Money },
  { label: '准时交付率', value: '0%', color: '#6aabef', icon: DataAnalysis },
])

const storeTable = ref<StoreReportRow[]>([])
const purchaseTable = ref<PurchaseReportRow[]>([])
const supplierTable = ref<SupplierReportRow[]>([])

const chartColors = ['#006be6', '#3d8ee8', '#6aabef', '#97c8f5', '#6172f3', '#3cc4b1']

const initStoreChart = () => {
  if (storeChartRef.value) {
    storeChart?.dispose()
    storeChart = echarts.init(storeChartRef.value)
    
    const xData = storeTable.value.map(item => item.name?.length > 4 ? item.name.slice(0, 4) + '...' : item.name)
    const yData = storeTable.value.map(item => item.amount)
    
    storeChart.setOption({
      tooltip: { 
        trigger: 'axis',
        formatter: (params: echarts.TooltipComponentFormatterCallbackParams) => {
          const index = firstTooltipParam(params).dataIndex
          const item = storeTable.value[index]
          return `<div style="padding: 8px;">
            <div style="font-weight: 600; margin-bottom: 4px;">${escapeHtml(item.name)}</div>
            <div>采购金额: ¥${item.amount.toLocaleString()}</div>
            <div>要货数量: ${item.requestCount}</div>
            <div>订单数: ${item.orderCount}</div>
          </div>`
        }
      },
      grid: { left: '3%', right: '4%', bottom: '3%', containLabel: true },
      xAxis: { type: 'category', data: xData, axisLabel: { rotate: 15 } },
      yAxis: { 
        type: 'value',
        axisLabel: {
          formatter: (value: number) => {
            if (value >= 10000) {
              return (value / 10000).toFixed(1) + 'w'
            }
            return value.toString()
          }
        }
      },
      series: [{
        name: '采购金额',
        type: 'bar',
        data: yData,
        itemStyle: { 
          color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
            { offset: 0, color: '#006be6' },
            { offset: 1, color: '#6aabef' }
          ]),
          borderRadius: [4, 4, 0, 0]
        },
        barWidth: '40%'
      }]
    })
  }
}

const initPurchaseChart = () => {
  if (purchaseChartRef.value) {
    purchaseChart?.dispose()
    purchaseChart = echarts.init(purchaseChartRef.value)
    
    const chartData = purchaseTable.value.map((item, index: number) => ({
      value: item.amount,
      name: item.category,
      itemStyle: { color: chartColors[index % chartColors.length] }
    }))
    
    purchaseChart.setOption({
      tooltip: { 
        trigger: 'item',
        formatter: (params: echarts.TooltipComponentFormatterCallbackParams) => {
          const param = firstTooltipParam(params)
          const item = purchaseTable.value[param.dataIndex]
          return `<div style="padding: 8px;">
            <div style="font-weight: 600; margin-bottom: 4px;">${escapeHtml(item.category)}</div>
            <div>采购金额: ¥${item.amount.toLocaleString()}</div>
            <div>订单数: ${item.orderCount}</div>
            <div>供应商数: ${item.supplierCount}</div>
            <div>占比: ${param.percent}%</div>
          </div>`
        }
      },
      legend: { 
        orient: 'vertical', 
        left: 'left',
        top: 'center'
      },
      series: [{
        name: '品类占比',
        type: 'pie',
        radius: ['40%', '70%'],
        center: ['60%', '50%'],
        avoidLabelOverlap: false,
        itemStyle: {
          borderRadius: 8,
          borderColor: '#fff',
          borderWidth: 2
        },
        label: {
          show: true,
          formatter: '{b}\n{d}%'
        },
        emphasis: {
          label: {
            show: true,
            fontSize: 16,
            fontWeight: 'bold'
          },
          itemStyle: { shadowBlur: 10, shadowOffsetX: 0, shadowColor: 'rgba(0, 0, 0, 0.5)' }
        },
        labelLine: { show: true },
        data: chartData
      }]
    })
  }
}

const initSupplierChart = () => {
  if (supplierChartRef.value) {
    supplierChart?.dispose()
    supplierChart = echarts.init(supplierChartRef.value)
    
    const sortedData = [...supplierTable.value].sort((a, b) => b.winRate - a.winRate).slice(0, 8)
    const xData = sortedData.map(item => item.name?.length > 6 ? item.name.slice(0, 6) + '...' : item.name)
    const yData = sortedData.map(item => item.winRate)
    
    supplierChart.setOption({
      tooltip: { 
        trigger: 'axis',
        axisPointer: { type: 'shadow' },
        formatter: (params: echarts.TooltipComponentFormatterCallbackParams) => {
          const index = firstTooltipParam(params).dataIndex
          const item = sortedData[index]
          return `<div style="padding: 8px;">
            <div style="font-weight: 600; margin-bottom: 4px;">${escapeHtml(item.name)}</div>
            <div>中标率: ${item.winRate}%</div>
            <div>报价次数: ${item.quoteCount}</div>
            <div>中标次数: ${item.winCount}</div>
            <div>成交金额: ¥${item.totalAmount.toLocaleString()}</div>
          </div>`
        }
      },
      grid: { left: '3%', right: '4%', bottom: '3%', containLabel: true },
      xAxis: { type: 'category', data: xData, axisLabel: { rotate: 20 } },
      yAxis: { 
        type: 'value',
        min: 0,
        max: 100,
        axisLabel: { formatter: '{value}%' }
      },
      series: [{
        name: '中标率',
        type: 'bar',
        data: yData,
        itemStyle: { 
          color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
            { offset: 0, color: '#065f46' },
            { offset: 1, color: '#0d9488' }
          ]),
          borderRadius: [4, 4, 0, 0]
        },
        barWidth: '50%'
      }]
    })
  }
}

const fetchStoreData = async () => {
  const params = { ...currentDateRange.value }
  try {
    const storeRes = await reportApi.getStoreStats(params)
    const storeData = storeRes as StoreReportResponse
    if (storeData) {
      const storeStatsData = storeData.stats || {}
      storeStats.value = [
        { label: '活跃门店数', value: storeStatsData.activeStoreCount || 0, color: '#006be6', icon: Shop },
        { label: '要货总量', value: storeStatsData.totalRequestCount || 0, color: '#3d8ee8', icon: Box },
        { label: '采购总额', value: storeStatsData.totalAmount ? `¥${(storeStatsData.totalAmount / 10000).toFixed(1)}w` : '¥0', color: '#2b6cb0', icon: Money },
        { label: '订单履约率', value: storeStatsData.fulfillmentRate ? `${storeStatsData.fulfillmentRate}%` : '0%', color: '#6aabef', icon: DataAnalysis },
      ]
      storeTable.value = storeData.records || []
    }
  } catch (error) {
    console.error('获取门店报表失败:', error)
    ElMessage.error('获取门店报表数据失败')
  }
  nextTick(() => initStoreChart())
}

const fetchPurchaseData = async () => {
  const params = { ...currentDateRange.value }
  try {
    const purchaseRes = await reportApi.getPurchaseStats(params)
    const purchaseData = purchaseRes as PurchaseReportResponse
    if (purchaseData) {
      const purchaseStatsData = purchaseData.stats || {}
      purchaseStats.value = [
        { label: '采购总额', value: purchaseStatsData.totalAmount ? `¥${(purchaseStatsData.totalAmount / 10000).toFixed(1)}w` : '¥0', color: '#006be6', icon: ShoppingCart },
        { label: '订单总数', value: purchaseStatsData.totalOrderCount || 0, color: '#3d8ee8', icon: TrendCharts },
        { label: '覆盖品类', value: purchaseStatsData.categoryCount || 0, color: '#2b6cb0', icon: Box },
        { label: '异常单率', value: purchaseStatsData.abnormalRate ? `${purchaseStatsData.abnormalRate}%` : '0%', color: '#e53e3e', icon: DataAnalysis },
      ]
      purchaseTable.value = purchaseData.records || []
    }
  } catch (error) {
    console.error('获取采购报表失败:', error)
    ElMessage.error('获取采购报表数据失败')
  }
  nextTick(() => initPurchaseChart())
}

const fetchSupplierData = async () => {
  const params = { ...currentDateRange.value }
  try {
    const supplierRes = await reportApi.getSupplierStats(params)
    const supplierData = supplierRes as SupplierReportResponse
    if (supplierData) {
      const supplierStatsData = supplierData.stats || {}
      supplierStats.value = [
        { label: '合作供应商', value: supplierStatsData.activeSupplierCount || 0, color: '#006be6', icon: UserFilled },
        { label: '新增入驻', value: supplierStatsData.newSupplierCount || 0, color: '#3d8ee8', icon: Shop },
        { label: '平均评分', value: supplierStatsData.avgScore || 0, color: '#065f46', icon: Money },
        { label: '准时交付率', value: supplierStatsData.onTimeDeliveryRate ? `${supplierStatsData.onTimeDeliveryRate}%` : '0%', color: '#6aabef', icon: DataAnalysis },
      ]
      supplierTable.value = supplierData.records || []
    }
  } catch (error) {
    console.error('获取供应商报表失败:', error)
    ElMessage.error('获取供应商报表数据失败')
  }
  nextTick(() => initSupplierChart())
}

const fetchCurrentTabData = () => {
  if (activeTab.value === 'store') fetchStoreData()
  else if (activeTab.value === 'purchase') fetchPurchaseData()
  else if (activeTab.value === 'supplier') fetchSupplierData()
}

const handleTimeRangeChange = () => {
  if (timeRange.value !== 'custom') {
    dateRange.value = []
    fetchCurrentTabData()
  }
}

const handleTabChange = (val: string) => {
  fetchCurrentTabData()
}

const handleExport = async () => {
  if (timeRange.value === 'custom' && dateRange.value?.length !== 2) {
    ElMessage.warning('请选择日期范围')
    return
  }
  
  exportLoading.value = true
  try {
    const params = {
      reportType: activeTab.value,
      ...currentDateRange.value
    }
    
    // 导出接口按 blob 返回（responseType: 'blob'）
    const response = await reportApi.exportReport(params) as Blob
    
    const blob = new Blob([response], { type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet' })
    const url = window.URL.createObjectURL(blob)
    const a = document.createElement('a')
    a.href = url
    a.download = `报表_${activeTab.value}_${formatDate(new Date())}.xlsx`
    document.body.appendChild(a)
    a.click()
    document.body.removeChild(a)
    window.URL.revokeObjectURL(url)
    
    ElMessage.success('报表导出成功')
  } catch (error) {
    console.error('导出报表失败:', error)
    ElMessage.error('导出报表失败，请稍后重试')
  } finally {
    exportLoading.value = false
  }
}

const handleResize = () => {
  storeChart?.resize()
  purchaseChart?.resize()
  supplierChart?.resize()
}

onMounted(() => {
  fetchCurrentTabData()
  window.addEventListener('resize', handleResize)
})

onUnmounted(() => {
  window.removeEventListener('resize', handleResize)
  storeChart?.dispose()
  purchaseChart?.dispose()
  supplierChart?.dispose()
})
</script>

<style scoped lang="scss">
.section-title {
  font-size: 15px;
  font-weight: 600;
  color: #374151;
  margin: 24px 0 16px;
  padding-left: 12px;
  border-left: 4px solid #006be6;
}
.chart-section {
  margin-top: 32px;
  padding-top: 24px;
  border-top: 1px solid #f3f4f6;
}
.table-section {
  margin-top: 32px;
}
.rate-cell {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
  .rate-value {
    font-weight: 600;
    color: #006be6;
    font-size: 14px;
  }
}
</style>
