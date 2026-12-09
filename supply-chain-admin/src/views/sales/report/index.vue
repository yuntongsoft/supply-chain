<template>
  <div class="sale-margin-page">
    <PageHeader
      title="毛利分析"
      description="销售额取折后净额，成本取销售出库时点的移动加权均价快照；退货按原行实收与成本冲减，按退货业务时间归期。未选时间＝全部历史，管理端口径含成本与毛利"
    />

    <el-row :gutter="16" class="stat-row">
      <el-col v-for="card in statCards" :key="card.label" :span="4">
        <StatCard :label="card.label" :value="card.value" :color="card.color" :icon="card.icon" />
      </el-col>
    </el-row>

    <ContentCard>
      <FilterBar>
        <el-select v-model="filter.storeId" placeholder="全部门店" clearable filterable style="width: 180px">
          <el-option v-for="item in storeList" :key="item.id" :label="item.storeName" :value="item.id" />
        </el-select>
        <el-date-picker
          v-model="filter.dateRange"
          type="datetimerange"
          range-separator="至"
          start-placeholder="开始时间"
          end-placeholder="结束时间"
          style="max-width: 340px"
          format="YYYY-MM-DD HH:mm"
          value-format="YYYY-MM-DD HH:mm:ss"
        />
        <el-input v-model="filter.keyword" placeholder="商品编码/名称" clearable style="width: 200px" />
        <template #extra>
          <el-button type="primary" :loading="loading" @click="fetchData">查询</el-button>
          <el-button @click="resetFilter">重置</el-button>
        </template>
      </FilterBar>

      <el-table :data="pagedRows" v-loading="loading" border stripe>
        <el-table-column type="index" label="序号" width="56" align="center" />
        <el-table-column prop="storeName" label="门店" min-width="130" show-overflow-tooltip />
        <el-table-column prop="productCode" label="商品编码" min-width="120" show-overflow-tooltip />
        <el-table-column prop="productName" label="商品名称" min-width="170" show-overflow-tooltip />
        <el-table-column prop="specification" label="规格" width="110" show-overflow-tooltip>
          <template #default="{ row }">{{ row.specification || '-' }}</template>
        </el-table-column>
        <el-table-column label="单位" width="70" align="center">
          <template #default="{ row }">{{ getDictLabel('product_unit', row.unit) }}</template>
        </el-table-column>
        <!-- 商品单位不统一，数量逐行看，跨行只在统计卡合计金额 -->
        <el-table-column label="销售" align="center" label-class-name="group-start">
          <el-table-column label="数量" min-width="100" align="right" label-class-name="group-start" class-name="group-start">
            <template #default="{ row }">{{ formatQty(row.saleQty) }}</template>
          </el-table-column>
          <el-table-column label="销售额(元)" min-width="120" align="right">
            <template #default="{ row }">{{ formatMoney(row.salesAmount) }}</template>
          </el-table-column>
        </el-table-column>
        <el-table-column label="退货" align="center" label-class-name="group-start">
          <el-table-column label="数量" min-width="100" align="right" label-class-name="group-start" class-name="group-start">
            <template #default="{ row }">{{ formatQty(row.refundQty) }}</template>
          </el-table-column>
          <el-table-column label="退款(元)" min-width="120" align="right">
            <template #default="{ row }">{{ formatMoney(row.refundAmount) }}</template>
          </el-table-column>
        </el-table-column>
        <el-table-column label="净销售额(元)" min-width="130" align="right" label-class-name="group-start" class-name="group-start">
          <template #default="{ row }">{{ formatMoney(row.netSalesAmount) }}</template>
        </el-table-column>
        <el-table-column label="成本" align="center" label-class-name="group-start">
          <el-table-column label="销售成本" min-width="120" align="right" label-class-name="group-start" class-name="group-start">
            <template #default="{ row }">{{ formatMoney(row.costAmount) }}</template>
          </el-table-column>
          <el-table-column label="退货冲减" min-width="120" align="right">
            <template #default="{ row }">{{ formatMoney(row.refundCostAmount) }}</template>
          </el-table-column>
          <el-table-column label="净成本" min-width="120" align="right">
            <template #default="{ row }">{{ formatMoney(row.netCostAmount) }}</template>
          </el-table-column>
        </el-table-column>
        <el-table-column label="毛利" align="center" label-class-name="group-start">
          <el-table-column label="毛利(元)" min-width="120" align="right" label-class-name="group-start" class-name="group-start">
            <template #default="{ row }">
              <span :class="Number(row.grossProfit) < 0 ? 'profit-negative' : 'profit-positive'">
                {{ formatMoney(row.grossProfit) }}
              </span>
            </template>
          </el-table-column>
          <el-table-column label="毛利率" min-width="100" align="right">
            <template #default="{ row }">{{ formatRate(row.grossRate) }}</template>
          </el-table-column>
        </el-table-column>
        <template #empty>
          <el-empty :image-size="80" description="暂无销售数据" />
        </template>
      </el-table>

      <div class="pagination-bar">
        <el-pagination
          v-model:current-page="pageNum"
          v-model:page-size="pageSize"
          :total="rows.length"
          :page-sizes="[10, 20, 50, 100]"
          layout="total, sizes, prev, pager, next"
        />
      </div>
    </ContentCard>
  </div>
</template>

