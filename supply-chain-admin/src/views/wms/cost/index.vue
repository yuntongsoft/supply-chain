<template>
  <div class="wms-cost-page">
    <PageHeader
      title="库存成本"
      description="单位成本按移动加权平均落账，报损成本即损耗金额；期间口径按库存流水操作时间，未选时间＝全部历史。历史成本由入库明细加权回填、作废冲销按冲销时点均价记账，均属估算口径"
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
        <el-input v-model="keyword" placeholder="商品编码/名称" clearable style="width: 200px" />
        <template #extra>
          <el-button type="primary" :loading="loading" @click="fetchData">查询</el-button>
          <el-button @click="resetFilter">重置</el-button>
        </template>
      </FilterBar>

      <el-table :data="pagedData" v-loading="loading" border stripe>
        <el-table-column type="index" label="序号" width="56" align="center" />
        <el-table-column prop="storeName" label="门店" min-width="130" show-overflow-tooltip />
        <el-table-column prop="productCode" label="商品编码" min-width="120" show-overflow-tooltip />
        <el-table-column prop="productName" label="商品名称" min-width="170" show-overflow-tooltip />
        <el-table-column label="单位" width="70" align="center">
          <template #default="{ row }">{{ getDictLabel('product_unit', row.unit) }}</template>
        </el-table-column>
        <!-- 商品单位不统一，数量只能逐行看，跨行只合计金额 -->
        <el-table-column label="当前库存" align="center" label-class-name="group-start">
          <el-table-column label="数量" min-width="100" align="right" label-class-name="group-start" class-name="group-start">
            <template #default="{ row }">{{ formatQty(row.quantity) }}</template>
          </el-table-column>
          <el-table-column label="单位成本(元)" min-width="120" align="right">
            <template #default="{ row }">{{ formatUnitPrice(row.unitCost) }}</template>
          </el-table-column>
          <el-table-column label="金额(元)" min-width="120" align="right">
            <template #default="{ row }">{{ formatMoney(row.amount) }}</template>
          </el-table-column>
        </el-table-column>
        <el-table-column label="期间入库" align="center" label-class-name="group-start">
          <el-table-column label="数量" min-width="100" align="right" label-class-name="group-start" class-name="group-start">
            <template #default="{ row }">{{ formatQty(row.inboundQty) }}</template>
          </el-table-column>
          <el-table-column label="金额(元)" min-width="120" align="right">
            <template #default="{ row }">{{ formatMoney(row.inboundCost) }}</template>
          </el-table-column>
        </el-table-column>
        <el-table-column label="期间出库" align="center" label-class-name="group-start">
          <el-table-column label="数量" min-width="100" align="right" label-class-name="group-start" class-name="group-start">
            <template #default="{ row }">{{ formatQty(row.outboundQty) }}</template>
          </el-table-column>
          <el-table-column label="成本(元)" min-width="120" align="right">
            <template #default="{ row }">{{ formatMoney(row.outboundCost) }}</template>
          </el-table-column>
        </el-table-column>
        <el-table-column label="其中报损" align="center" label-class-name="group-start">
          <el-table-column label="数量" min-width="100" align="right" label-class-name="group-start" class-name="group-start">
            <template #default="{ row }">{{ formatQty(row.lossQty) }}</template>
          </el-table-column>
          <el-table-column label="成本(元)" min-width="120" align="right">
            <template #default="{ row }">
              <span :class="Number(row.lossCost) > 0 ? 'cost-loss' : ''">{{ formatMoney(row.lossCost) }}</span>
            </template>
          </el-table-column>
        </el-table-column>
        <el-table-column label="其中盘亏" align="center" label-class-name="group-start">
          <el-table-column label="数量" min-width="100" align="right" label-class-name="group-start" class-name="group-start">
            <template #default="{ row }">{{ formatQty(row.stocktakeLossQty) }}</template>
          </el-table-column>
          <el-table-column label="成本(元)" min-width="120" align="right">
            <template #default="{ row }">{{ formatMoney(row.stocktakeLossCost) }}</template>
          </el-table-column>
        </el-table-column>
        <el-table-column label="其中盘盈" align="center" label-class-name="group-start">
          <el-table-column label="数量" min-width="100" align="right" label-class-name="group-start" class-name="group-start">
            <template #default="{ row }">{{ formatQty(row.profitQty) }}</template>
          </el-table-column>
          <el-table-column label="金额(元)" min-width="120" align="right">
            <template #default="{ row }">{{ formatMoney(row.profitCost) }}</template>
          </el-table-column>
        </el-table-column>
        <template #empty>
          <el-empty :image-size="80" description="暂无成本数据" />
        </template>
      </el-table>

      <div class="pagination-bar">
        <el-pagination
          v-model:current-page="pageNum"
          v-model:page-size="pageSize"
          :total="filteredData.length"
          :page-sizes="[10, 20, 50, 100]"
          layout="total, sizes, prev, pager, next"
        />
      </div>
    </ContentCard>
  </div>
