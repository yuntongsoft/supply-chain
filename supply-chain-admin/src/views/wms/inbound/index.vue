<template>
  <div class="wms-inbound-page">
    <PageHeader title="入库单" description="门店确认收货后按「实收 − 破损」自动生成入库单并计入门店仓" />

    <ContentCard>
      <FilterBar>
        <el-select v-model="filter.storeId" placeholder="全部门店" clearable filterable style="width: 170px">
          <el-option v-for="item in storeList" :key="item.id" :label="item.storeName" :value="item.id" />
        </el-select>
        <el-input
          v-model="filter.keyword"
          placeholder="入库单号 / 来源单号"
          clearable
          style="width: 200px"
          @keyup.enter="handleSearch"
        />
        <el-select v-model="filter.inboundType" placeholder="入库类型" clearable style="width: 140px">
          <el-option
            v-for="item in inboundTypeOptions"
            :key="item.itemValue"
            :label="item.itemLabel"
            :value="item.itemValue"
          />
        </el-select>
        <el-select v-model="filter.status" placeholder="状态" clearable style="width: 120px">
          <el-option
            v-for="item in statusOptions"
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

      <el-table :data="tableData" v-loading="loading" border stripe>
        <el-table-column type="index" label="序号" width="56" align="center" />
        <el-table-column prop="inboundNo" label="入库单号" min-width="180" show-overflow-tooltip />
        <el-table-column prop="storeName" label="门店" min-width="130" show-overflow-tooltip />
        <el-table-column label="入库类型" min-width="110" align="center">
          <template #default="{ row }">
            <el-tag size="small" effect="plain">{{ getDictLabel('wms_inbound_type', row.inboundType) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="sourceNo" label="来源单号" min-width="170" show-overflow-tooltip />
        <el-table-column prop="supplierName" label="供应商" min-width="150" show-overflow-tooltip />
        <!-- 明细单位不统一（斤/箱/罐），跨行数量合计没有可比性，列表只给金额 -->
        <el-table-column label="入库金额(元)" min-width="120" align="right">
          <template #default="{ row }">{{ formatMoney(row.totalAmount) }}</template>
        </el-table-column>
        <el-table-column label="状态" width="100" align="center">
          <template #default="{ row }">
            <el-tag :type="getStatusTagType(WMS_INBOUND_STATUS_TAGS, row.status)" size="small">
              {{ getDictLabel('wms_inbound_status', row.status) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="入库时间" min-width="150" align="center">
          <template #default="{ row }">
            {{ formatDateTimeMinute(row.inboundTime) || (row.status === '0' ? '待收货' : '-') }}
          </template>
        </el-table-column>
        <el-table-column label="操作" width="130" fixed="right" align="center">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="showDetail(row)">详情</el-button>
            <el-button
              v-if="canCancel(row)"
              v-permission="'wmsInbound:cancel'"
              link
              type="danger"
              size="small"
              @click="handleCancel(row)"
            >作废</el-button>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty :image-size="80" description="暂无入库单" />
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

    <el-dialog v-model="detailVisible" title="入库单详情" width="1000px" destroy-on-close>
      <el-descriptions :column="3" border class="inbound-detail">
        <el-descriptions-item label="入库单号">{{ current.inboundNo || '-' }}</el-descriptions-item>
        <el-descriptions-item label="门店">{{ current.storeName || '-' }}</el-descriptions-item>
        <el-descriptions-item label="状态">
          <el-tag :type="getStatusTagType(WMS_INBOUND_STATUS_TAGS, current.status)" size="small">
            {{ getDictLabel('wms_inbound_status', current.status || '') }}
          </el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="入库类型">{{ getDictLabel('wms_inbound_type', current.inboundType || '') }}</el-descriptions-item>
        <el-descriptions-item label="来源单号">{{ current.sourceNo || '-' }}</el-descriptions-item>
        <el-descriptions-item label="供应商">{{ current.supplierName || '-' }}</el-descriptions-item>
        <el-descriptions-item label="明细项数">{{ current.items?.length ?? '-' }}</el-descriptions-item>
        <el-descriptions-item label="入库金额">{{ formatMoney(current.totalAmount) }}</el-descriptions-item>
        <el-descriptions-item label="入库时间">{{ formatDateTimeMinute(current.inboundTime) || '-' }}</el-descriptions-item>
        <el-descriptions-item label="登记时间">{{ formatDateTimeMinute(current.createTime) || '-' }}</el-descriptions-item>
        <el-descriptions-item label="操作人">{{ current.operatorName || '-' }}</el-descriptions-item>
        <el-descriptions-item label="备注" :span="2">{{ current.remark || '-' }}</el-descriptions-item>
      </el-descriptions>

      <el-table :data="current.items || []" border stripe size="small" class="inbound-items">
        <el-table-column type="index" label="序号" width="56" align="center" />
        <el-table-column prop="productCode" label="商品编码" min-width="110" show-overflow-tooltip />
        <el-table-column prop="productName" label="商品名称" min-width="150" show-overflow-tooltip />
        <el-table-column prop="specification" label="规格" min-width="100" show-overflow-tooltip />
        <el-table-column label="单位" width="70" align="center">
          <template #default="{ row }">{{ getDictLabel('product_unit', row.unit) }}</template>
        </el-table-column>
        <el-table-column :label="current.status === '0' ? '待收' : '应收'" width="80" align="right">
          <template #default="{ row }">{{ formatQty(row.expectedQty) }}</template>
        </el-table-column>
        <!-- 调拨入库待收货时收货数量由门店确认，这里不展示实收/合格等终态数据 -->
        <template v-if="current.status !== '0'">
          <el-table-column label="实收" width="80" align="right">
            <template #default="{ row }">{{ formatQty(row.receivedQty) }}</template>
          </el-table-column>
          <el-table-column label="合格入库" width="90" align="right">
            <template #default="{ row }">{{ formatQty(row.qualifiedQty) }}</template>
          </el-table-column>
          <el-table-column label="破损" width="80" align="right">
            <template #default="{ row }">
              <span :class="{ 'text-danger': Number(row.damagedQty) > 0 }">{{ formatQty(row.damagedQty) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="短缺" width="80" align="right">
            <template #default="{ row }">
              <span :class="{ 'text-warning': Number(row.shortageQty) > 0 }">{{ formatQty(row.shortageQty) }}</span>
            </template>
          </el-table-column>
        </template>
        <el-table-column label="单价(元)" width="100" align="right">
          <template #default="{ row }">{{ formatUnitPrice(row.unitPrice) }}</template>
        </el-table-column>
        <el-table-column label="金额(元)" width="110" align="right">
          <template #default="{ row }">{{ formatMoney(row.amount) }}</template>
        </el-table-column>
        <template #empty>
          <el-empty :image-size="60" description="暂无入库明细" />
        </template>
      </el-table>

      <template #footer>
        <el-button
          v-if="canCancel(current)"
          v-permission="'wmsInbound:cancel'"
          type="danger"
          @click="handleCancel(current)"
        >作废</el-button>
        <el-button @click="detailVisible = false">关闭</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
/**
 * 入库单页：查看门店收货自动生成的入库单与明细。
 * 单据由收货确认写入，本页不提供新建/审核；已入库单据支持作废，按合格入库数量反向冲销库存。
 * 数据来源：wmsApi.getInboundList、wmsApi.getInboundDetail、wmsApi.cancelInbound。
 */
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { wmsApi, storeApi } from '@/api'
import PageHeader from '@/components/PageHeader.vue'
import ContentCard from '@/components/ContentCard.vue'
import FilterBar from '@/components/FilterBar.vue'
import { fetchAllPages } from '@/utils/fetchAll'
import { formatDateTimeMinute } from '@/utils/date'
import { formatMoney, formatQty, formatUnitPrice } from '@/utils/format'
import { useDict } from '@/utils/dict'
import { WMS_INBOUND_STATUS_TAGS, getStatusTagType } from '@/utils/status'

interface WmsInboundItem {
  id?: number
  productCode?: string
  productName?: string
  specification?: string
  unit?: string
  expectedQty?: number
  receivedQty?: number
  qualifiedQty?: number
  damagedQty?: number
  shortageQty?: number
  unitPrice?: number
  amount?: number
}

interface WmsInboundOrder {
  id?: number
  inboundNo?: string
  storeId?: number
  storeName?: string
  inboundType?: string
  sourceNo?: string
  supplierName?: string
  totalAmount?: number
  inboundTime?: string
  createTime?: string
  status?: string
  operatorName?: string
  remark?: string
  items?: WmsInboundItem[]
}

/** 入库单查询参数 */
interface InboundQuery {
  pageNum: number
  pageSize: number
  storeId?: number
  keyword?: string
  inboundType?: string
  status?: string
  startTime?: string
  endTime?: string
}

const route = useRoute()
const { getDictLabel, getDictItems, getBuiltinDictItems } = useDict()

const loading = ref(false)
const detailVisible = ref(false)
const total = ref(0)
const tableData = ref<WmsInboundOrder[]>([])
const storeList = ref<Array<{ id: number; storeName: string }>>([])
const current = reactive<WmsInboundOrder>({})

const pageParam = reactive({ pageNum: 1, pageSize: 10 })
const filter = reactive<{
  storeId?: number
  keyword: string
  inboundType: string
  status: string
  dateRange: string[]
}>({ storeId: undefined, keyword: '', inboundType: '', status: '', dateRange: [] })

/** 后端字典未建分类时用内置兜底渲染筛选项，否则下拉只剩「全部」 */
const dictOptions = (category: string) => computed(() => {
  const items = getDictItems(category)
  return items && items.length ? items : getBuiltinDictItems(category)
})

const inboundTypeOptions = dictOptions('wms_inbound_type')
const statusOptions = dictOptions('wms_inbound_status')

const buildParams = (): InboundQuery => {
  const params: InboundQuery = { ...pageParam }
  if (filter.storeId) params.storeId = filter.storeId
  if (filter.keyword) params.keyword = filter.keyword.trim()
  if (filter.inboundType) params.inboundType = filter.inboundType
  if (filter.status) params.status = filter.status
  if (filter.dateRange?.length === 2) {
    params.startTime = filter.dateRange[0]
    params.endTime = filter.dateRange[1]
  }
  return params
}

/** 请求序号：连续筛选/翻页时只采用最后一次请求的结果，避免旧响应覆盖新条件 */
let fetchSeq = 0

const fetchData = async () => {
  const seq = ++fetchSeq
  loading.value = true
  try {
    const res = await wmsApi.getInboundList(buildParams()) as { records?: WmsInboundOrder[]; total?: number } | null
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
  Object.assign(filter, { storeId: undefined, keyword: '', inboundType: '', status: '', dateRange: [] })
  pageParam.pageNum = 1
  fetchData()
}

/** 调拨入库的数量随调拨单入账，单据级作废会破坏在途对应，库存差异走盘点 */
const canCancel = (row: WmsInboundOrder) => row.status === '2' && row.inboundType !== '4'

const handleCancel = async (row: WmsInboundOrder) => {
  if (!row.id) return
  try {
    await ElMessageBox.confirm(
      `作废后将按合格入库数量反向冲销库存，入库单 ${row.inboundNo} 无法恢复，是否继续？`,
      '作废入库单',
      { confirmButtonText: '确认作废', cancelButtonText: '取消', type: 'warning' }
    )
  } catch {
    return
  }
  try {
    await wmsApi.cancelInbound(row.id)
    ElMessage.success('入库单已作废，库存已冲销')
    detailVisible.value = false
    fetchData()
  } catch {
    // 库存已被出库或占用于在途时后端拦截，错误提示由 request 拦截器统一弹出
  }
}

/** 列表接口不返回明细，详情单独拉一次 */
const showDetail = async (row: WmsInboundOrder) => {
  if (!row.id) return
  try {
    const res = await wmsApi.getInboundDetail(row.id) as WmsInboundOrder
    Object.assign(current, res)
    detailVisible.value = true
  } catch {
    // 错误提示由 request 拦截器统一弹出
  }
}

onMounted(() => {
  // 首页看板的「待收货入库单」卡片按 ?status= 下钻，落点要与卡片同一筛选
  const statusParam = route.query.status as string
  if (statusParam) filter.status = statusParam
  fetchData()
  fetchStoreList()
})
</script>

<style scoped lang="scss">
.inbound-detail {
  margin-bottom: 16px;

  :deep(.el-descriptions__label) {
    width: 96px;
    font-weight: 600;
  }
}

.inbound-items {
  margin-top: 8px;
}

.text-danger {
  color: #f04438;
}

.text-warning {
  color: #f79009;
}
</style>
