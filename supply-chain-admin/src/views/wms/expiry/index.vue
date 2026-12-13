<template>
  <div class="wms-expiry-page">
    <PageHeader
      title="临期预警"
      description="按批次有效期预警：到期当天仍可销售；已过期批次始终列出，未到期批次只看到预警天数当天，只统计仍有账面库存的批次"
    />

    <el-row :gutter="16" class="stat-row">
      <el-col :span="8">
        <StatCard label="已过期批次" :value="summary.expiredCount ?? '—'" color="#f04438" :icon="CircleClose" />
      </el-col>
      <el-col :span="8">
        <StatCard label="7 天内到期" :value="summary.within7Count ?? '—'" color="#f79009" :icon="Warning" />
      </el-col>
      <el-col :span="8">
        <StatCard label="预警期内" :value="summary.warningCount ?? '—'" color="#006be6" :icon="AlarmClock" />
      </el-col>
    </el-row>

    <ContentCard>
      <FilterBar>
        <span class="filter-label">预警天数</span>
        <el-select v-model="warnDays" style="width: 160px" @change="handleWarnDaysChange">
          <el-option v-for="days in warnDayOptions" :key="days" :label="`提前 ${days} 天`" :value="days" />
        </el-select>
      </FilterBar>

      <el-table :data="tableData" v-loading="loading" border stripe>
        <el-table-column type="index" label="序号" width="56" align="center" />
        <el-table-column prop="storeName" label="门店" min-width="140" show-overflow-tooltip />
        <el-table-column prop="productCode" label="商品编码" min-width="120" show-overflow-tooltip />
        <el-table-column prop="productName" label="商品名称" min-width="180" show-overflow-tooltip />
        <el-table-column prop="specification" label="规格" min-width="110" show-overflow-tooltip />
        <el-table-column label="单位" width="80" align="center">
          <template #default="{ row }">{{ getDictLabel('product_unit', row.unit) }}</template>
        </el-table-column>
        <el-table-column label="批次号" min-width="150" show-overflow-tooltip>
          <template #default="{ row }">{{ row.batchNo || '未分批' }}</template>
        </el-table-column>
        <el-table-column label="生产日期" min-width="110" align="center">
          <template #default="{ row }">{{ row.productionDate || '-' }}</template>
        </el-table-column>
        <el-table-column label="有效期至" min-width="110" align="center">
          <template #default="{ row }">{{ row.expiryDate || '-' }}</template>
        </el-table-column>
        <el-table-column label="剩余天数" min-width="120" align="center">
          <template #default="{ row }">{{ remainLabel(row) }}</template>
        </el-table-column>
        <el-table-column label="状态" width="100" align="center">
          <template #default="{ row }">
            <el-tag v-if="row.status === 'expired'" type="danger" size="small">已过期</el-tag>
            <el-tag v-else-if="row.status === 'within7'" type="warning" size="small">7 天内</el-tag>
            <el-tag v-else type="primary" size="small">预警期内</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="库存数量" min-width="110" align="right">
          <template #default="{ row }">{{ formatQty(row.quantity) }}</template>
        </el-table-column>
        <el-table-column label="可用数量" min-width="110" align="right">
          <template #default="{ row }">{{ formatQty(row.availableQty) }}</template>
        </el-table-column>
        <template #empty>
          <el-empty :image-size="80" description="暂无临期批次" />
        </template>
      </el-table>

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
  </div>
</template>

<script setup lang="ts">
/**
 * 临期预警页：按批次查看已过期与预警期内库存，三张卡分别是三档的批次数。
 * 已过期批次不受预警天数限制；未到期批次只看到「今天 + 预警天数」当天。
 * 数据来源：wmsApi.getExpiryWarningList / getExpiryWarningSummary。
 */
import { onMounted, reactive, ref } from 'vue'
import { AlarmClock, CircleClose, Warning } from '@element-plus/icons-vue'
import { wmsApi } from '@/api'
import PageHeader from '@/components/PageHeader.vue'
import ContentCard from '@/components/ContentCard.vue'
import FilterBar from '@/components/FilterBar.vue'
import StatCard from '@/components/StatCard.vue'
import { formatQty } from '@/utils/format'
import { useDict } from '@/utils/dict'

interface ExpiryWarningRow {
  id?: number
  storeId?: number
  storeName?: string
  productId?: number
  productCode?: string
  productName?: string
  specification?: string
  unit?: string
  batchNo?: string
  productionDate?: string
  expiryDate?: string
  daysToExpiry?: number
  status?: 'expired' | 'within7' | 'warning'
  quantity?: number
  availableQty?: number
}

interface ExpirySummary {
  expiredCount?: number
  within7Count?: number
  warningCount?: number
}

const { getDictLabel } = useDict()

const loading = ref(false)
const total = ref(0)
const tableData = ref<ExpiryWarningRow[]>([])
const summary = ref<ExpirySummary>({})
const warnDays = ref(30)
const warnDayOptions = [7, 15, 30, 60, 90]
const pageParam = reactive({ pageNum: 1, pageSize: 10 })

/** 请求序号：连续切换预警天数/翻页时只采用最后一次请求的结果 */
let fetchSeq = 0

const remainLabel = (row: ExpiryWarningRow) => {
  if (row.daysToExpiry == null) return '-'
  if (row.daysToExpiry < 0) return `已过期 ${-row.daysToExpiry} 天`
  return row.daysToExpiry === 0 ? '今日到期' : `剩 ${row.daysToExpiry} 天`
}

const fetchData = async () => {
  const seq = ++fetchSeq
  loading.value = true
  try {
    // 列表与汇总互不拖累：一块失败不清空另一块，汇总未取到前卡片显示「—」而不是 0
    const [listResult, summaryResult] = await Promise.allSettled([
      wmsApi.getExpiryWarningList({ ...pageParam, warnDays: warnDays.value }) as Promise<
        { records?: ExpiryWarningRow[]; total?: number } | null
      >,
      wmsApi.getExpiryWarningSummary({ warnDays: warnDays.value }) as Promise<ExpirySummary | null>
    ])
    if (seq !== fetchSeq) return
    if (listResult.status === 'fulfilled') {
      tableData.value = listResult.value?.records || []
      total.value = listResult.value?.total || 0
    }
    if (summaryResult.status === 'fulfilled') {
      summary.value = summaryResult.value || {}
    }
  } finally {
    if (seq === fetchSeq) loading.value = false
  }
}

const handleWarnDaysChange = () => {
  pageParam.pageNum = 1
  fetchData()
}

const handleSizeChange = () => {
  pageParam.pageNum = 1
  fetchData()
}

const handlePageChange = () => {
  fetchData()
}

onMounted(fetchData)
</script>

<style scoped lang="scss">
.stat-row {
  margin-bottom: 16px;
}

.filter-label {
  font-size: 13px;
  color: #5c6679;
}
</style>