</template>

<script setup lang="ts">
/**
 * 库存成本报表：当前库存成本与期间出入库、报损、盘盈亏的金额。
 * 报损成本即损耗金额；出库成本按出库前移动均价，入库金额按实际入库成本。
 * 期间筛选按流水操作时间，未选时间则统计全部历史流水。
 * 商品关键字与分页在前端做，合计金额始终取后端全量结果。
 * 数据来源：wmsApi.getCostReport。
 */
import { computed, onMounted, reactive, ref, watch } from 'vue'
import type { Component } from 'vue'
import { CircleCheck, CircleClose, Money, TrendCharts, Wallet, Warning } from '@element-plus/icons-vue'
import { wmsApi, storeApi } from '@/api'
import PageHeader from '@/components/PageHeader.vue'
import ContentCard from '@/components/ContentCard.vue'
import FilterBar from '@/components/FilterBar.vue'
import StatCard from '@/components/StatCard.vue'
import { fetchAllPages } from '@/utils/fetchAll'
import { formatMoney, formatMoneyWan, formatQty, formatUnitPrice } from '@/utils/format'
import { useDict } from '@/utils/dict'

interface CostItem {
  storeId?: number
  storeName?: string
  productId?: number
  productCode?: string
  productName?: string
  unit?: string
  unitCost?: number
  quantity?: number
  amount?: number
  inboundQty?: number
  inboundCost?: number
  outboundQty?: number
  outboundCost?: number
  lossQty?: number
  lossCost?: number
  stocktakeLossQty?: number
  stocktakeLossCost?: number
  profitQty?: number
  profitCost?: number
}

interface CostReport {
  items?: CostItem[]
  stockAmount?: number
  inboundCost?: number
  outboundCost?: number
  lossCost?: number
  stocktakeLossCost?: number
  profitCost?: number
}

const { getDictLabel } = useDict()

const loading = ref(false)
const tableData = ref<CostItem[]>([])
const storeList = ref<Array<{ id: number; storeName: string }>>([])
const report = ref<CostReport>({})
const keyword = ref('')
const pageNum = ref(1)
const pageSize = ref(20)

const filter = reactive<{ storeId?: number; dateRange: string[] }>({ storeId: undefined, dateRange: [] })

const filteredData = computed(() => {
  const key = keyword.value.trim().toLowerCase()
  if (!key) return tableData.value
  return tableData.value.filter(item =>
    (item.productName || '').toLowerCase().includes(key) ||
    (item.productCode || '').toLowerCase().includes(key))
})

const pagedData = computed(() => {
  const start = (pageNum.value - 1) * pageSize.value
  return filteredData.value.slice(start, start + pageSize.value)
})

watch(keyword, () => {
  pageNum.value = 1
})

const statCards = computed(() => {
  const data = report.value
  const cards: Array<{ label: string; value: string; color: string; icon: Component }> = [
    { label: '当前库存金额', value: formatMoneyWan(data.stockAmount), color: '#006be6', icon: Wallet },
    { label: '期间入库金额', value: formatMoneyWan(data.inboundCost), color: '#12b76a', icon: TrendCharts },
    { label: '期间出库成本', value: formatMoneyWan(data.outboundCost), color: '#6172f3', icon: Money },
    { label: '报损成本', value: formatMoneyWan(data.lossCost), color: '#f04438', icon: Warning },
    { label: '盘亏成本', value: formatMoneyWan(data.stocktakeLossCost), color: '#f79009', icon: CircleClose },
    { label: '盘盈金额', value: formatMoneyWan(data.profitCost), color: '#12b76a', icon: CircleCheck }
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
    const params: { storeId?: number; startTime?: string; endTime?: string } = {}
    if (filter.storeId) params.storeId = filter.storeId
    if (filter.dateRange?.length === 2) {
      params.startTime = filter.dateRange[0]
      params.endTime = filter.dateRange[1]
    }
    const res = await wmsApi.getCostReport(params) as CostReport | null
    if (seq !== fetchSeq) return
    report.value = res || {}
    tableData.value = res?.items || []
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
  Object.assign(filter, { storeId: undefined, dateRange: [] })
  keyword.value = ''
  fetchData()
}

onMounted(() => {
  fetchData()
  fetchStoreList()
})
</script>

<style scoped lang="scss">
.stat-row {
  margin-bottom: 16px;
}

.cost-loss {
  color: #f04438;
  font-weight: 600;
}

// 全局表格去掉了竖线，这里按当前库存/期间出入库/盈亏分组单独补边界
:deep(.el-table th.group-start),
:deep(.el-table td.group-start) {
  border-left: 1px solid #c2cbdb;
}
</style>
