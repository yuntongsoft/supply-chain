<template>
  <div class="dashboard">
    <!-- 页面头：问候 + 日期 + 待办提示 -->
    <div class="page-head">
      <div class="page-head-main">
        <h2 class="page-title">{{ greeting }}，{{ userStore.username || '管理员' }}</h2>
        <p class="page-desc">
          {{ todayText }}
          <template v-if="pendingList.length"> · 有 {{ pendingList.length }} 项待办需要跟进</template>
        </p>
      </div>
    </div>

    <!-- 部分统计模块查询失败时后端返回 degraded，必须显式提示，避免把降级后的 0 当成真实业务值 -->
    <el-alert
      v-if="degraded"
      type="warning"
      show-icon
      :closable="false"
      class="degraded-alert"
      title="部分统计模块加载失败，下列卡片数值可能不准确"
      description="已降级模块：统计卡片。请检查后端 error.log 后刷新重试。"
    />

    <!-- 采购业务统计卡 -->
    <ContentCard class="stats-card">
      <el-row :gutter="16" class="stats-grid">
        <el-col :xs="12" :sm="8" :md="6" v-for="card in purchaseCards" :key="card.label">
          <StatCard
            :label="card.label"
            :value="card.value"
            :icon="card.icon"
            :color="card.color"
            :footer="card.footer"
            size="small"
          />
        </el-col>
      </el-row>
    </ContentCard>

    <!-- 图表区域 -->
    <el-row :gutter="16" class="chart-row">
      <el-col :span="16">
        <ContentCard title="采购趋势" description="金额与单量的近周期走势">
          <div v-loading="loading" class="chart-body">
            <div v-if="hasTrend" ref="trendChartRef" style="height: 320px"></div>
            <div v-else-if="!loading" class="chart-empty">
              <el-icon :size="30"><TrendCharts /></el-icon>
              <span>暂无采购趋势数据</span>
            </div>
          </div>
        </ContentCard>
      </el-col>
      <el-col :span="8">
        <ContentCard title="品类分布" description="采购金额的品类构成">
          <div v-loading="loading" class="chart-body">
            <div v-if="hasCategory" ref="pieChartRef" style="height: 320px"></div>
            <div v-else-if="!loading" class="chart-empty">
              <el-icon :size="30"><PieChart /></el-icon>
              <span>暂无品类分布数据</span>
            </div>
          </div>
        </ContentCard>
      </el-col>
    </el-row>

    <!-- 待处理表格 -->
    <ContentCard title="待处理事项" description="需要尽快跟进的业务单据">
      <el-table :data="pendingList" stripe style="width: 100%" v-loading="loading" highlight-current-row>
        <el-table-column type="index" label="序号" width="60" align="center" />
        <el-table-column prop="type" label="事项类型" width="120" />
        <el-table-column prop="code" label="单号" width="200" />
        <el-table-column prop="content" label="内容摘要" min-width="200" />
        <el-table-column prop="time" label="时间" width="180" />
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tag :type="row.status === '紧急' ? 'danger' : 'warning'" size="small">
              {{ row.status }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="120">
          <template #default="{ row }">
            <el-button type="primary" link size="small" @click="handleProcess(row)">处理</el-button>
          </template>
        </el-table-column>
      </el-table>
    </ContentCard>
  </div>
</template>

<script setup lang="ts">
/**
 * 运营看板：采购业务统计卡、采购趋势与品类分布图表、待处理事项列表。
 * 数据来自 /dashboard/statistics。
 */
import { ref, onMounted, onUnmounted, nextTick, computed, markRaw } from 'vue'
import type { Component } from 'vue'
import { useRouter } from 'vue-router'
import * as echarts from 'echarts'
import StatCard from '@/components/StatCard.vue'
import ContentCard from '@/components/ContentCard.vue'
import { 
  DocumentChecked, 
  Search, 
  List, 
  WarningFilled,
  TrendCharts,
  PieChart
} from '@element-plus/icons-vue'
import { dashboardApi } from '@/api'
import { useUserStore } from '@/store/user'
import { ElMessage } from 'element-plus'
import { escapeHtml } from '@/utils/html'

const router = useRouter()
const userStore = useUserStore()

/** 统计卡片（type 决定图标，后端按业务类型下发） */
interface DashboardCard {
  type: string
  label: string
  value: string | number
  footer?: string
  color?: string
  icon?: Component
}

/** 待处理事项行 */
interface PendingItem {
  type: string
  code: string
  content: string
  time: string
  status: string
  businessType?: string
  businessId?: number
}

/** 采购趋势 */
interface TrendData {
  dates: string[]
  amounts: number[]
  quantities: number[]
}

/** 品类占比项 */
interface CategoryItem {
  name: string
  value: number
}

/** /dashboard/statistics 响应体 */
interface DashboardStatistics {
  cards?: DashboardCard[]
  pendingList?: PendingItem[]
  trendData?: TrendData
  categoryData?: CategoryItem[]
  /** 部分模块降级标记与降级模块列表 */
  degraded?: boolean
  degradedModules?: string[]
}

const trendChartRef = ref<HTMLElement>()
const pieChartRef = ref<HTMLElement>()
let trendChart: echarts.ECharts | null = null
let pieChart: echarts.ECharts | null = null

const loading = ref(false)
/** 后端降级标记：查询失败时用于区分“0”与“无数据” */
const degraded = ref(false)

// 卡片类型 -> 图标映射
const cardIconMap: Record<string, Component> = {
  pending_review: markRaw(DocumentChecked),
  inquiring: markRaw(Search),
  pending_fulfillment: markRaw(List),
  abnormal: markRaw(WarningFilled),
}

const purchaseCards = ref<DashboardCard[]>([])
const pendingList = ref<PendingItem[]>([])
const trendData = ref<TrendData | null>(null)
const categoryData = ref<CategoryItem[]>([])

// ===== 页面头 =====
const greeting = computed(() => {
  const h = new Date().getHours()
  if (h < 6) return '夜深了'
  if (h < 12) return '早上好'
  if (h < 14) return '中午好'
  if (h < 18) return '下午好'
  return '晚上好'
})
const todayText = new Intl.DateTimeFormat('zh-CN', {
  year: 'numeric', month: 'long', day: 'numeric', weekday: 'long'
}).format(new Date())

// 图表是否有数据可渲染（空数据或全 0 时展示空态而不是空坐标轴）
const hasTrend = computed(() => {
  const dates = trendData.value?.dates || []
  const amounts = trendData.value?.amounts || []
  const quantities = trendData.value?.quantities || []
  return dates.length > 0 && (amounts.some(v => v > 0) || quantities.some(v => v > 0))
})
const hasCategory = computed(() => (categoryData.value || []).some(c => (c.value || 0) > 0))

const fetchData = async () => {
  loading.value = true
  try {
    const res = (await dashboardApi.getStatistics()) as DashboardStatistics
    if (res) {
      // 记录降级标记，模板顶部提示用户
      degraded.value = res.degraded === true
      if (res.cards && Array.isArray(res.cards)) {
        // 补充图标
        purchaseCards.value = res.cards.map(c => ({
          ...c,
          icon: cardIconMap[c.type] || markRaw(DocumentChecked),
        }))
      }
      if (res.pendingList && Array.isArray(res.pendingList)) {
        pendingList.value = res.pendingList
      }
      if (res.trendData) {
        trendData.value = res.trendData
      }
      if (res.categoryData && Array.isArray(res.categoryData)) {
        categoryData.value = res.categoryData
      }
    }
  } catch {
    // #6 API失败时显示友好提示，保留空数据
    degraded.value = true
    ElMessage.warning('数据看板加载失败，请稍后重试')
  } finally {
    loading.value = false
    // #2 确保 DOM 已就绪后再初始化图表
    await nextTick()
    initCharts()
  }
}

// 图表通用样式：统一提示框、坐标轴与文字层级
const chartTooltip = {
  backgroundColor: '#ffffff',
  borderColor: '#e4e7ee',
  borderWidth: 1,
  padding: [10, 14] as [number, number],
  textStyle: { color: '#1b2233', fontSize: 12 },
  extraCssText: 'box-shadow: 0 16px 32px -8px rgba(16,24,40,.12); border-radius: 10px;'
}

const axisLabelStyle = { color: '#8a94a6', fontSize: 11 }
const splitLineStyle = { lineStyle: { color: '#f2f4f8', type: 'dashed' as const } }

const updateCharts = () => {
  if (trendChart && trendData.value) {
    trendChart.setOption({
      tooltip: {
        ...chartTooltip,
        trigger: 'axis',
        axisPointer: { type: 'line', lineStyle: { color: '#cce4fa', width: 1 } }
      },
      legend: {
        data: ['采购金额', '采购单量'],
        top: 0,
        right: 0,
        icon: 'roundRect',
        itemWidth: 10,
        itemHeight: 10,
        itemGap: 18,
        textStyle: { color: '#5c6679', fontSize: 12 }
      },
      grid: { left: 8, right: 12, top: 46, bottom: 4, containLabel: true },
      xAxis: {
        type: 'category',
        boundaryGap: false,
        data: trendData.value.dates || [],
        axisLine: { lineStyle: { color: '#e4e7ee' } },
        axisTick: { show: false },
        axisLabel: axisLabelStyle
      },
      // 双Y轴：左侧金额，右侧数量
      yAxis: [
        {
          type: 'value',
          name: '金额(元)',
          nameTextStyle: { color: '#8a94a6', fontSize: 11, padding: [0, 0, 4, 0] },
          axisLabel: axisLabelStyle,
          splitLine: splitLineStyle
        },
        {
          type: 'value',
          name: '单量',
          position: 'right',
          nameTextStyle: { color: '#8a94a6', fontSize: 11, padding: [0, 0, 4, 0] },
          axisLabel: axisLabelStyle,
          splitLine: { show: false }
        }
      ],
      series: [
        {
          name: '采购金额',
          type: 'line',
          yAxisIndex: 0,
          smooth: true,
          showSymbol: false,
          symbol: 'circle',
          symbolSize: 6,
          data: trendData.value.amounts || [],
          lineStyle: { width: 2.5, color: '#006be6' },
          itemStyle: { color: '#006be6', borderColor: '#fff', borderWidth: 2 },
          areaStyle: {
            color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
              { offset: 0, color: 'rgba(0, 107, 230, 0.16)' },
              { offset: 1, color: 'rgba(0, 107, 230, 0)' }
            ])
          }
        },
        {
          name: '采购单量',
          type: 'bar',
          yAxisIndex: 1,
          barWidth: 12,
          data: trendData.value.quantities || [],
          itemStyle: { color: '#b3d6f7', borderRadius: [4, 4, 0, 0] }
        }
      ]
    })
  }
  if (pieChart && categoryData.value.length > 0) {
    pieChart.setOption({
      color: ['#006be6', '#3d8ee8', '#6aabef', '#97c8f5', '#6172f3', '#12b76a', '#3cc4b1', '#f79009', '#f04438'],
      tooltip: {
        ...chartTooltip,
        trigger: 'item',
        formatter: (params: echarts.TooltipComponentFormatterCallbackParams) => {
          // item 触发时入参为单个对象
          const param = params as echarts.DefaultLabelFormatterCallbackParams
          return `${escapeHtml(param.name)}：${param.value}（${param.percent}%）`
        }
      },
      legend: {
        type: 'scroll',
        bottom: 0,
        left: 'center',
        icon: 'circle',
        itemWidth: 8,
        itemHeight: 8,
        itemGap: 12,
        textStyle: { color: '#5c6679', fontSize: 11.5 }
      },
      series: [{
        name: '品类占比',
        type: 'pie',
        radius: ['46%', '70%'],
        center: ['50%', '44%'],
        avoidLabelOverlap: true,
        itemStyle: { borderRadius: 6, borderColor: '#fff', borderWidth: 3 },
        label: { show: false },
        labelLine: { show: false },
        emphasis: { scale: true, scaleSize: 6 },
        data: categoryData.value
      }]
    })
  }
}

