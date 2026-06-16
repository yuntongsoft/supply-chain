<template>
  <div class="dashboard">
    <PageHeader 
      title="数据看板" 
      description="供应链运营概览，实时掌握核心数据"
    />

    <!-- 统计卡片 -->
    <el-row :gutter="20" class="stat-row">
      <el-col :span="6" v-for="card in statCards" :key="card.label">
        <StatCard
          :label="card.label"
          :value="card.value"
          :icon="card.icon"
          :color="card.color"
          :footer="card.footer"
        />
      </el-col>
    </el-row>

    <!-- 图表区域 -->
    <el-row :gutter="20" class="chart-row">
      <el-col :span="16">
        <ContentCard>
          <h3 class="chart-title">采购趋势</h3>
          <div ref="trendChartRef" style="height: 320px"></div>
        </ContentCard>
      </el-col>
      <el-col :span="8">
        <ContentCard>
          <h3 class="chart-title">品类分布</h3>
          <div ref="pieChartRef" style="height: 320px"></div>
        </ContentCard>
      </el-col>
    </el-row>

    <!-- 待处理表格 -->
    <ContentCard class="table-card">
      <h3 class="table-title">待处理事项</h3>
      <el-table :data="pendingList" border stripe style="width: 100%" v-loading="loading" highlight-current-row>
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
import { ref, onMounted, onUnmounted } from 'vue'
import { useRouter } from 'vue-router'
import * as echarts from 'echarts'
import PageHeader from '@/components/PageHeader.vue'
import StatCard from '@/components/StatCard.vue'
import ContentCard from '@/components/ContentCard.vue'
import { 
  DocumentChecked, 
  Search, 
  List, 
  WarningFilled 
} from '@element-plus/icons-vue'
import { dashboardApi } from '@/api'
import { useDict } from '@/utils/dict'

const { getDictLabel } = useDict()
const router = useRouter()

const trendChartRef = ref<HTMLElement>()
const pieChartRef = ref<HTMLElement>()
let trendChart: echarts.ECharts | null = null
let pieChart: echarts.ECharts | null = null

const loading = ref(false)

const mockStatCards = []

const mockPendingList = []

const statCards = ref<any[]>([...mockStatCards])
const pendingList = ref<any[]>([...mockPendingList])
const trendData = ref<any>(null)
const categoryData = ref<any[]>([])

const fetchData = async () => {
  loading.value = true
  try {
    const res = await dashboardApi.getStatistics()
    if (res) {
      if (res.cards && Array.isArray(res.cards)) {
        statCards.value = res.cards.map((c: any, i: number) => ({
          ...c,
          icon: mockStatCards[i]?.icon || DocumentChecked,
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
      if (trendChart || pieChart) {
        updateCharts()
      }
    }
  } catch {
    statCards.value = [...mockStatCards]
    pendingList.value = [...mockPendingList]
  } finally {
    loading.value = false
  }
}

const updateCharts = () => {
  if (trendChart && trendData.value) {
    trendChart.setOption({
      tooltip: { trigger: 'axis' },
      legend: { data: ['采购金额', '采购单量'] },
      grid: { left: '3%', right: '4%', bottom: '3%', containLabel: true },
      xAxis: { type: 'category', data: trendData.value.dates || [] },
      yAxis: { type: 'value' },
      series: [
        { name: '采购金额', type: 'line', data: trendData.value.amounts || [], color: '#1a365d' },
        { name: '采购单量', type: 'bar', data: trendData.value.quantities || [], color: '#3a6da0' }
      ]
    })
  }
  if (pieChart && categoryData.value.length > 0) {
    pieChart.setOption({
      tooltip: { trigger: 'item' },
      legend: { bottom: '0', left: 'center' },
      series: [{
        name: '品类占比',
        type: 'pie',
        radius: ['40%', '70%'],
        avoidLabelOverlap: false,
        itemStyle: { borderRadius: 10, borderColor: '#fff', borderWidth: 2 },
        label: { show: false },
        data: categoryData.value
      }]
    })
  }
}

const initCharts = () => {
  if (trendChartRef.value) {
    trendChart = echarts.init(trendChartRef.value)
    if (trendData.value) {
      updateCharts()
    } else {
      trendChart.setOption({
        tooltip: { trigger: 'axis' },
        legend: { data: ['采购金额', '采购单量'] },
        grid: { left: '3%', right: '4%', bottom: '3%', containLabel: true },
        xAxis: { type: 'category', data: [] },
        yAxis: { type: 'value' },
        series: [
          { name: '采购金额', type: 'line', data: [], color: '#1a365d' },
          { name: '采购单量', type: 'bar', data: [], color: '#3a6da0' }
        ]
      })
    }
  }
  if (pieChartRef.value) {
    pieChart = echarts.init(pieChartRef.value)
    if (categoryData.value.length > 0) {
      updateCharts()
    } else {
      pieChart.setOption({
        tooltip: { trigger: 'item' },
        legend: { bottom: '0', left: 'center' },
        series: [{
          name: '品类占比',
          type: 'pie',
          radius: ['40%', '70%'],
          avoidLabelOverlap: false,
          itemStyle: { borderRadius: 10, borderColor: '#fff', borderWidth: 2 },
          label: { show: false },
          data: []
        }]
      })
    }
  }
}

const handleResize = () => {
  trendChart?.resize()
  pieChart?.resize()
}

// 处理待处理事项
const handleProcess = (row: any) => {
  const { businessType, businessId, code } = row
  
  if (!businessId) {
    console.warn('业务ID不存在', row)
    return
  }
  
  // 根据业务类型跳转到对应列表页面，并带上单据编号作为查询参数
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
      console.warn('未知的业务类型', businessType)
  }
}

onMounted(() => {
  fetchData()
  initCharts()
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
  .stat-row {
    margin-bottom: 20px;
  }
  .chart-row {
    margin-bottom: 20px;
  }
  .chart-title, .table-title {
    font-size: 16px;
    font-weight: 600;
    color: #374151;
    margin-bottom: 20px;
  }
}
</style>
