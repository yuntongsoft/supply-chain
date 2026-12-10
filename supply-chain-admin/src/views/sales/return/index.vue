<template>
  <div class="sale-return-page">
    <PageHeader title="销售退货" description="按原销售明细登记退货：退款按原行净额单价，成本按原行成本冲减，库存按原成本回补" />

    <ContentCard>
      <FilterBar>
        <el-select v-model="filter.storeId" placeholder="全部门店" clearable filterable style="width: 170px">
          <el-option v-for="item in storeList" :key="item.id" :label="item.storeName" :value="item.id" />
        </el-select>
        <el-input
          v-model="filter.keyword"
          placeholder="退货单号 / 销售单号"
          clearable
          style="width: 200px"
          @keyup.enter="handleSearch"
        />
        <el-select v-model="filter.status" placeholder="状态" clearable style="width: 110px">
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
          start-placeholder="退货时间起"
          end-placeholder="退货时间止"
          style="max-width: 320px"
          format="YYYY-MM-DD HH:mm"
          value-format="YYYY-MM-DD HH:mm:ss"
        />
        <template #extra>
          <el-button type="primary" :loading="loading" @click="handleSearch">查询</el-button>
          <el-button @click="resetFilter">重置</el-button>
        </template>
      </FilterBar>

      <div class="table-toolbar">
        <div class="toolbar-left">
          <el-button v-permission="'saleReturn:create'" type="primary" @click="openCreate">登记退货</el-button>
        </div>
      </div>

      <el-table :data="tableData" v-loading="loading" border stripe>
        <el-table-column type="index" label="序号" width="56" align="center" />
        <el-table-column prop="returnNo" label="退货单号" min-width="180" show-overflow-tooltip />
        <el-table-column prop="saleNo" label="原销售单号" min-width="180" show-overflow-tooltip />
        <el-table-column prop="storeName" label="门店" min-width="130" show-overflow-tooltip />
        <el-table-column label="退款金额(元)" min-width="110" align="right">
          <template #default="{ row }">{{ formatMoney(row.refundAmount) }}</template>
        </el-table-column>
        <el-table-column label="冲减成本(元)" min-width="110" align="right">
          <template #default="{ row }">{{ formatMoney(row.totalCostAmount) }}</template>
        </el-table-column>
        <el-table-column label="状态" width="90" align="center">
          <template #default="{ row }">
            <el-tag :type="row.status === '1' ? 'info' : 'warning'" size="small">
              {{ getDictLabel('sale_status', row.status) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="退货时间" min-width="150" align="center">
          <template #default="{ row }">{{ formatDateTimeMinute(row.returnTime) || '-' }}</template>
        </el-table-column>
        <el-table-column label="操作" width="140" fixed="right" align="center">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="showDetail(row)">详情</el-button>
            <el-button
              v-if="row.status === '0'"
              v-permission="'saleReturn:cancel'"
              link
              type="danger"
              size="small"
              @click="handleCancel(row)"
            >作废</el-button>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty :image-size="80" description="暂无销售退货单" />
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

    <!-- 登记退货 -->
    <el-dialog v-model="createVisible" title="登记销售退货" width="1000px" destroy-on-close>
      <el-form :model="createForm" label-width="110px">
        <el-form-item label="退货门店" required>
          <el-select v-model="createForm.storeId" placeholder="请选择门店" filterable style="width: 260px" @change="resetSaleOrder">
            <el-option v-for="item in storeList" :key="item.id" :label="item.storeName" :value="item.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="原销售单" required>
          <RemoteSelect
            v-model="createForm.saleOrderId"
            :fetch-data="fetchSaleOptions"
            label-key="saleLabel"
            value-key="id"
            placeholder="按销售单号搜索"
            width="320px"
            @change="loadSaleItems"
          />
        </el-form-item>
        <el-form-item label="退货时间">
          <el-date-picker
            v-model="createForm.returnTime"
            type="datetime"
            placeholder="留空取当前时间"
            format="YYYY-MM-DD HH:mm:ss"
            value-format="YYYY-MM-DD HH:mm:ss"
            style="width: 260px"
          />
          <span class="form-tip">毛利按该时间归期，不得早于原销售时间，也不能晚于当前时间</span>
        </el-form-item>

        <el-form-item label="退货明细" required>
          <div class="items-block">
            <el-table :data="returnRows" border size="small">
              <el-table-column type="index" label="序号" width="52" align="center" />
              <el-table-column prop="productName" label="商品名称" min-width="160" show-overflow-tooltip />
              <el-table-column prop="specification" label="规格" min-width="90" show-overflow-tooltip />
              <el-table-column label="单位" width="70" align="center">
                <template #default="{ row }">{{ row.unit ? getDictLabel('product_unit', row.unit) : '-' }}</template>
              </el-table-column>
              <el-table-column label="销售数量" width="90" align="right">
                <template #default="{ row }">{{ formatQty(row.qty) }}</template>
              </el-table-column>
              <el-table-column label="已退" width="80" align="right">
                <template #default="{ row }">{{ formatQty(row.returnedQty) }}</template>
              </el-table-column>
              <el-table-column label="可退" width="80" align="right">
                <template #default="{ row }">{{ formatQty(row.remainingQty) }}</template>
              </el-table-column>
              <el-table-column label="本次退货" width="130" align="center">
                <template #default="{ row }">
                  <el-input-number v-model="row.returnQty" :min="0" :max="row.remainingQty" :precision="2" :controls="false" size="small" style="width: 100px" />
                </template>
              </el-table-column>
              <el-table-column label="原净额单价(元)" width="120" align="right">
                <template #default="{ row }">{{ formatUnitPrice(row.refundPrice) }}</template>
              </el-table-column>
              <template #empty>
                <el-empty :image-size="60" description="请选择原销售单后加载可退明细" />
              </template>
            </el-table>
            <div class="items-hint">累计退货数量不得超过原销售数量；整行退完按原行金额收口，避免分位尾差</div>
          </div>
        </el-form-item>

        <el-form-item label="退货原因">
          <el-input v-model="createForm.reason" maxlength="100" placeholder="如：质量问题、顾客退货" style="width: 320px" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="createForm.remark" type="textarea" :rows="2" maxlength="200" show-word-limit placeholder="选填" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="createVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="handleCreate">提交</el-button>
      </template>
    </el-dialog>

    <!-- 详情 -->
    <el-dialog v-model="detailVisible" title="销售退货详情" width="1000px" destroy-on-close>
      <el-descriptions :column="3" border class="return-detail">
        <el-descriptions-item label="退货单号">{{ current.returnNo || '-' }}</el-descriptions-item>
        <el-descriptions-item label="原销售单号">{{ current.saleNo || '-' }}</el-descriptions-item>
        <el-descriptions-item label="门店">{{ current.storeName || '-' }}</el-descriptions-item>
        <el-descriptions-item label="状态">
          <el-tag :type="current.status === '1' ? 'info' : 'warning'" size="small">
            {{ getDictLabel('sale_status', current.status || '') }}
          </el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="退货时间">{{ formatDateTimeMinute(current.returnTime) || '-' }}</el-descriptions-item>
        <el-descriptions-item label="退款金额">{{ formatMoney(current.refundAmount) }}</el-descriptions-item>
        <el-descriptions-item label="冲减成本">{{ formatMoney(current.totalCostAmount) }}</el-descriptions-item>
        <el-descriptions-item label="退货毛利">{{ formatMoney(refundProfit) }}</el-descriptions-item>
        <el-descriptions-item label="登记人">{{ current.operatorName || '-' }}</el-descriptions-item>
        <el-descriptions-item label="登记时间">{{ formatDateTimeMinute(current.createTime) || '-' }}</el-descriptions-item>
        <el-descriptions-item label="作废时间">{{ formatDateTimeMinute(current.voidTime) || '-' }}</el-descriptions-item>
        <el-descriptions-item label="退货原因">{{ current.reason || '-' }}</el-descriptions-item>
        <el-descriptions-item label="备注" :span="3">{{ current.remark || '-' }}</el-descriptions-item>
      </el-descriptions>

      <el-table :data="current.items || []" border stripe size="small" class="return-items">
        <el-table-column type="index" label="序号" width="56" align="center" />
        <el-table-column prop="productCode" label="商品编码" min-width="110" show-overflow-tooltip />
        <el-table-column prop="productName" label="商品名称" min-width="150" show-overflow-tooltip />
        <el-table-column label="单位" width="70" align="center">
          <template #default="{ row }">{{ getDictLabel('product_unit', row.unit) }}</template>
        </el-table-column>
        <el-table-column label="退货数量" width="90" align="right">
          <template #default="{ row }">{{ formatQty(row.qty) }}</template>
        </el-table-column>
        <el-table-column label="退款单价" width="100" align="right">
          <template #default="{ row }">{{ formatUnitPrice(row.refundPrice) }}</template>
        </el-table-column>
        <el-table-column label="退款金额" width="100" align="right">
          <template #default="{ row }">{{ formatMoney(row.refundAmount) }}</template>
        </el-table-column>
        <el-table-column label="成本单价" width="100" align="right">
          <template #default="{ row }">{{ formatUnitPrice(row.costUnit) }}</template>
        </el-table-column>
        <el-table-column label="冲减成本" width="100" align="right">
          <template #default="{ row }">{{ formatMoney(row.costAmount) }}</template>
        </el-table-column>
        <template #empty>
          <el-empty :image-size="60" description="暂无退货明细" />
        </template>
      </el-table>

      <template #footer>
        <el-button
          v-if="current.status === '0'"
          v-permission="'saleReturn:cancel'"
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
 * 销售退货页：总部按原销售单登记退货，只允许退原销售明细，累计退量由后端校验。
 * 作废只限当日与次日，退回的货按当前均价重新出库。
 * 数据来源：saleApi.getReturnList / getReturnDetail / createReturn / cancelReturn 与 getOrderList / getOrderDetail。
 */
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { saleApi, storeApi } from '@/api'
import PageHeader from '@/components/PageHeader.vue'
import ContentCard from '@/components/ContentCard.vue'
import FilterBar from '@/components/FilterBar.vue'
import RemoteSelect from '@/components/RemoteSelect.vue'
import { fetchAllPages } from '@/utils/fetchAll'
import { formatDateTimeMinute } from '@/utils/date'
import { formatMoney, formatQty, formatUnitPrice } from '@/utils/format'
import { useDict } from '@/utils/dict'

interface ReturnItem {
  id?: number
  saleItemId?: number
  productId?: number
  productCode?: string
  productName?: string
  specification?: string
  unit?: string
  qty?: number
  refundPrice?: number
  refundAmount?: number
  costUnit?: number
  costAmount?: number
  remark?: string
}

interface SaleReturnOrder {
  id?: number
  returnNo?: string
  storeId?: number
  storeName?: string
  saleOrderId?: number
  saleNo?: string
  returnTime?: string
  status?: string
  totalQty?: number
  refundAmount?: number
  totalCostAmount?: number
  reason?: string
  operatorName?: string
  createTime?: string
  voidTime?: string
  remark?: string
  items?: ReturnItem[]
}

interface SaleItem {
  id: number
  productId: number
  productName?: string
  specification?: string
  unit?: string
  qty?: number
  netAmount?: number
  returnedQty?: number
}

interface ReturnRow {
  saleItemId: number
  productName: string
  specification?: string
  unit?: string
  qty: number
  returnedQty: number
  remainingQty: number
  refundPrice: number
  returnQty?: number
}

interface ReturnQuery {
  pageNum: number
  pageSize: number
  storeId?: number
  keyword?: string
  status?: string
  startTime?: string
  endTime?: string
}

const { getDictLabel, getDictItems, getBuiltinDictItems } = useDict()

const loading = ref(false)
const submitting = ref(false)
const createVisible = ref(false)
const detailVisible = ref(false)
const total = ref(0)
const tableData = ref<SaleReturnOrder[]>([])
const storeList = ref<Array<{ id: number; storeName: string }>>([])
const current = reactive<SaleReturnOrder>({})
const returnRows = ref<ReturnRow[]>([])

const pageParam = reactive({ pageNum: 1, pageSize: 10 })
const filter = reactive<{ storeId?: number; keyword: string; status: string; dateRange: string[] }>({
  storeId: undefined,
  keyword: '',
  status: '',
  dateRange: []
})

const createForm = reactive<{
  storeId?: number
  saleOrderId?: number
  returnTime?: string
  reason: string
  remark: string
}>({ storeId: undefined, saleOrderId: undefined, returnTime: undefined, reason: '', remark: '' })

const statusOptions = computed(() => {
  const items = getDictItems('sale_status')
  return items && items.length ? items : getBuiltinDictItems('sale_status')
})

const refundProfit = computed(() => Number(current.refundAmount || 0) - Number(current.totalCostAmount || 0))

const buildParams = (): ReturnQuery => {
  const params: ReturnQuery = { ...pageParam }
  if (filter.storeId) params.storeId = filter.storeId
  if (filter.keyword) params.keyword = filter.keyword.trim()
  if (filter.status) params.status = filter.status
  if (filter.dateRange?.length === 2) {
    params.startTime = filter.dateRange[0]
    params.endTime = filter.dateRange[1]
  }
  return params
}

let fetchSeq = 0

const fetchData = async () => {
  const seq = ++fetchSeq
  loading.value = true
  try {
    const res = await saleApi.getReturnList(buildParams()) as { records?: SaleReturnOrder[]; total?: number } | null
    if (seq !== fetchSeq) return
    tableData.value = res?.records || []
    total.value = res?.total || 0
  } catch {
    // 错误提示由 request 拦截器统一弹出
  } finally {
    if (seq === fetchSeq) loading.value = false
  }
}

const fetchStoreList = async () => {
  try {
    storeList.value = await fetchAllPages<{ id: number; storeName: string }>((pageNum, pageSize) =>
      storeApi.getList({ pageNum, pageSize }) as Promise<{ records?: { id: number; storeName: string }[]; total?: number }>)
  } catch {
    storeList.value = []
  }
}

const fetchSaleOptions = async (params: { pageNum: number; pageSize: number; keyword: string }) => {
  if (!createForm.storeId) {
    return { records: [], total: 0 }
  }
  const res = await saleApi.getOrderList({
    pageNum: params.pageNum,
    pageSize: params.pageSize,
    keyword: params.keyword,
    storeId: createForm.storeId,
    status: '0'
  }) as { records?: Array<Record<string, string | number>>; total?: number }
  const records = (res.records || []).map((item) => ({
    ...item,
    saleLabel: `${item.saleNo}${item.storeName ? ` / ${item.storeName}` : ''}${item.netAmount != null ? ` / ${item.netAmount}元` : ''}`
  }))
  return { records, total: res.total || 0 }
}

/** 请求序号：快速切换原销售单时只采用最后一次请求的明细 */
let saleItemSeq = 0

const resetSaleOrder = () => {
  saleItemSeq++
  createForm.saleOrderId = undefined
  returnRows.value = []
}

const loadSaleItems = async () => {
  const seq = ++saleItemSeq
  returnRows.value = []
  if (!createForm.saleOrderId) return
  try {
    const res = await saleApi.getOrderDetail(createForm.saleOrderId) as { items?: SaleItem[] } | null
    if (seq !== saleItemSeq) return
    returnRows.value = (res?.items || [])
      .map((item) => {
        const soldQty = Number(item.qty || 0)
        const returnedQty = Number(item.returnedQty || 0)
        const remainingQty = Math.max(soldQty - returnedQty, 0)
        return {
          saleItemId: item.id,
          productName: item.productName || '',
          specification: item.specification,
          unit: item.unit,
          qty: soldQty,
          returnedQty,
          remainingQty,
          refundPrice: soldQty ? Number(item.netAmount || 0) / soldQty : 0,
          returnQty: undefined
        }
      })
      .filter((item) => item.remainingQty > 0)
  } catch {
    // 错误提示由 request 拦截器统一弹出
  }
}

const openCreate = () => {
  saleItemSeq++
  Object.assign(createForm, {
    storeId: undefined,
    saleOrderId: undefined,
    returnTime: undefined,
    reason: '',
    remark: ''
  })
  returnRows.value = []
  createVisible.value = true
}

const handleCreate = async () => {
  if (!createForm.saleOrderId) {
    ElMessage.warning('请选择原销售单')
    return
  }
  const items = returnRows.value
    .filter((row) => Number(row.returnQty) > 0)
    .map((row) => ({ saleItemId: row.saleItemId, qty: Number(row.returnQty) }))
  if (!items.length) {
    ElMessage.warning('请填写本次退货数量')
    return
  }
  submitting.value = true
  try {
    await saleApi.createReturn({
      saleOrderId: createForm.saleOrderId,
      returnTime: createForm.returnTime || undefined,
      reason: createForm.reason || undefined,
      remark: createForm.remark || undefined,
      items
    })
    ElMessage.success('退货单已登记，库存已回补')
    createVisible.value = false
    fetchData()
  } catch {
    // 超退等错误由拦截器提示
  } finally {
    submitting.value = false
  }
}

const handleCancel = async (row: SaleReturnOrder) => {
  if (!row.id) return
  try {
    await ElMessageBox.confirm(
      `作废后退货单 ${row.returnNo} 的货将重新出库，且无法恢复，是否继续？`,
      '作废退货单',
      { confirmButtonText: '确认作废', cancelButtonText: '取消', type: 'warning' }
    )
  } catch {
    return
  }
  try {
    await saleApi.cancelReturn(row.id)
    ElMessage.success('退货单已作废，库存已回滚')
    detailVisible.value = false
    fetchData()
  } catch {
    // 跨期或库存不足时由拦截器提示
  }
}

const showDetail = async (row: SaleReturnOrder) => {
  if (!row.id) return
  try {
    const res = await saleApi.getReturnDetail(row.id) as SaleReturnOrder
    Object.assign(current, res)
    detailVisible.value = true
  } catch {
    // 错误提示由 request 拦截器统一弹出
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
  Object.assign(filter, { storeId: undefined, keyword: '', status: '', dateRange: [] })
  pageParam.pageNum = 1
  fetchData()
}

onMounted(() => {
  fetchData()
  fetchStoreList()
})
</script>

<style scoped lang="scss">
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
}

.items-block {
  width: 100%;
}

.items-hint {
  margin-top: 8px;
  font-size: 12px;
  color: #8a94a6;
}

.form-tip {
  margin-left: 12px;
  font-size: 12px;
  color: #8a94a6;
}

.return-detail {
  margin-bottom: 16px;

  :deep(.el-descriptions__label) {
    width: 96px;
    font-weight: 600;
  }
}

.return-items {
  margin-top: 8px;
}
</style>