const initCharts = () => {
  if (trendChartRef.value) {
    trendChart?.dispose()
    trendChart = echarts.init(trendChartRef.value)
  }
  if (pieChartRef.value) {
    pieChart?.dispose()
    pieChart = echarts.init(pieChartRef.value)
  }
  // 统一在实例创建后更新数据
  updateCharts()
}

const handleResize = () => {
  trendChart?.resize()
  pieChart?.resize()
}

// 处理待处理事项：按业务类型跳转到对应列表页，并带上单据编号作为查询参数
const handleProcess = (row: PendingItem) => {
  const { businessType, businessId, code } = row

  if (!businessId) {
    ElMessage.warning('该事项缺少业务单据信息，无法跳转')
    return
  }

  switch (businessType) {
    case 'purchase_request':
      // 要货审核 -> 跳转到要货单列表页
      router.push({
        path: '/purchase-request',
        query: { search: code || '' }
      })
      break
    case 'inquiry_order':
      // 询价管理 -> 跳转到询价单列表页
      router.push({
        path: '/inquiry',
        query: { search: code || '' }
      })
      break
    case 'purchase_order':
      // 采购履约 -> 跳转到采购单列表页
      router.push({
        path: '/purchase-order',
        query: { search: code || '' }
      })
      break
    default:
      ElMessage.info('该事项暂不支持跳转')
  }
}

