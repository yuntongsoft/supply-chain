<template>
  <div class="finance-payable-page">
    <PageHeader
      title="应付台账"
      description="按供应商看下单承诺、应付发生、已开票、已付款四个投影；账龄按收货到期日先进先出摊派，不另存核销记录"
    />

    <el-row :gutter="16" class="stat-row">
      <el-col v-for="card in statCards" :key="card.label" :span="6">
        <StatCard
          :label="card.label"
          :value="card.value"
          :color="card.color"
          :icon="card.icon"
          :footer="card.footer"
        />
      </el-col>
    </el-row>

    <ContentCard title="供应商应付汇总" description="余额是时点数，与下方流水的时间筛选互不影响">
      <FilterBar>
        <el-input
          v-model="filter.keyword"
          placeholder="供应商名称"
          clearable
          style="width: 220px"
          @keyup.enter="handleSearch"
        />
        <el-checkbox v-model="filter.onlyUnpaid">只看有未付余额</el-checkbox>
        <template #extra>
          <el-button type="primary" :loading="loading" @click="handleSearch">查询</el-button>
          <el-button @click="resetFilter">重置</el-button>
        </template>
      </FilterBar>

      <el-table :data="tableData" v-loading="loading" border stripe>
        <el-table-column type="index" label="序号" width="56" align="center" />
        <el-table-column prop="supplierName" label="供应商" min-width="170" show-overflow-tooltip />
        <el-table-column label="下单承诺(元)" min-width="120" align="right">
          <template #default="{ row }">{{ formatMoney(row.commitAmount) }}</template>
        </el-table-column>
        <el-table-column label="应付发生额(元)" min-width="140" align="right">
          <template #default="{ row }">{{ formatMoney(row.payableAmount) }}</template>
        </el-table-column>
        <el-table-column label="已开票(元)" min-width="120" align="right">
          <template #default="{ row }">{{ formatMoney(row.invoicedAmount) }}</template>
        </el-table-column>
        <el-table-column label="已付款(元)" min-width="120" align="right">
          <template #default="{ row }">{{ formatMoney(row.paidAmount) }}</template>
        </el-table-column>
        <el-table-column label="未开票(元)" min-width="120" align="right">
          <template #default="{ row }">
            <span :class="uninvoicedClass(row.uninvoicedAmount)">{{ formatMoney(row.uninvoicedAmount) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="未付款(元)" min-width="120" align="right">
          <template #default="{ row }">
            <span :class="unpaidClass(row.unpaidAmount)">{{ formatMoney(row.unpaidAmount) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="账龄分布(元)" align="center">
          <el-table-column label="未到期" width="110" align="right">
            <template #default="{ row }">{{ formatMoney(row.notDueAmount) }}</template>
          </el-table-column>
          <el-table-column label="1-30 天" width="105" align="right">
            <template #default="{ row }">{{ formatMoney(row.overdue30Amount) }}</template>
          </el-table-column>
          <el-table-column label="31-60 天" width="105" align="right">
            <template #default="{ row }">{{ formatMoney(row.overdue60Amount) }}</template>
          </el-table-column>
          <el-table-column label="61-90 天" width="105" align="right">
            <template #default="{ row }">{{ formatMoney(row.overdue90Amount) }}</template>
          </el-table-column>
          <el-table-column label="91 天以上" width="110" align="right">
            <template #default="{ row }">
              <span :class="{ 'text-danger': Number(row.overdue90PlusAmount) > 0.005 }">
                {{ formatMoney(row.overdue90PlusAmount) }}
              </span>
            </template>
          </el-table-column>
        </el-table-column>
        <el-table-column label="最早未清到期日" width="135" align="center">
          <template #default="{ row }">{{ formatDate(row.earliestDueDate) || '-' }}</template>
        </el-table-column>
        <el-table-column label="账期" width="80" align="center">
          <template #default="{ row }">
            {{ row.paymentTermDays === null || row.paymentTermDays === undefined ? '-' : `${row.paymentTermDays} 天` }}
          </template>
        </el-table-column>
        <el-table-column label="操作" width="175" fixed="right" align="center">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="showEntries(row)">流水</el-button>
            <el-button
              v-permission="'finance:statement:view'"
              link
              type="primary"
              size="small"
              @click="goStatement(row)"
            >对账单</el-button>
            <el-button
              v-permission="'finance:bill:view'"
              link
              type="primary"
              size="small"
              @click="goBills(row)"
            >结算单</el-button>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty :image-size="80" description="暂无应付余额" />
        </template>
      </el-table>

      <div class="table-note">
        <p>
          下单承诺含已下单未收货部分，不并进应付发生额；未付款为负即超付，未开票为负即开票超出已发生额
        </p>
        <p>
          账龄按收货到期日先进先出摊派，未到期与四个逾期桶之和再减去超付即未付款，所以同一行的桶可能大于未付款
        </p>
      </div>

      <div class="pagination-bar">
        <el-pagination
          v-model:current-page="pageParam.pageNum"
          v-model:page-size="pageParam.pageSize"
          :total="total"
          :page-sizes="[10, 20, 50, 100]"
          layout="total, sizes, prev, pager, next"
          @size-change="handleSizeChange"
          @current-change="handlePageChange"
        />
      </div>
    </ContentCard>

    <ContentCard ref="entryCard" title="往来流水" description="每一笔往来变动的留痕，作废只写反向行、不改历史行">
      <FilterBar>
        <RemoteSelect
          v-model="entryFilter.supplierId"
          :fetch-data="fetchSupplierOptions"
          label-key="supplierName"
          value-key="id"
          :initial-label="entryFilter.supplierName"
          placeholder="全部供应商"
          clearable
          width="200px"
          @change="onSupplierChange"
        />
        <el-select v-model="entryFilter.entryType" placeholder="分录类型" clearable style="width: 150px">
          <el-option
            v-for="item in entryTypeOptions"
            :key="item.itemValue"
            :label="item.itemLabel"
            :value="item.itemValue"
          />
        </el-select>
        <el-input
          v-model="entryFilter.keyword"
          placeholder="单号 / 供应商 / 备注"
          clearable
          style="width: 210px"
          @keyup.enter="handleEntrySearch"
        />
        <el-date-picker
          v-model="entryFilter.dateRange"
          type="daterange"
          range-separator="至"
          start-placeholder="业务日期起"
          end-placeholder="业务日期止"
          style="max-width: 260px"
          format="YYYY-MM-DD"
          value-format="YYYY-MM-DD"
        />
        <template #extra>
          <el-button type="primary" :loading="entryLoading" @click="handleEntrySearch">查询</el-button>
          <el-button @click="resetEntryFilter">重置</el-button>
        </template>
      </FilterBar>

      <div v-if="lockedOrder" class="order-filter">
        <span class="order-filter-label">按采购单筛选</span>
        <el-tag closable size="small" @close="clearOrder">{{ lockedOrder }}</el-tag>
      </div>

      <el-table :data="entryData" v-loading="entryLoading" border stripe>
        <el-table-column type="index" label="序号" width="56" align="center" />
        <el-table-column prop="supplierName" label="供应商" min-width="150" show-overflow-tooltip />
        <el-table-column label="分录类型" min-width="120" align="center">
          <template #default="{ row }">
            <el-tag :type="getStatusTagType(LEDGER_ENTRY_TYPE_TAGS, row.entryType)" size="small" effect="plain">
              {{ getDictLabel('ledger_entry_type', row.entryType) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="金额(元)" min-width="120" align="right">
          <template #default="{ row }">{{ formatMoney(row.amount) }}</template>
        </el-table-column>
        <el-table-column label="业务日期" width="110" align="center">
          <template #default="{ row }">{{ formatDate(row.bizDate) || '-' }}</template>
        </el-table-column>
        <el-table-column label="到期日" width="110" align="center">
          <template #default="{ row }">{{ formatDate(row.dueDate) || '-' }}</template>
        </el-table-column>
        <el-table-column prop="sourceNo" label="来源单号" min-width="170" show-overflow-tooltip />
        <el-table-column prop="operatorName" label="操作人" min-width="110" show-overflow-tooltip />
        <el-table-column prop="remark" label="备注" min-width="150" show-overflow-tooltip />
        <template #empty>
          <el-empty :image-size="80" description="暂无往来流水" />
        </template>
      </el-table>

      <div class="table-note">
        金额是台账原值：下单、收货、发票、付款为正，退供、折让与各类作废反向行为负，方向以分录类型为准
      </div>

      <div class="pagination-bar">
        <el-pagination
          v-model:current-page="entryParam.pageNum"
          v-model:page-size="entryParam.pageSize"
          :total="entryTotal"
          :page-sizes="[10, 20, 50, 100]"
          layout="total, sizes, prev, pager, next"
          @size-change="handleEntrySizeChange"
          @current-change="handleEntryPageChange"
        />
      </div>
    </ContentCard>
  </div>
</template>

<script setup lang="ts">
/**
 * 应付台账页：上半是按供应商的四个投影与账龄，下半是往来流水明细。
 * 顶部卡片与供应商汇总共用同一次筛选，余额按到期日先进先出摊派，因此不做期间筛选；
 * 流水是流量，才按业务日期归期。支持从采购单或对账单带 supplierId/orderId 下钻。
 * 数据来源：financeApi.getPayableAging、getPayableList、getLedgerEntryList。
 */
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import type { Component } from 'vue'
import { Clock, Money, Warning, Wallet } from '@element-plus/icons-vue'
import { financeApi, supplierApi } from '@/api'
import PageHeader from '@/components/PageHeader.vue'
import ContentCard from '@/components/ContentCard.vue'
import FilterBar from '@/components/FilterBar.vue'
import StatCard from '@/components/StatCard.vue'
import RemoteSelect from '@/components/RemoteSelect.vue'
import { formatDate } from '@/utils/date'
import { formatMoney } from '@/utils/format'
import { useDict } from '@/utils/dict'
import { LEDGER_ENTRY_TYPE_TAGS, getStatusTagType } from '@/utils/status'
import type {
  LedgerEntry, LedgerEntryQuery, PageParam, PageResult, PayableAging, PayableQuery, SupplierPayable
} from '@/types'

const { getDictLabel, getDictItems, getBuiltinDictItems } = useDict()
const route = useRoute()
const router = useRouter()

const loading = ref(false)
const total = ref(0)
const tableData = ref<SupplierPayable[]>([])
const aging = ref<PayableAging>({})

const entryLoading = ref(false)
const entryTotal = ref(0)
const entryData = ref<LedgerEntry[]>([])
const entryCard = ref<InstanceType<typeof ContentCard> | null>(null)

const pageParam = reactive({ pageNum: 1, pageSize: 10 })
const entryParam = reactive({ pageNum: 1, pageSize: 10 })

const filter = reactive({ keyword: '', onlyUnpaid: false })
const entryFilter = reactive<{
  supplierId?: number
  /** 下钻带过来的供应商名，只用于下拉回显 */
  supplierName: string
  entryType: string
  keyword: string
  dateRange: string[]
  /** 从采购单下钻过来时锁定的单，清除后回到全量 */
  orderId?: number
}>({ supplierId: undefined, supplierName: '', entryType: '', keyword: '', dateRange: [], orderId: undefined })

const lockedOrder = ref('')

const statCards = computed(() => {
  const data = aging.value
  const cards: Array<{ label: string; value: string; color: string; icon: Component; footer: string }> = [
    {
      label: '未付余额合计',
      value: formatMoney(data.unpaidAmount),
      color: '#006be6',
      icon: Money,
      footer: data.supplierCount ? `${data.supplierCount} 家供应商有未付余额` : '暂无未付余额'
    },
    { label: '未到期', value: formatMoney(data.notDueAmount), color: '#12b76a', icon: Clock, footer: '到期日在今天及之后' },
    {
      label: '逾期合计',
      value: formatMoney(data.overdueAmount),
      color: '#f04438',
      icon: Warning,
      footer: data.earliestDueDate ? `最早到期 ${formatDate(data.earliestDueDate)}` : '无逾期未清到期日'
    },
    { label: '超付 / 预付', value: formatMoney(data.overpaidAmount), color: '#f79009', icon: Wallet, footer: '付款超出未清收货行' }
  ]
  return cards
})

/** 后端字典未建分类时用内置兜底渲染筛选项，否则下拉只剩「全部」 */
const entryTypeOptions = computed(() => {
  const items = getDictItems('ledger_entry_type')
  return items && items.length ? items : getBuiltinDictItems('ledger_entry_type')
})

/** 阈值与后端 LedgerSupport.OPEN_UNIT 一致：未付款为正是要付的钱，为负即超付挂在预付 */
const unpaidClass = (value?: number | null) => {
  const num = Number(value)
  if (!Number.isFinite(num)) return ''
  if (num < -0.005) return 'text-success'
  return num > 0.005 ? 'text-danger' : ''
}

/** 未开票为正只是票还没开，为负才是开票超出已发生额 */
const uninvoicedClass = (value?: number | null) => {
  const num = Number(value)
  if (!Number.isFinite(num)) return ''
  if (num < -0.005) return 'text-danger'
  return num > 0.005 ? 'text-warning' : ''
}

const buildPayableQuery = (): PayableQuery => {
  const params: PayableQuery = {}
  if (filter.keyword.trim()) params.keyword = filter.keyword.trim()
  if (filter.onlyUnpaid) params.onlyUnpaid = true
  return params
}

/** 请求序号：连续筛选/翻页时只采用最后一次请求的结果，避免旧响应覆盖新条件 */
let fetchSeq = 0

const fetchData = async () => {
  const seq = ++fetchSeq
  loading.value = true
  try {
    const query = buildPayableQuery()
    const res = await financeApi.getPayableList({ ...query, ...pageParam })
    if (seq !== fetchSeq) return
    tableData.value = res?.records || []
    total.value = res?.total || 0
  } catch {
    // 错误提示由 request 拦截器统一弹出，保留上一次列表让用户知道是加载失败而非无数据
  } finally {
    if (seq === fetchSeq) loading.value = false
  }
}

/** 卡片与列表同一次筛选、同一批分录，否则顶部合计与逐行读数必然对不上 */
const fetchAging = async () => {
  try {
    aging.value = await financeApi.getPayableAging(buildPayableQuery()) || {}
  } catch {
    aging.value = {}
  }
}

let entrySeq = 0

const fetchEntries = async () => {
  const seq = ++entrySeq
  entryLoading.value = true
  try {
    const params: LedgerEntryQuery & PageParam = { ...entryParam }
    if (entryFilter.supplierId) params.supplierId = entryFilter.supplierId
    if (entryFilter.entryType) params.entryType = entryFilter.entryType
    if (entryFilter.keyword.trim()) params.keyword = entryFilter.keyword.trim()
    if (entryFilter.dateRange?.length === 2) {
      params.startDate = entryFilter.dateRange[0]
      params.endDate = entryFilter.dateRange[1]
    }
    if (entryFilter.orderId) params.orderId = entryFilter.orderId
    const res = await financeApi.getLedgerEntryList(params)
    if (seq !== entrySeq) return
    entryData.value = res?.records || []
    entryTotal.value = res?.total || 0
  } catch {
    // 错误提示由 request 拦截器统一弹出
  } finally {
    if (seq === entrySeq) entryLoading.value = false
  }
}

const fetchSupplierOptions = async (params: { pageNum: number; pageSize: number; keyword: string }) => {
  const res = await supplierApi.getList({
    pageNum: params.pageNum,
    pageSize: params.pageSize,
    keyword: params.keyword || undefined
  }) as PageResult<{ id: number; supplierName: string }>
  return { records: res?.records || [], total: res?.total || 0 }
}

/** 换供应商或手动清除时，下钻条件要一起清掉，否则会跟着错到另一家；地址栏同步清理，避免刷新又锁回来 */
const clearOrderLock = () => {
  if (!entryFilter.orderId && !lockedOrder.value) return
  entryFilter.orderId = undefined
  lockedOrder.value = ''
  router.replace({ query: { ...route.query, orderId: undefined, orderNo: undefined } })
}

const onSupplierChange = () => {
  entryFilter.supplierName = ''
  clearOrderLock()
  handleEntrySearch()
}

const showEntries = (row: SupplierPayable) => {
  entryFilter.supplierId = row.supplierId
  entryFilter.supplierName = row.supplierName || ''
  clearOrderLock()
  entryParam.pageNum = 1
  fetchEntries()
  entryCard.value?.$el?.scrollIntoView?.({ behavior: 'smooth', block: 'start' })
}

const goStatement = (row: SupplierPayable) => {
  router.push({
    path: '/finance/statement',
    query: { supplierId: row.supplierId, supplierName: row.supplierName }
  })
}

const goBills = (row: SupplierPayable) => {
  router.push({
    path: '/finance/bill',
    query: { supplierId: row.supplierId, supplierName: row.supplierName }
  })
}

const handleSearch = () => {
  pageParam.pageNum = 1
  fetchData()
  fetchAging()
}

const handlePageChange = (page: number) => {
  pageParam.pageNum = page
  fetchData()
}

const handleSizeChange = (size: number) => {
  pageParam.pageSize = size
  pageParam.pageNum = 1
  fetchData()
}

const resetFilter = () => {
  Object.assign(filter, { keyword: '', onlyUnpaid: false })
  pageParam.pageNum = 1
  fetchData()
  fetchAging()
}

const handleEntrySearch = () => {
  entryParam.pageNum = 1
  fetchEntries()
}

const handleEntryPageChange = (page: number) => {
  entryParam.pageNum = page
  fetchEntries()
}

const handleEntrySizeChange = (size: number) => {
  entryParam.pageSize = size
  entryParam.pageNum = 1
  fetchEntries()
}

const clearOrder = () => {
  clearOrderLock()
  handleEntrySearch()
}

const resetEntryFilter = () => {
  Object.assign(entryFilter, {
    supplierId: undefined, supplierName: '', entryType: '', keyword: '', dateRange: [], orderId: undefined
  })
  lockedOrder.value = ''
  // 地址栏一起清掉，否则刷新后又按上一次的下钻条件筛回去
  router.replace({ query: {} })
  entryParam.pageNum = 1
  fetchEntries()
}

onMounted(() => {
  // 支持从采购单详情/对账单带供应商与采购单下钻
  const supplierId = Number(route.query.supplierId)
  if (Number.isFinite(supplierId) && supplierId > 0) {
    entryFilter.supplierId = supplierId
    entryFilter.supplierName = String(route.query.supplierName || '')
  }
  const entryType = route.query.entryType as string
  if (entryType) entryFilter.entryType = entryType
  const orderId = Number(route.query.orderId)
  if (Number.isFinite(orderId) && orderId > 0) {
    entryFilter.orderId = orderId
    lockedOrder.value = String(route.query.orderNo || `采购单 #${orderId}`)
  }
  fetchData()
  fetchAging()
  fetchEntries()
})
</script>

<style scoped lang="scss">
/* 与对账单页同档：纵向叠放的两张卡之间留 16px */
.content-card + .content-card {
  margin-top: 16px;
}

.stat-row {
  margin-bottom: 16px;
}

.order-filter {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: -6px 0 12px;
}

.order-filter-label {
  font-size: 13px;
  color: #5c6679;
}

.table-note {
  margin-top: 12px;
  font-size: 12px;
  color: #8a94a6;
  line-height: 1.7;
}

.table-note p {
  margin: 0;
}

.text-danger {
  color: #f04438;
}

.text-warning {
  color: #f79009;
}

.text-success {
  color: #12b76a;
}
</style>
