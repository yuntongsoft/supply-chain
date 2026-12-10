<template>
  <div class="wms-log-page">
    <PageHeader title="库存流水" description="每一笔库存增减的留痕记录，账实核对与追溯的依据" />

    <ContentCard>
      <FilterBar>
        <el-select v-model="filter.storeId" placeholder="全部门店" clearable filterable style="width: 170px">
          <el-option v-for="item in storeList" :key="item.id" :label="item.storeName" :value="item.id" />
        </el-select>
        <el-select v-model="filter.changeType" placeholder="变动类型" clearable style="width: 140px">
          <el-option
            v-for="item in changeTypeOptions"
            :key="item.itemValue"
            :label="item.itemLabel"
            :value="item.itemValue"
          />
        </el-select>
        <el-date-picker
          v-model="filter.dateRange"
          type="datetimerange"
          range-separator="至"
          start-placeholder="开始时间"
          end-placeholder="结束时间"
          style="max-width: 320px"
          format="YYYY-MM-DD HH:mm"
          value-format="YYYY-MM-DD HH:mm:ss"
        />
        <template #extra>
          <el-button type="primary" :loading="loading" @click="handleSearch">查询</el-button>
          <el-button @click="resetFilter">重置</el-button>
        </template>
      </FilterBar>

      <!-- 从库存页「流水」跳进来时锁定单个商品，清除后回到全量 -->
      <div v-if="filter.productId" class="product-filter">
        <span class="product-filter-label">按商品筛选</span>
        <el-tag closable size="small" @close="clearProduct">{{ productLabel }}</el-tag>
      </div>

      <el-table :data="tableData" v-loading="loading" border stripe>
        <el-table-column type="index" label="序号" width="56" align="center" />
        <el-table-column prop="storeName" label="门店" min-width="130" show-overflow-tooltip />
        <el-table-column prop="productCode" label="商品编码" min-width="120" show-overflow-tooltip />
        <el-table-column prop="productName" label="商品名称" min-width="170" show-overflow-tooltip />
        <el-table-column label="单位" width="70" align="center">
          <template #default="{ row }">{{ getDictLabel('product_unit', row.unit) }}</template>
        </el-table-column>
        <el-table-column label="变动类型" min-width="110" align="center">
          <template #default="{ row }">
            <el-tag :type="getStatusTagType(WMS_CHANGE_TYPE_TAGS, row.changeType)" size="small" effect="plain">
              {{ getDictLabel('wms_change_type', row.changeType) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="变动数量" min-width="110" align="right">
          <template #default="{ row }">
            <span :class="Number(row.changeQty) < 0 ? 'qty-out' : 'qty-in'">{{ formatChangeQty(row.changeQty) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="变动前" min-width="90" align="right">
          <template #default="{ row }">{{ formatQty(row.beforeQty) }}</template>
        </el-table-column>
        <el-table-column label="变动后" min-width="90" align="right">
          <template #default="{ row }">{{ formatQty(row.afterQty) }}</template>
        </el-table-column>
        <el-table-column label="成本单价(元)" min-width="110" align="right">
          <template #default="{ row }">{{ formatUnitPrice(row.unitCost) }}</template>
        </el-table-column>
        <el-table-column label="成本金额(元)" min-width="110" align="right">
          <template #default="{ row }">
            <span :class="Number(row.costAmount) < 0 ? 'qty-out' : 'qty-in'">{{ formatMoney(row.costAmount) }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="sourceNo" label="来源单号" min-width="180" show-overflow-tooltip />
        <el-table-column prop="operatorName" label="操作人" min-width="110" show-overflow-tooltip />
        <el-table-column label="操作时间" min-width="150" align="center">
          <template #default="{ row }">{{ formatDateTimeMinute(row.operateTime) || '-' }}</template>
        </el-table-column>
        <template #empty>
          <el-empty :image-size="80" description="暂无库存流水" />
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
 * 库存流水页：库存变动的逐笔记录，入库方向为正、出库方向为负。
 * 成本单价与成本金额随流水落账：入库取入账后均价、出库取出库前均价。
 * 支持从库存列表带商品进入，此时按该商品过滤。
 * 数据来源：wmsApi.getInventoryLogList。
 */
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import { wmsApi, storeApi } from '@/api'
import PageHeader from '@/components/PageHeader.vue'
import ContentCard from '@/components/ContentCard.vue'
import FilterBar from '@/components/FilterBar.vue'
import { fetchAllPages } from '@/utils/fetchAll'
import { formatDateTimeMinute } from '@/utils/date'
import { formatQty, formatMoney, formatUnitPrice } from '@/utils/format'
import { useDict } from '@/utils/dict'
import { WMS_CHANGE_TYPE_TAGS, getStatusTagType } from '@/utils/status'

interface WmsInventoryLog {
  id?: number
  storeId?: number
  storeName?: string
  productId?: number
  productCode?: string
  productName?: string
  unit?: string
  changeType?: string
  changeQty?: number
  beforeQty?: number
  afterQty?: number
  unitCost?: number
  costAmount?: number
  sourceType?: string
  sourceNo?: string
  operatorName?: string
  operateTime?: string
}

/** 流水查询参数 */
interface LogQuery {
  pageNum: number
  pageSize: number
  storeId?: number
  productId?: number
  changeType?: string
  startTime?: string
  endTime?: string
}

const { getDictLabel, getDictItems, getBuiltinDictItems } = useDict()
const route = useRoute()

const loading = ref(false)
const total = ref(0)
const tableData = ref<WmsInventoryLog[]>([])
const storeList = ref<Array<{ id: number; storeName: string }>>([])

const pageParam = reactive({ pageNum: 1, pageSize: 10 })
const filter = reactive<{
  storeId?: number
  productId?: number
  changeType: string
  dateRange: string[]
}>({
  storeId: undefined,
  productId: undefined,
  changeType: '',
  dateRange: []
})

/** 跳转时带过来的商品名，仅用于展示标签 */
const productName = ref('')

const productLabel = computed(() => productName.value || String(filter.productId || ''))

/** 后端字典未建分类时用内置兜底渲染筛选项，否则下拉只剩「全部」 */
const changeTypeOptions = computed(() => {
  const items = getDictItems('wms_change_type')
  return items && items.length ? items : getBuiltinDictItems('wms_change_type')
})

/** 变动数量：后端已带符号，正数补 + 号方便逐行核对 */
const formatChangeQty = (value?: number) => {
  const num = Number(value)
  if (!Number.isFinite(num)) return '-'
  return num > 0 ? `+${formatQty(num)}` : formatQty(num)
}

/** 请求序号：连续筛选/翻页时只采用最后一次请求的结果，避免旧响应覆盖新条件 */
let fetchSeq = 0

const fetchData = async () => {
  const seq = ++fetchSeq
  loading.value = true
  try {
    const params: LogQuery = { ...pageParam }
    if (filter.storeId) params.storeId = filter.storeId
    if (filter.productId) params.productId = filter.productId
    if (filter.changeType) params.changeType = filter.changeType
    if (filter.dateRange?.length === 2) {
      params.startTime = filter.dateRange[0]
      params.endTime = filter.dateRange[1]
    }
    const res = await wmsApi.getInventoryLogList(params) as { records?: WmsInventoryLog[]; total?: number } | null
    if (seq !== fetchSeq) return
    tableData.value = res?.records || []
    total.value = res?.total || 0
  } catch {
    // 错误提示由 request 拦截器统一弹出，保留上一次列表让用户知道是加载失败而非无数据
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

const handleSearch = () => {
  pageParam.pageNum = 1
  fetchData()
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
  Object.assign(filter, {
    storeId: undefined,
    productId: undefined,
    changeType: '',
    dateRange: []
  })
  productName.value = ''
  pageParam.pageNum = 1
  fetchData()
}

const clearProduct = () => {
  filter.productId = undefined
  productName.value = ''
  pageParam.pageNum = 1
  fetchData()
}

onMounted(() => {
  // 支持从库存列表带商品/门店跳转
  const productId = Number(route.query.productId)
  if (Number.isFinite(productId) && productId > 0) {
    filter.productId = productId
    productName.value = String(route.query.productName || '')
  }
  const storeId = Number(route.query.storeId)
  if (Number.isFinite(storeId) && storeId > 0) {
    filter.storeId = storeId
  }
  fetchData()
  fetchStoreList()
})
</script>

<style scoped lang="scss">
.product-filter {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: -6px 0 12px;
}

.product-filter-label {
  font-size: 13px;
  color: #5c6679;
}

.qty-in {
  color: #12b76a;
  font-weight: 600;
}

.qty-out {
  color: #f04438;
  font-weight: 600;
}
</style>
