<template>
  <div class="wms-inventory-page">
    <PageHeader title="门店库存" description="门店仓账面数量按批次逐行展示，调拨在途计入占用，可用数量 = 账面 - 占用" />

    <ContentCard>
      <FilterBar>
        <el-select v-model="filter.storeId" placeholder="全部门店" clearable filterable style="width: 180px">
          <el-option v-for="item in storeList" :key="item.id" :label="item.storeName" :value="item.id" />
        </el-select>
        <el-input
          v-model="filter.keyword"
          placeholder="商品名称或编码"
          clearable
          style="width: 200px"
          @keyup.enter="handleSearch"
        />
        <el-input
          v-model="filter.batchNo"
          placeholder="批次号"
          clearable
          style="width: 160px"
          @keyup.enter="handleSearch"
        />
        <template #extra>
          <el-button type="primary" :loading="loading" @click="handleSearch">查询</el-button>
          <el-button @click="resetFilter">重置</el-button>
        </template>
      </FilterBar>

      <el-table :data="tableData" v-loading="loading" border stripe>
        <el-table-column type="index" label="序号" width="56" align="center" />
        <el-table-column prop="storeName" label="门店" min-width="140" show-overflow-tooltip />
        <el-table-column prop="productCode" label="商品编码" min-width="120" show-overflow-tooltip />
        <el-table-column prop="productName" label="商品名称" min-width="180" show-overflow-tooltip />
        <el-table-column prop="specification" label="规格" min-width="120" show-overflow-tooltip />
        <el-table-column label="单位" width="80" align="center">
          <template #default="{ row }">{{ getDictLabel('product_unit', row.unit) }}</template>
        </el-table-column>
        <el-table-column label="批次号" min-width="150" show-overflow-tooltip>
          <template #default="{ row }">{{ row.batchNo || '未分批' }}</template>
        </el-table-column>
        <el-table-column label="有效期至" min-width="110" align="center">
          <template #default="{ row }">{{ row.expiryDate || '-' }}</template>
        </el-table-column>
        <el-table-column label="临期" width="100" align="center">
          <template #default="{ row }">
            <el-tag v-if="row.expiryStatus === 'expired'" type="danger" size="small">已过期</el-tag>
            <el-tag v-else-if="row.expiryStatus === 'expiring'" type="warning" size="small">
              {{ expiryLabel(row) }}
            </el-tag>
            <span v-else>-</span>
          </template>
        </el-table-column>
        <!-- 商品单位不统一（斤/箱/罐），列表只逐行给数量，跨行不做合计 -->
        <el-table-column label="库存数量" min-width="110" align="right">
          <template #default="{ row }">{{ formatQty(row.quantity) }}</template>
        </el-table-column>
        <el-table-column label="在途占用" min-width="110" align="right">
          <template #default="{ row }">{{ formatQty(row.lockedQty) }}</template>
        </el-table-column>
        <el-table-column label="可用数量" min-width="110" align="right">
          <template #default="{ row }">{{ formatQty(row.availableQty) }}</template>
        </el-table-column>
        <el-table-column label="单位成本(元)" min-width="120" align="right">
          <template #default="{ row }">{{ formatUnitPrice(row.unitCost) }}</template>
        </el-table-column>
        <el-table-column label="库存金额(元)" min-width="120" align="right">
          <template #default="{ row }">{{ formatMoney(row.amount) }}</template>
        </el-table-column>
        <el-table-column label="最近更新" min-width="150" align="center">
          <template #default="{ row }">{{ formatDateTimeMinute(row.updateTime) || '-' }}</template>
        </el-table-column>
        <el-table-column label="操作" width="80" fixed="right" align="center">
          <template #default="{ row }">
            <el-button v-permission="'wmsLog:view'" link type="primary" size="small" @click="goLog(row)">流水</el-button>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty :image-size="80" description="暂无库存记录" />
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
 * 门店库存页：跨门店查看各门店仓账面数量、在途占用、可用数量与库存成本。
 * 本页只读；数量随入库、出库、调拨与盘点生效变动，在途占用只影响可用量，单位成本按移动加权平均逐笔更新。
 * 数据来源：wmsApi.getInventoryList。
 */
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { wmsApi, storeApi } from '@/api'
import PageHeader from '@/components/PageHeader.vue'
import ContentCard from '@/components/ContentCard.vue'
import FilterBar from '@/components/FilterBar.vue'
import { fetchAllPages } from '@/utils/fetchAll'
import { formatDateTimeMinute } from '@/utils/date'
import { formatMoney, formatQty, formatUnitPrice } from '@/utils/format'
import { useDict } from '@/utils/dict'

interface WmsInventory {
  id?: number
  storeId?: number
  storeName?: string
  productId?: number
  productCode?: string
  productName?: string
  specification?: string
  unit?: string
  batchNo?: string
  expiryDate?: string
  daysToExpiry?: number
  expiryStatus?: 'expired' | 'expiring' | 'normal'
  quantity?: number
  lockedQty?: number
  availableQty?: number
  unitCost?: number
  amount?: number
  updateTime?: string
}

/** 库存列表查询参数 */
interface InventoryQuery {
  pageNum: number
  pageSize: number
  storeId?: number
  keyword?: string
  batchNo?: string
}

const { getDictLabel } = useDict()
const router = useRouter()

const loading = ref(false)
const total = ref(0)
const tableData = ref<WmsInventory[]>([])
const storeList = ref<Array<{ id: number; storeName: string }>>([])

const pageParam = reactive({ pageNum: 1, pageSize: 10 })
const filter = reactive<{ storeId?: number; keyword: string; batchNo: string }>({
  storeId: undefined,
  keyword: '',
  batchNo: ''
})

/** 请求序号：连续筛选/翻页时只采用最后一次请求的结果，避免旧响应覆盖新条件 */
let fetchSeq = 0

const expiryLabel = (row: WmsInventory) => (row.daysToExpiry === 0 ? '今日到期' : `剩 ${row.daysToExpiry} 天`)

const fetchData = async () => {
  const seq = ++fetchSeq
  loading.value = true
  try {
    const params: InventoryQuery = { ...pageParam }
    if (filter.storeId) params.storeId = filter.storeId
    if (filter.keyword) params.keyword = filter.keyword.trim()
    if (filter.batchNo) params.batchNo = filter.batchNo.trim()
    const res = await wmsApi.getInventoryList(params) as { records?: WmsInventory[]; total?: number } | null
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
  Object.assign(filter, { storeId: undefined, keyword: '', batchNo: '' })
  pageParam.pageNum = 1
  fetchData()
}

/** 跳到流水页并按当前行过滤，账实核对时从库存行直接追变动 */
const goLog = (row: WmsInventory) => {
  router.push({
    path: '/wms/log',
    query: { productId: row.productId, productName: row.productName, storeId: row.storeId }
  })
}

onMounted(() => {
  fetchData()
  fetchStoreList()
})
</script>
