<template>
  <div class="inquiry-page">
    <PageHeader title="询价管理" description="创建询价单、跟踪供应商报价并完成比价定标" />

    <!-- 状态统计：5 个状态各一张，保证各卡之和 = 询价单总数（已过期单独成卡） -->
    <div class="stat-row">
      <StatCard
        v-for="card in statCards"
        :key="card.label"
        :label="card.label"
        :value="card.value"
        :color="card.color"
        :icon="card.icon"
        :footer="card.footer"
      />
    </div>

    <ContentCard>
      <FilterBar>
        <el-input v-model="filter.inquiryNo" placeholder="询价单号" clearable style="width: 170px" @keyup.enter="handleSearch" />
        <el-select v-model="filter.status" placeholder="询价状态" clearable style="width: 150px">
          <el-option
            v-for="item in getDictItems('inquiry_status')"
            :key="item.itemCode"
            :label="item.itemLabel"
            :value="item.itemValue"
          />
        </el-select>
        <el-date-picker
          v-model="filter.deadlineRange"
          type="daterange"
          range-separator="至"
          start-placeholder="开始日期"
          end-placeholder="结束日期"
          value-format="YYYY-MM-DD"
          style="max-width: 260px"
        />
        <template #extra>
          <el-button type="primary" :loading="loading" @click="handleSearch">查询</el-button>
          <el-button @click="resetFilter">重置</el-button>
        </template>
      </FilterBar>

      <div class="table-toolbar">
        <div class="toolbar-left">
          <el-button v-permission="'inquiry:create'" type="primary" @click="createVisible = true">新建询价</el-button>
          <el-button v-permission="'inquiry:create'" @click="directVisible = true">直接询价</el-button>
          <el-button v-permission="'purchaseRequest:import'" @click="importVisible = true">导入要货</el-button>
        </div>
      </div>

      <el-table :data="tableData" v-loading="loading" border stripe>
        <el-table-column type="index" label="序号" width="60" align="center" />
        <el-table-column prop="inquiryNo" label="询价单号" width="200" />
        <el-table-column prop="productCount" label="商品数" width="90" align="center" />
        <el-table-column label="询价方式" width="140" align="center">
          <template #default="{ row }">{{ getDictLabel('inquiry_mode', row.inquiryMode) || '-' }}</template>
        </el-table-column>
        <el-table-column label="截止日期" width="150" align="center">
          <template #default="{ row }">{{ formatDateTimeMinute(row.deadline) || '-' }}</template>
        </el-table-column>
        <el-table-column label="状态" width="100" align="center">
          <template #default="{ row }">
            <el-tag :type="statusTagType(row.status)" size="small">
              {{ getDictLabel('inquiry_status', row.status) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="供货要求" min-width="180" show-overflow-tooltip>
          <template #default="{ row }">{{ row.supplyRequirement || '-' }}</template>
        </el-table-column>
        <el-table-column label="备注" min-width="140" show-overflow-tooltip>
          <template #default="{ row }">{{ row.remark || '-' }}</template>
        </el-table-column>
        <el-table-column label="操作" width="160" fixed="right" align="center">
          <template #default="{ row }">
            <el-button
              v-if="['0', '1', '2', '3'].includes(row.status)"
              link
              type="primary"
              size="small"
              @click="openQuoteCompare(row)"
            >报价对比</el-button>
            <el-button link size="small" @click="openDetail(row)">详情</el-button>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty :image-size="80" description="暂无询价单" />
        </template>
      </el-table>

      <div class="pagination-bar">
        <el-pagination
          v-model:current-page="pageParam.pageNum"
          v-model:page-size="pageParam.pageSize"
          :total="total"
          :page-sizes="[10, 20, 50, 100]"
          layout="total, sizes, prev, pager, next, jumper"
          @size-change="handleSizeChange"
          @current-change="fetchData"
        />
      </div>
    </ContentCard>

    <CreateInquiryDialog v-model:visible="createVisible" @success="handleCreated" />
    <DirectInquiryDialog v-model:visible="directVisible" @success="handleCreated" />
    <QuoteCompareDialog v-model:visible="quoteVisible" :inquiry="activeInquiry" @success="fetchData" />
    <DetailDialog v-model:visible="detailVisible" :inquiry="activeInquiry" @closed="fetchData" />
    <ImportDialog v-model:visible="importVisible" @success="handleCreated" />
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref, shallowRef } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Clock, Tickets, CircleCheck, CircleClose } from '@element-plus/icons-vue'
import { inquiryApi } from '@/api'
import PageHeader from '@/components/PageHeader.vue'
import FilterBar from '@/components/FilterBar.vue'
import ContentCard from '@/components/ContentCard.vue'
import StatCard from '@/components/StatCard.vue'
import CreateInquiryDialog from './components/CreateInquiryDialog.vue'
import DirectInquiryDialog from './components/DirectInquiryDialog.vue'
import QuoteCompareDialog from './components/QuoteCompareDialog.vue'
import DetailDialog from './components/DetailDialog.vue'
import ImportDialog from './components/ImportDialog.vue'
import type { InquiryItem, InquiryStatistics } from './types'
import { useDict } from '@/utils/dict'
import { formatDateTimeMinute } from '@/utils/date'

const { getDictLabel, getDictItems } = useDict()
const route = useRoute()