onMounted(() => {
  fetchData()
  window.addEventListener('resize', handleResize)
})

onUnmounted(() => {
  window.removeEventListener('resize', handleResize)
  trendChart?.dispose()
  pieChart?.dispose()
})
</script>

<style scoped lang="scss">
.dashboard {
  // 降级提示条
  .degraded-alert {
    margin-bottom: 12px;
  }

  // ===== 页面头 =====
  .page-head {
    display: flex;
    align-items: flex-end;
    justify-content: space-between;
    margin-bottom: 16px;
  }

  .page-title {
    margin: 0;
    font-size: 20px;
    font-weight: 700;
    color: #1b2233;
    line-height: 1.4;
  }

  .page-desc {
    margin: 4px 0 0;
    font-size: 13px;
    color: #5c6679;
  }

  .stats-card {
    margin-bottom: 16px;
    padding: 20px;
  }

  /* KPI 网格换行后保持垂直间距，避免两排统计卡贴在一起 */
  .stats-grid {
    row-gap: 16px;
  }

  .chart-row {
    margin-bottom: 16px;
  }

  /* 图表容器：固定高度保证加载蒙层与空态占位一致 */
  .chart-body {
    height: 320px;
  }

  .chart-empty {
    height: 320px;
    display: flex;
    flex-direction: column;
    align-items: center;
    justify-content: center;
    gap: 10px;
    border-radius: 10px;
    background: linear-gradient(180deg, #fbfcff 0%, #f7f9fd 100%);
    color: #8a94a6;
    font-size: 13px;
  }
}
</style>
