<template>
  <div class="finance-statement-page">
    <PageHeader
      title="供应商对账单"
      description="期初加本期发生减本期付款得期末未付；明细按采购单摊开下单、收货、开票、付款四个投影的差额"
    />

    <ContentCard>
      <FilterBar>
        <RemoteSelect
          v-model="filter.supplierId"
          :fetch-data="fetchSupplierOptions"
          label-key="supplierName"
          value-key="id"
          :initial-label="filter.supplierName"
          placeholder="选择供应商"
          clearable
          width="220px"
          @change="onSupplierChange"
        />
        <el-date-picker
          v-model="filter.dateRange"
          type="daterange"
          range-separator="至"
          start-placeholder="对账期间起"
          end-placeholder="对账期间止"
          style="max-width: 260px"
          format="YYYY-MM-DD"
          value-format="YYYY-MM-DD"
          :disabled-date="afterToday"
        />
        <template #extra>
          <el-button type="primary" :loading="loading" @click="handleSearch">生成对账单</el-button>
          <el-button @click="resetFilter">重置</el-button>
          <el-button
            v-permission.all="['finance:statement:view', 'finance:statement:export']"
            type="primary"
            plain
            :loading="exporting"
            :disabled="!statement"
            @click="handleExport"
          >导出对账单</el-button>
        </template>
      </FilterBar>

      <el-empty v-if="!statement && !loading" :image-size="80" description="选择供应商后生成对账单，期间留空按本月" />

      <div v-if="statement" v-loading="loading">
        <div class="period-line">
          <span class="period-name">{{ statement.supplierName }}</span>
          <span class="period-range">{{ formatDate(statement.startDate) }} 至 {{ formatDate(statement.endDate) }}</span>
        </div>

        <div class="flow-strip">
          <div class="flow-item">
            <span class="flow-label">期初未付</span>
            <span class="flow-value">{{ formatMoney(statement.openingUnpaidAmount) }}</span>
          </div>
          <span class="flow-op">+</span>
          <div class="flow-item">
            <span class="flow-label">本期发生</span>
            <span class="flow-value">{{ formatMoney(statement.periodPayableAmount) }}</span>
          </div>
          <span class="flow-op">−</span>
          <div class="flow-item">
            <span class="flow-label">本期付款</span>
            <span class="flow-value">{{ formatMoney(statement.periodPaidAmount) }}</span>
          </div>
          <span class="flow-op">=</span>
          <div class="flow-item is-result">
            <span class="flow-label">期末未付</span>
            <span class="flow-value" :class="unpaidClass(statement.closingUnpaidAmount)">
              {{ formatMoney(statement.closingUnpaidAmount) }}
            </span>
          </div>
        </div>

        <div class="flow-side">
          <span>本期开票 {{ formatMoney(statement.periodInvoicedAmount) }}</span>
          <span>期末未开票 {{ formatMoney(statement.closingUninvoicedAmount) }}</span>
          <span>全量下单承诺 {{ formatMoney(statement.commitAmount) }}</span>
          <span class="flow-side-hint">承诺与应付发生的差额 {{ formatMoney(commitGap) }}，即已下单未收货，另含退供与折让冲减</span>
        </div>
      </div>
    </ContentCard>

    <ContentCard
      v-if="statement"
      title="按采购单明细"
      description="合计行取表头的全量口径，与逐行读数是同一批分录"
      flush
    >
      <el-table :data="statement.lines || []" v-loading="loading" border stripe show-summary :summary-method="summaryMethod">
        <el-table-column label="采购单号" min-width="170" show-overflow-tooltip>
          <template #default="{ row }">{{ row.orderNo || '未挂采购单' }}</template>
        </el-table-column>
        <el-table-column label="首次业务日" width="110" align="center">
          <template #default="{ row }">{{ formatDate(row.firstBizDate) || '-' }}</template>
        </el-table-column>
        <el-table-column label="最后业务日" width="110" align="center">
          <template #default="{ row }">{{ formatDate(row.lastBizDate) || '-' }}</template>
        </el-table-column>
        <el-table-column prop="periodEntryCount" label="本期分录" width="110" align="center" sortable>
          <template #default="{ row }">{{ row.periodEntryCount ?? 0 }}</template>
        </el-table-column>
        <el-table-column prop="commitAmount" label="下单承诺(元)" min-width="120" align="right">
          <template #default="{ row }">{{ formatMoney(row.commitAmount) }}</template>
        </el-table-column>
        <el-table-column prop="payableAmount" label="应付发生(元)" min-width="130" align="right">
          <template #default="{ row }">{{ formatMoney(row.payableAmount) }}</template>
        </el-table-column>
        <el-table-column prop="invoicedAmount" label="已开票(元)" min-width="120" align="right">
          <template #default="{ row }">{{ formatMoney(row.invoicedAmount) }}</template>
        </el-table-column>
        <el-table-column prop="paidAmount" label="已付款(元)" min-width="120" align="right">
          <template #default="{ row }">{{ formatMoney(row.paidAmount) }}</template>
        </el-table-column>
        <el-table-column prop="uninvoicedAmount" label="未开票(元)" min-width="120" align="right">
          <template #default="{ row }">
            <span :class="uninvoicedClass(row.uninvoicedAmount)">{{ formatMoney(row.uninvoicedAmount) }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="unpaidAmount" label="未付款(元)" min-width="120" align="right">
          <template #default="{ row }">
            <span :class="unpaidClass(row.unpaidAmount)">{{ formatMoney(row.unpaidAmount) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="首笔收货到期日" width="130" align="center">
          <template #default="{ row }">{{ formatDate(row.earliestDueDate) || '-' }}</template>
        </el-table-column>
        <el-table-column label="操作" width="90" fixed="right" align="center">
          <template #default="{ row }">
            <el-button
              v-permission="'finance:payable:view'"
              link
              type="primary"
              size="small"
              @click="goEntries(row)"
            >流水</el-button>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty :image-size="80" description="截至期末这家供应商还没有往来分录" />
        </template>
      </el-table>

      <div class="table-note">
        <p>{{ unsettledHint }}</p>
        <p>
          本期分录为 0 的行是期间之前就已经挂着余额的单；未挂采购单的行来自整单核销的结算与折让赔款，
          不参与三单匹配但仍计入合计
        </p>
      </div>
    </ContentCard>
  </div>
</template>

<script setup lang="ts">
/**
 * 供应商对账单页：表头是期间流量，明细是按采购单的差额，两者由后端一次聚合得出，
 * 因此合计行直接取表头的全量数值，任一不一致都会在页面上显形。
 * 支持从应付台账带 supplierId 下钻，明细行再带 orderId 跳回往来流水。
 * 数据来源：financeApi.getStatement、exportStatement。
 */
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { financeApi, supplierApi } from '@/api'
import PageHeader from '@/components/PageHeader.vue'
import ContentCard from '@/components/ContentCard.vue'
import FilterBar from '@/components/FilterBar.vue'
import RemoteSelect from '@/components/RemoteSelect.vue'
import { formatDate } from '@/utils/date'
import { exportFileDate, saveBlobAsFile } from '@/utils/download'
import { formatMoney } from '@/utils/format'
import type { PageResult, PayableStatement, PayableStatementQuery, StatementOrderLine } from '@/types'

const route = useRoute()
const router = useRouter()

const loading = ref(false)
const exporting = ref(false)
const statement = ref<PayableStatement | null>(null)

const today = formatDate(new Date())
const monthStart = today.slice(0, 8) + '01'

const filter = reactive<{ supplierId?: number; supplierName: string; dateRange: string[] }>({
  supplierId: undefined,
  supplierName: String(route.query.supplierName || ''),
  dateRange: [monthStart, today]
})

/** 对账只看已经发生的往来，期间止不能选到明天 */
const afterToday = (date: Date) => date.getTime() > Date.now()

const buildQuery = (): PayableStatementQuery | null => {
  if (!filter.supplierId) return null
  const params: PayableStatementQuery = { supplierId: filter.supplierId }
  if (filter.dateRange?.length === 2) {
    params.startDate = filter.dateRange[0]
    params.endDate = filter.dateRange[1]
  }
  return params
}

/** 差额在半分钱以内算已对齐，与后端 invoiceExceededCount / overpaidCount 的判定同口径 */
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

const commitGap = computed(() => {
  const data = statement.value
  if (!data) return null
  return Number(data.commitAmount || 0) - Number(data.payableAmount || 0)
})

/** 只把「开票超出已发生」与「超付」的单据数说成人话，不另造告警样式 */
const unsettledHint = computed(() => {
  const data = statement.value
  if (!data) return ''
  const parts: string[] = []
  if (Number(data.invoiceExceededCount) > 0) {
    parts.push(`${data.invoiceExceededCount} 张单的开票额已超出收货发生额`)
  }
  if (Number(data.overpaidCount) > 0) {
    parts.push(`${data.overpaidCount} 张单付款超出应付发生额`)
  }
  return parts.length ? `三单口径待核：${parts.join('，')}。` : '三单口径自洽：没有开票超出已发生额或超付的采购单。'
})

/** 合计行取表头全量数值：明细行由同一批分录分组而来，能对上就说明口径没走偏 */
const summaryMethod = ({ columns }: { columns: Array<{ property?: string }> }) => {
  const data = statement.value
  return columns.map((column, index) => {
    if (index === 0) return '合计'
    switch (column.property) {
      case 'periodEntryCount':
        return String((data?.lines || []).reduce((sum, line) => sum + Number(line.periodEntryCount || 0), 0))
      case 'commitAmount':
        return formatMoney(data?.commitAmount)
      case 'payableAmount':
        return formatMoney(data?.payableAmount)
      case 'invoicedAmount':
        return formatMoney(data?.invoicedAmount)
      case 'paidAmount':
        return formatMoney(data?.paidAmount)
      case 'uninvoicedAmount':
        return formatMoney(data?.closingUninvoicedAmount)
      case 'unpaidAmount':
        return formatMoney(data?.closingUnpaidAmount)
      default:
        return ''
    }
  })
}

const fetchSupplierOptions = async (params: { pageNum: number; pageSize: number; keyword: string }) => {
  const res = await supplierApi.getList({
    pageNum: params.pageNum,
    pageSize: params.pageSize,
    keyword: params.keyword || undefined
  }) as PageResult<{ id: number; supplierName: string }>
  return { records: res?.records || [], total: res?.total || 0 }
}

/** 下钻带来的名称只用于首帧回显，换成下拉里的选项后以选中项为准 */
const onSupplierChange = (_val?: number, selected?: Record<string, string | number>) => {
  filter.supplierName = String(selected?.supplierName || '')
}

/** 请求序号：改期间连点两次时只采用最后一次响应 */
let fetchSeq = 0

const fetchData = async () => {
  const query = buildQuery()
  if (!query) {
    statement.value = null
    return
  }
  const seq = ++fetchSeq
  loading.value = true
  try {
    const res = await financeApi.getStatement(query)
    if (seq !== fetchSeq) return
    statement.value = res || null
  } catch {
    // 错误提示由 request 拦截器统一弹出，保留上一次对账单让用户知道是取数失败而不是清零
    if (seq === fetchSeq) statement.value = null
  } finally {
    if (seq === fetchSeq) loading.value = false
  }
}

const handleSearch = () => {
  if (!filter.supplierId) {
    statement.value = null
    return
  }
  fetchData()
}

const resetFilter = () => {
  Object.assign(filter, { supplierId: undefined, supplierName: '', dateRange: [monthStart, today] })
  statement.value = null
  // 地址栏一起清掉，否则刷新后又按刚下钻的那家供应商生成一次
  router.replace({ query: {} })
}

const handleExport = async () => {
  const query = buildQuery()
  if (!query) return
  exporting.value = true
  try {
    const blob = await financeApi.exportStatement(query)
    const name = `供应商对账单_${statement.value?.supplierName || ''}_${query.startDate || today}_${query.endDate || today}_${exportFileDate()}.xlsx`
    saveBlobAsFile(blob, name)
  } catch {
    // 错误提示由 request 拦截器统一弹出
  } finally {
    exporting.value = false
  }
}

const goEntries = (row: StatementOrderLine) => {
  router.push({
    path: '/finance/payable',
    query: {
      supplierId: filter.supplierId,
      supplierName: statement.value?.supplierName || filter.supplierName,
      orderId: row.orderId || undefined,
      orderNo: row.orderNo || undefined
    }
  })
}

onMounted(() => {
  const supplierId = Number(route.query.supplierId)
  if (Number.isFinite(supplierId) && supplierId > 0) {
    filter.supplierId = supplierId
    fetchData()
  }
})
</script>

<style scoped lang="scss">
/* 纵向叠放的两张卡之间留 16px，与应付台账页同档；写在本页而不是 ContentCard 里，
   是因为商品、字典、看板那些卡是横向并列的，全局加 margin 会把右卡顶歪 */
.content-card + .content-card {
  margin-top: 16px;
}

.period-line {
  display: flex;
  align-items: baseline;
  gap: 12px;
  margin-bottom: 14px;
}

.period-name {
  font-size: 16px;
  font-weight: 600;
  color: #1b2233;
}

.period-range {
  font-size: 13px;
  color: #5c6679;
}

.flow-strip {
  display: flex;
  align-items: stretch;
  gap: 10px;
  flex-wrap: wrap;
  padding: 16px;
  background: #f7f9fc;
  border: 1px solid #e4e7ee;
  border-radius: 10px;
}

.flow-item {
  flex: 1;
  min-width: 130px;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.flow-item.is-result {
  padding-left: 14px;
  border-left: 2px solid #006be6;
}

.flow-label {
  font-size: 12px;
  color: #8a94a6;
}

.flow-value {
  font-size: 19px;
  font-weight: 600;
  color: #1b2233;
  font-variant-numeric: tabular-nums;
}

.flow-op {
  align-self: center;
  font-size: 18px;
  color: #b0b7c3;
}

.flow-side {
  display: flex;
  gap: 18px;
  flex-wrap: wrap;
  margin-top: 12px;
  font-size: 13px;
  color: #5c6679;
}

.flow-side-hint {
  color: #8a94a6;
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

.table-note {
  padding: 12px 20px 18px;
  font-size: 12px;
  color: #8a94a6;
  line-height: 1.7;
}

.table-note p {
  margin: 0;
}
</style>