const loading = ref(false)
const total = ref(0)
const tableData = ref<InquiryItem[]>([])
const activeInquiry = ref<InquiryItem | null>(null)

const createVisible = ref(false)
const directVisible = ref(false)
const quoteVisible = ref(false)
const detailVisible = ref(false)
const importVisible = ref(false)

const pageParam = reactive({ pageNum: 1, pageSize: 10 })

const filter = reactive({
  inquiryNo: '',
  status: '',
  deadlineRange: [] as string[]
})

/** 五张统计卡的固定配置：文案、图标与说明不随数据变化，只有数值刷新 */
const CARD_META = [
  { label: '询价中', color: '#f79009', icon: Clock, footer: '等供应商报价' },
  { label: '已报价', color: '#006be6', icon: Tickets, footer: '待比价定标' },
  { label: '已完成', color: '#12b76a', icon: CircleCheck, footer: '已定标并生成采购' },
  { label: '已关闭', color: '#8a94a6', icon: CircleClose, footer: '人工终止' },
  { label: '已过期', color: '#f04438', icon: Clock, footer: '报价截止未定标' }
]

// CARD_META 里带的是图标组件，ref() 深响应会把组件变成 proxy 触发告警，改 shallowRef
const statCards = shallowRef(CARD_META.map((meta) => ({ ...meta, value: 0 })))

/** 询价状态对应的标签色：0 待报价 / 1 已报价 / 2 评标中 / 3 已完成 / 4 已关闭 / 5 已过期 */
const statusTagType = (status?: string) => {
  const map: Record<string, 'primary' | 'success' | 'warning' | 'info' | 'danger'> = {
    '0': 'warning',
    '1': 'primary',
    '2': 'info',
    '3': 'success',
    '4': 'danger',
    '5': 'danger'
  }
  return map[status || ''] || 'info'
}

/** 切换每页条数时回到第一页重新查询 */
const handleSizeChange = () => {
  pageParam.pageNum = 1
  fetchData()
}

/** 请求序号：连续筛选/翻页时只采用最后一次请求的结果，避免旧响应覆盖新条件 */
let fetchSeq = 0

/** 组合分页与筛选条件后拉取询价单列表 */
const fetchData = async () => {
  const seq = ++fetchSeq
  loading.value = true
  try {
    const res = (await inquiryApi.getList({
      ...pageParam,
      inquiryNo: filter.inquiryNo || undefined,
      status: filter.status || undefined,
      deadlineStart: filter.deadlineRange?.[0] || undefined,
      deadlineEnd: filter.deadlineRange?.[1] || undefined
    })) as unknown as { records: InquiryItem[]; total: number }
    if (seq !== fetchSeq) return
    tableData.value = res.records || []
    total.value = res.total || 0
  } catch {
    // 错误提示由 request 拦截器统一弹出，保留上一次列表让用户知道是加载失败而非无数据
  } finally {
    if (seq === fetchSeq) loading.value = false
  }
}

/** 顶部五张统计卡数据，失败时静默清零不影响列表使用 */
const fetchStatistics = async () => {
  try {
    const res = (await inquiryApi.getStatistics()) as unknown as InquiryStatistics
    const values = [
      res.inquiringCount || 0,
      res.quotedCount || 0,
      res.completedCount || 0,
      res.closedCount || 0,
      res.expiredCount || 0
    ]
    statCards.value = CARD_META.map((meta, index) => ({ ...meta, value: values[index] }))
  } catch {
    /* 统计失败不打断主流程 */
  }
}

const handleSearch = () => {
  pageParam.pageNum = 1
  fetchData()
}

const resetFilter = () => {
  Object.assign(filter, { inquiryNo: '', status: '', deadlineRange: [] })
  pageParam.pageNum = 1
  fetchData()
}

/** 新建/导入成功后统一刷新列表与统计 */
const handleCreated = () => {
  fetchData()
  fetchStatistics()
}

const openQuoteCompare = (row: InquiryItem) => {
  activeInquiry.value = row
  quoteVisible.value = true
}

/** 详情弹窗依赖完整明细，先拉详情再打开 */
const openDetail = async (row: InquiryItem) => {
  try {
    const detail = (await inquiryApi.getDetail(row.id)) as unknown as InquiryItem
    activeInquiry.value = detail
    detailVisible.value = true
  } catch {
    // 错误提示由 request 拦截器统一弹出，页面不再重复 toast
  }
}

onMounted(() => {
  // 支持从其他页面带搜索词跳转（如全局搜索直达某张询价单）
  const searchParam = route.query.search as string
  if (searchParam) filter.inquiryNo = searchParam
  // 看板的「待报价询价单」卡片按状态下钻，落点要与卡片同一个筛选
  const statusParam = route.query.status as string
  if (statusParam) filter.status = statusParam
  fetchData()
  fetchStatistics()
})
</script>

<style scoped lang="scss">
/* 卡片数量随状态数变化，用自适应栅格排布，避免固定 span 出现空列 */
.stat-row {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(180px, 1fr));
  gap: 16px;
  margin-bottom: 16px;
}

/* 同一行卡片等高：说明文字换行时不会出现某张卡矮一截 */
.stat-row :deep(.stat-card) {
  height: 100%;
}

.table-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
}

.toolbar-left {
  display: flex;
  align-items: center;
  gap: 8px;
}
</style>