<script setup lang="ts">
/**
 * 毛利分析：按门店与商品汇总期间销售、退货与成本快照，算净销售额、净成本与毛利。
 * 金额全部取销售/退货落账时的快照，作废单不计入，报表不回算成本。
 * 数据来源：saleApi.getMarginReport。
 */
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import type { Component } from 'vue'
import { Coin, Money, TrendCharts, Wallet, Discount, ShoppingCart } from '@element-plus/icons-vue'
import { saleApi, storeApi } from '@/api'
import PageHeader from '@/components/PageHeader.vue'
import ContentCard from '@/components/ContentCard.vue'
import FilterBar from '@/components/FilterBar.vue'
import StatCard from '@/components/StatCard.vue'
import { fetchAllPages } from '@/utils/fetchAll'
import { formatMoney, formatMoneyWan, formatQty } from '@/utils/format'
import { useDict } from '@/utils/dict'

interface MarginRow {
  storeId?: number
  storeName?: string
  productId?: number
  productCode?: string
  productName?: string
  specification?: string
  unit?: string
  saleQty?: number
  salesAmount?: number
  refundQty?: number
  refundAmount?: number
  netSalesAmount?: number
  costAmount?: number
  refundCostAmount?: number
  netCostAmount?: number
  grossProfit?: number
  grossRate?: number | null
}

interface MarginReport {
  rows?: MarginRow[]
  salesAmount?: number
  refundAmount?: number
  netSalesAmount?: number
  costAmount?: number
  refundCostAmount?: number
  netCostAmount?: number
  grossProfit?: number
  grossRate?: number | null
}

const route = useRoute()
const { getDictLabel } = useDict()

const loading = ref(false)
const rows = ref<MarginRow[]>([])
const storeList = ref<Array<{ id: number; storeName: string }>>([])
const report = ref<MarginReport>({})
const pageNum = ref(1)
const pageSize = ref(20)

const filter = reactive<{ storeId?: number; dateRange: string[]; keyword: string }>({
  storeId: undefined,
  dateRange: [],
  keyword: ''
})

const pagedRows = computed(() => {
  const start = (pageNum.value - 1) * pageSize.value
  return rows.value.slice(start, start + pageSize.value)
})

const formatRate = (value?: number | string | null): string => {
  if (value === null || value === undefined || value === '') return '—'
  const num = Number(value)
  if (!Number.isFinite(num)) return '—'
  return `${num.toFixed(2)}%`
}

const statCards = computed(() => {
  const data = report.value
  const profitColor = Number(data.grossProfit) < 0 ? '#f04438' : '#12b76a'
  const cards: Array<{ label: string; value: string; color: string; icon: Component }> = [
    { label: '期间销售额', value: formatMoneyWan(data.salesAmount), color: '#006be6', icon: Money },
    { label: '期间退款', value: formatMoneyWan(data.refundAmount), color: '#f79009', icon: Discount },
    { label: '净销售额', value: formatMoneyWan(data.netSalesAmount), color: '#6172f3', icon: ShoppingCart },
    { label: '净销售成本', value: formatMoneyWan(data.netCostAmount), color: '#667085', icon: Wallet },
    { label: '毛利', value: formatMoneyWan(data.grossProfit), color: profitColor, icon: TrendCharts },
    { label: '毛利率', value: formatRate(data.grossRate), color: profitColor, icon: Coin }
  ]
  return cards
})

/** 请求序号：连续筛选时只采用最后一次请求的结果，避免旧响应覆盖新条件 */
let fetchSeq = 0

const fetchData = async () => {
  const seq = ++fetchSeq
  pageNum.value = 1
  loading.value = true
  try {
    const params: { storeId?: number; keyword?: string; startTime?: string; endTime?: string } = {}
    if (filter.storeId) params.storeId = filter.storeId
    if (filter.keyword.trim()) params.keyword = filter.keyword.trim()
    if (filter.dateRange?.length === 2) {
      params.startTime = filter.dateRange[0]
      params.endTime = filter.dateRange[1]
    }
    const res = await saleApi.getMarginReport(params) as MarginReport | null
    if (seq !== fetchSeq) return
    report.value = res || {}
    rows.value = res?.rows || []
  } catch {
    // 错误提示由 request 拦截器统一弹出，保留上一次结果让用户知道是加载失败而非无数据
  } finally {
    if (seq === fetchSeq) loading.value = false
  }
}

const fetchStoreList = async () => {
  try {
    // 后端 pageSize 上限 100，按页循环拉全量
    storeList.value = await fetchAllPages<{ id: number; storeName: string }>((pageNum, pageSize) =>
      storeApi.getList({ pageNum, pageSize }) as Promise<{ records?: { id: number; storeName: string }[]; total?: number }>)
  } catch {
    storeList.value = []
  }
}

const resetFilter = () => {
  Object.assign(filter, { storeId: undefined, dateRange: [], keyword: '' })
  fetchData()
}

onMounted(() => {
  // 看板的销售卡片带统计区间下钻；只给一头就放弃回填，半个区间会让数字对不上
  const { startTime, endTime } = route.query
  if (startTime && endTime) filter.dateRange = [String(startTime), String(endTime)]
  fetchData()
  fetchStoreList()
})
</script>

<style scoped lang="scss">
.stat-row {
  margin-bottom: 16px;
}

.profit-positive {
  color: #12b76a;
}

.profit-negative {
  color: #f04438;
  font-weight: 600;
}

// 全局表格去掉了竖线，这里按销售/退货/成本/毛利分组单独补边界
:deep(.el-table th.group-start),
:deep(.el-table td.group-start) {
  border-left: 1px solid #c2cbdb;
}
</style>
