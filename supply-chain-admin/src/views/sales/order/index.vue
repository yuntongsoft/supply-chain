<template>
  <div class="sale-order-page">
    <PageHeader title="销售单" description="门店手工补录或总部代登记销售，提交即扣减门店仓库存；成本按出库时点移动加权均价快照，供毛利分析归集" />

    <ContentCard>
      <FilterBar>
        <el-select v-model="filter.storeId" placeholder="全部门店" clearable filterable style="width: 170px">
          <el-option v-for="item in storeList" :key="item.id" :label="item.storeName" :value="item.id" />
        </el-select>
        <el-input
          v-model="filter.keyword"
          placeholder="销售单号 / 外部单号"
          clearable
          style="width: 200px"
          @keyup.enter="handleSearch"
        />
        <el-select v-model="filter.sourceType" placeholder="来源" clearable style="width: 130px">
          <el-option
            v-for="item in sourceOptions"
            :key="item.itemValue"
            :label="item.itemLabel"
            :value="item.itemValue"
          />
        </el-select>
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
          start-placeholder="销售时间起"
          end-placeholder="销售时间止"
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
          <el-button v-permission="'saleOrder:create'" type="primary" @click="openCreate">登记销售单</el-button>
          <el-upload
            v-permission="'saleOrder:import'"
            class="import-upload"
            accept=".xls,.xlsx"
            :show-file-list="false"
            :http-request="handleImport"
          >
            <el-button :loading="importing">Excel 导入</el-button>
          </el-upload>
          <span class="toolbar-tip">导入列序：外部单号 / 门店编码 / 销售时间 / 商品编码 / 数量 / 成交单价 / 行折扣 / 整单折扣 / 备注；整批事务，任一行校验失败或库存不足则整批不入库</span>
        </div>
      </div>

      <el-table :data="tableData" v-loading="loading" border stripe>
        <el-table-column type="index" label="序号" width="56" align="center" />
        <el-table-column prop="saleNo" label="销售单号" min-width="180" show-overflow-tooltip />
        <el-table-column prop="storeName" label="门店" min-width="130" show-overflow-tooltip />
        <el-table-column label="来源" width="100" align="center">
          <template #default="{ row }">
            <el-tag size="small" effect="plain">{{ getDictLabel('sale_source_type', row.sourceType) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="externalNo" label="外部单号" min-width="140" show-overflow-tooltip>
          <template #default="{ row }">{{ row.externalNo || '-' }}</template>
        </el-table-column>
        <el-table-column label="净销售额(元)" min-width="110" align="right">
          <template #default="{ row }">{{ formatMoney(row.netAmount) }}</template>
        </el-table-column>
        <el-table-column label="折扣(元)" width="100" align="right">
          <template #default="{ row }">{{ formatMoney(row.discountAmount) }}</template>
        </el-table-column>
        <el-table-column label="状态" width="90" align="center">
          <template #default="{ row }">
            <el-tag :type="row.status === '1' ? 'info' : 'success'" size="small">
              {{ getDictLabel('sale_status', row.status) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="销售时间" min-width="150" align="center">
          <template #default="{ row }">{{ formatDateTimeMinute(row.saleTime) || '-' }}</template>
        </el-table-column>
        <el-table-column label="操作" width="140" fixed="right" align="center">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="showDetail(row)">详情</el-button>
            <el-button
              v-if="row.status === '0'"
              v-permission="'saleOrder:cancel'"
              link
              type="danger"
              size="small"
              @click="handleCancel(row)"
            >作废</el-button>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty :image-size="80" description="暂无销售单" />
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

    <!-- 登记销售单 -->
    <el-dialog v-model="createVisible" title="登记销售单" width="1000px" destroy-on-close>
      <el-form :model="createForm" label-width="96px">
        <el-form-item label="销售门店" required>
          <el-select v-model="createForm.storeId" placeholder="请选择门店" filterable style="width: 260px">
            <el-option v-for="item in storeList" :key="item.id" :label="item.storeName" :value="item.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="销售时间">
          <el-date-picker
            v-model="createForm.saleTime"
            type="datetime"
            placeholder="留空取当前时间，补录按实际成交时间填写"
            format="YYYY-MM-DD HH:mm:ss"
            value-format="YYYY-MM-DD HH:mm:ss"
            style="width: 260px"
          />
          <span class="form-tip">毛利按该时间归期，补录历史交易务必填真实成交时间</span>
        </el-form-item>

        <el-form-item label="销售明细" required>
          <div class="items-block">
            <el-table :data="createForm.items" border size="small">
              <el-table-column type="index" label="序号" width="52" align="center" />
              <el-table-column label="商品" min-width="220">
                <template #default="{ row }">
                  <RemoteSelect
                    v-model="row.productId"
                    :fetch-data="fetchProductOptions"
                    label-key="productLabel"
                    value-key="id"
                    placeholder="搜索商品名称或编码"
                    :initial-label="row.productName"
                    @change="(val: unknown, option: Record<string, unknown> | undefined) => onProductChange(row, option)"
                  />
                </template>
              </el-table-column>
              <el-table-column label="单位" width="72" align="center">
                <template #default="{ row }">{{ row.unit ? getDictLabel('product_unit', row.unit) : '-' }}</template>
              </el-table-column>
              <el-table-column label="数量" width="110" align="center">
                <template #default="{ row }">
                  <el-input-number v-model="row.qty" :min="0" :precision="2" :controls="false" size="small" style="width: 90px" />
                </template>
              </el-table-column>
              <el-table-column label="成交单价(元)" width="120" align="center">
                <template #default="{ row }">
                  <el-input-number v-model="row.salePrice" :min="0" :precision="4" :controls="false" size="small" style="width: 96px" />
                </template>
              </el-table-column>
              <el-table-column label="行折扣(元)" width="110" align="center">
                <template #default="{ row }">
                  <el-input-number v-model="row.discountAmount" :min="0" :precision="2" :controls="false" size="small" style="width: 88px" />
                </template>
              </el-table-column>
              <el-table-column label="行金额(元)" width="100" align="right">
                <template #default="{ row }">{{ formatMoney(lineNet(row)) }}</template>
              </el-table-column>
              <el-table-column label="操作" width="60" align="center">
                <template #default="{ $index }">
                  <el-button link type="danger" size="small" @click="createForm.items.splice($index, 1)">移除</el-button>
                </template>
              </el-table-column>
            </el-table>
            <el-button size="small" class="add-row" @click="addItemRow">添加一行</el-button>
            <div class="items-hint">成交单价留空取商品参考价；行折扣不能超过折前金额</div>
          </div>
        </el-form-item>

        <el-form-item label="整单折扣">
          <el-input-number v-model="createForm.discountAmount" :min="0" :precision="2" :controls="false" style="width: 160px" />
          <span class="form-tip">按行净额比例摊到明细，小数部分差额按从大到小逐分补齐</span>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="createForm.remark" type="textarea" :rows="2" maxlength="200" show-word-limit placeholder="选填" />
        </el-form-item>
      </el-form>
      <div class="submit-tip">提交后立即按明细扣减门店仓库存，任一行库存不足整单失败</div>
      <template #footer>
        <el-button @click="createVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="handleCreate">提交</el-button>
      </template>
    </el-dialog>

    <!-- 导入结果 -->
    <el-dialog v-model="importVisible" title="导入结果" width="760px" destroy-on-close>
      <el-descriptions :column="4" border class="import-summary">
        <el-descriptions-item label="数据行数">{{ importResult.totalRows }}</el-descriptions-item>
        <el-descriptions-item label="导入单数">{{ importResult.importedOrders }}</el-descriptions-item>
        <el-descriptions-item label="导入行数">{{ importResult.importedRows }}</el-descriptions-item>
        <el-descriptions-item label="重复跳过">{{ importResult.skippedOrders }}</el-descriptions-item>
      </el-descriptions>
      <el-table v-if="importResult.errors.length" :data="importResult.errors" border size="small" max-height="320">
        <el-table-column prop="rowNum" label="行号" width="70" align="center" />
        <el-table-column prop="externalNo" label="外部单号" min-width="130" show-overflow-tooltip />
        <el-table-column prop="productCode" label="商品编码" min-width="110" show-overflow-tooltip />
        <el-table-column prop="message" label="失败原因" min-width="240" show-overflow-tooltip />
      </el-table>
      <template #footer>
        <el-button type="primary" @click="importVisible = false">知道了</el-button>
      </template>
    </el-dialog>

    <!-- 详情 -->
    <el-dialog v-model="detailVisible" title="销售单详情" width="1000px" destroy-on-close>
      <el-descriptions :column="3" border class="sale-detail">
        <el-descriptions-item label="销售单号">{{ current.saleNo || '-' }}</el-descriptions-item>
        <el-descriptions-item label="门店">{{ current.storeName || '-' }}</el-descriptions-item>
        <el-descriptions-item label="状态">
          <el-tag :type="current.status === '1' ? 'info' : 'success'" size="small">
            {{ getDictLabel('sale_status', current.status || '') }}
          </el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="来源">{{ getDictLabel('sale_source_type', current.sourceType || '') }}</el-descriptions-item>
        <el-descriptions-item label="外部单号">{{ current.externalNo || '-' }}</el-descriptions-item>
        <el-descriptions-item label="销售时间">{{ formatDateTimeMinute(current.saleTime) || '-' }}</el-descriptions-item>
        <el-descriptions-item label="折前金额">{{ formatMoney(current.grossAmount) }}</el-descriptions-item>
        <el-descriptions-item label="折扣">{{ formatMoney(current.discountAmount) }}</el-descriptions-item>
        <el-descriptions-item label="净销售额">{{ formatMoney(current.netAmount) }}</el-descriptions-item>
        <el-descriptions-item label="销售成本">{{ formatMoney(current.totalCostAmount) }}</el-descriptions-item>
        <el-descriptions-item label="毛利">{{ formatMoney(grossProfit) }}</el-descriptions-item>
        <el-descriptions-item label="毛利率">{{ grossProfitRate }}</el-descriptions-item>
        <el-descriptions-item label="登记人">{{ current.operatorName || '-' }}</el-descriptions-item>
        <el-descriptions-item label="登记时间">{{ formatDateTimeMinute(current.createTime) || '-' }}</el-descriptions-item>
        <el-descriptions-item label="作废时间">{{ formatDateTimeMinute(current.voidTime) || '-' }}</el-descriptions-item>
        <el-descriptions-item v-if="current.status === '1'" label="作废人">{{ current.voidName || '-' }}</el-descriptions-item>
        <el-descriptions-item v-if="current.status === '1'" label="作废原因">{{ current.voidReason || '-' }}</el-descriptions-item>
        <el-descriptions-item label="备注" :span="3">{{ current.remark || '-' }}</el-descriptions-item>
      </el-descriptions>

      <el-table :data="current.items || []" border stripe size="small" class="sale-items">
        <el-table-column type="index" label="序号" width="56" align="center" />
        <el-table-column prop="productCode" label="商品编码" min-width="110" show-overflow-tooltip />
        <el-table-column prop="productName" label="商品名称" min-width="150" show-overflow-tooltip />
        <el-table-column label="单位" width="70" align="center">
          <template #default="{ row }">{{ getDictLabel('product_unit', row.unit) }}</template>
        </el-table-column>
        <el-table-column label="数量" width="90" align="right">
          <template #default="{ row }">{{ formatQty(row.qty) }}</template>
        </el-table-column>
        <el-table-column label="成交单价" width="100" align="right">
          <template #default="{ row }">{{ formatMoney(row.salePrice) }}</template>
        </el-table-column>
        <el-table-column label="行折扣" width="90" align="right">
          <template #default="{ row }">{{ formatMoney(row.discountAmount) }}</template>
        </el-table-column>
        <el-table-column label="净销售额" width="100" align="right">
          <template #default="{ row }">{{ formatMoney(row.netAmount) }}</template>
        </el-table-column>
        <el-table-column label="成本单价" width="100" align="right">
          <template #default="{ row }">{{ formatMoney(row.costUnit) }}</template>
        </el-table-column>
        <el-table-column label="成本金额" width="100" align="right">
          <template #default="{ row }">{{ formatMoney(row.costAmount) }}</template>
        </el-table-column>
        <el-table-column label="已退数量" width="90" align="right">
          <template #default="{ row }">{{ formatQty(row.returnedQty) }}</template>
        </el-table-column>
        <template #empty>
          <el-empty :image-size="60" description="暂无销售明细" />
        </template>
      </el-table>

      <template #footer>
        <el-button
          v-if="current.status === '0'"
          v-permission="'saleOrder:cancel'"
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
 * 销售单页：总部代登记补录与 Excel 导入，跨门店查看销售明细与成本快照。
 * 登记即出库、无审核；作废只改状态并按明细回滚库存，仅限当日与次日。
 * 数据来源：saleApi.getOrderList / getOrderDetail / createOrder / importOrders / cancelOrder。
 */
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type UploadRequestOptions } from 'element-plus'
import { productApi, saleApi, storeApi } from '@/api'
import PageHeader from '@/components/PageHeader.vue'
import ContentCard from '@/components/ContentCard.vue'
import FilterBar from '@/components/FilterBar.vue'
import RemoteSelect from '@/components/RemoteSelect.vue'
import { fetchAllPages } from '@/utils/fetchAll'
import { formatDateTimeMinute } from '@/utils/date'
import { formatMoney, formatQty } from '@/utils/format'
import { useDict } from '@/utils/dict'

interface SaleItem {
  id?: number
  productId?: number
  productCode?: string
  productName?: string
  specification?: string
  unit?: string
  qty?: number
  salePrice?: number
  discountAmount?: number
  netAmount?: number
  costUnit?: number
  costAmount?: number
  returnedQty?: number
  remark?: string
}

interface SaleOrder {
  id?: number
  saleNo?: string
  storeId?: number
  storeName?: string
  saleTime?: string
  sourceType?: string
  externalNo?: string
  status?: string
  totalQty?: number
  grossAmount?: number
  discountAmount?: number
  netAmount?: number
  totalCostAmount?: number
  operatorName?: string
  createTime?: string
  voidTime?: string
  voidName?: string
  voidReason?: string
  remark?: string
  items?: SaleItem[]
}

interface ItemRow {
  productId?: number
  productName: string
  unit?: string
  qty?: number
  salePrice?: number
  discountAmount?: number
}

interface SaleQuery {
  pageNum: number
  pageSize: number
  storeId?: number
  keyword?: string
  sourceType?: string
  status?: string
  startTime?: string
  endTime?: string
}

interface ImportResult {
  totalRows: number
  importedOrders: number
  importedRows: number
  skippedOrders: number
  errors: Array<{ rowNum: number; externalNo: string; productCode: string; message: string }>
}

const { getDictLabel, getDictItems, getBuiltinDictItems } = useDict()

const loading = ref(false)
const submitting = ref(false)
const importing = ref(false)
const createVisible = ref(false)
const detailVisible = ref(false)
const importVisible = ref(false)
const total = ref(0)
const tableData = ref<SaleOrder[]>([])
const storeList = ref<Array<{ id: number; storeName: string }>>([])
const current = reactive<SaleOrder>({})
const importResult = reactive<ImportResult>({ totalRows: 0, importedOrders: 0, importedRows: 0, skippedOrders: 0, errors: [] })

const pageParam = reactive({ pageNum: 1, pageSize: 10 })
const filter = reactive<{
  storeId?: number
  keyword: string
  sourceType: string
  status: string
  dateRange: string[]
}>({ storeId: undefined, keyword: '', sourceType: '', status: '', dateRange: [] })

const createForm = reactive<{
  storeId?: number
  saleTime?: string
  discountAmount?: number
  remark: string
  items: ItemRow[]
}>({ storeId: undefined, saleTime: undefined, discountAmount: undefined, remark: '', items: [] })

const dictOptions = (category: string) => computed(() => {
  const items = getDictItems(category)
  return items && items.length ? items : getBuiltinDictItems(category)
})

const statusOptions = dictOptions('sale_status')
const sourceOptions = dictOptions('sale_source_type')

const grossProfit = computed(() => Number(current.netAmount || 0) - Number(current.totalCostAmount || 0))
const grossProfitRate = computed(() => {
  const net = Number(current.netAmount || 0)
  if (!net) return '-'
  return `${((grossProfit.value / net) * 100).toFixed(2)}%`
})

const lineNet = (row: ItemRow) => Number(row.qty || 0) * Number(row.salePrice || 0) - Number(row.discountAmount || 0)

const buildParams = (): SaleQuery => {
  const params: SaleQuery = { ...pageParam }
  if (filter.storeId) params.storeId = filter.storeId
  if (filter.keyword) params.keyword = filter.keyword.trim()
  if (filter.sourceType) params.sourceType = filter.sourceType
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
    const res = await saleApi.getOrderList(buildParams()) as { records?: SaleOrder[]; total?: number } | null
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

const fetchProductOptions = async (params: { pageNum: number; pageSize: number; keyword: string }) => {
  const res = await productApi.getList({
    pageNum: params.pageNum,
    pageSize: params.pageSize,
    keyword: params.keyword
  }) as { records?: Array<Record<string, string | number>>; total?: number }
  const records = (res.records || []).map((item) => ({
    ...item,
    productLabel: `${item.productName}${item.specification ? ` / ${item.specification}` : ''}`
  }))
  return { records, total: res.total || 0 }
}

const onProductChange = (row: ItemRow, option?: Record<string, unknown>) => {
  row.productName = (option?.productName as string) || ''
  row.unit = (option?.unit as string) || undefined
  if (row.salePrice == null && option?.referencePrice != null) {
    row.salePrice = Number(option.referencePrice)
  }
}

const addItemRow = () => {
  createForm.items.push({ productId: undefined, productName: '', unit: undefined, qty: undefined, salePrice: undefined, discountAmount: undefined })
}

const openCreate = () => {
  Object.assign(createForm, { storeId: undefined, saleTime: undefined, discountAmount: undefined, remark: '', items: [] })
  createVisible.value = true
}

const handleCreate = async () => {
  if (!createForm.storeId) {
    ElMessage.warning('请选择销售门店')
    return
  }
  if (createForm.items.some((row) => !row.productId && Number(row.qty) > 0)) {
    ElMessage.warning('存在未选择商品的销售行')
    return
  }
  const items = createForm.items
    .filter((row) => row.productId && Number(row.qty) > 0)
    .map((row) => ({
      productId: Number(row.productId),
      qty: Number(row.qty),
      salePrice: row.salePrice != null ? Number(row.salePrice) : undefined,
      discountAmount: row.discountAmount != null ? Number(row.discountAmount) : undefined
    }))
  if (!items.length) {
    ElMessage.warning('请至少填写一行销售明细')
    return
  }
  submitting.value = true
  try {
    await saleApi.createOrder({
      storeId: createForm.storeId,
      saleTime: createForm.saleTime || undefined,
      discountAmount: createForm.discountAmount != null ? Number(createForm.discountAmount) : undefined,
      remark: createForm.remark || undefined,
      items
    })
    ElMessage.success('销售单已登记，库存已扣减')
    createVisible.value = false
    fetchData()
  } catch {
    // 库存不足等错误由拦截器提示，前端不预判库存
  } finally {
    submitting.value = false
  }
}

const handleImport = async (options: UploadRequestOptions) => {
  importing.value = true
  try {
    const res = await saleApi.importOrders(options.file as File) as ImportResult
    options.onSuccess(res)
    Object.assign(importResult, {
      totalRows: res.totalRows || 0,
      importedOrders: res.importedOrders || 0,
      importedRows: res.importedRows || 0,
      skippedOrders: res.skippedOrders || 0,
      errors: res.errors || []
    })
    importVisible.value = true
    if (res.totalRows && !res.errors.length) {
      ElMessage.success(`导入完成：新增 ${importResult.importedOrders} 单，跳过重复 ${importResult.skippedOrders} 单`)
    }
    fetchData()
  } catch {
    // 整批失败与行级错误都由拦截器或结果弹窗提示
  } finally {
    importing.value = false
  }
}

const handleCancel = async (row: SaleOrder) => {
  if (!row.id) return
  try {
    await ElMessageBox.confirm(
      `作废后销售单 ${row.saleNo} 将按明细回滚库存，且无法恢复，是否继续？`,
      '作废销售单',
      { confirmButtonText: '确认作废', cancelButtonText: '取消', type: 'warning' }
    )
  } catch {
    return
  }
  try {
    await saleApi.cancelOrder(row.id)
    ElMessage.success('销售单已作废，库存已回滚')
    detailVisible.value = false
    fetchData()
  } catch {
    // 跨期或已有退货时由拦截器提示
  }
}

const showDetail = async (row: SaleOrder) => {
  if (!row.id) return
  try {
    const res = await saleApi.getOrderDetail(row.id) as SaleOrder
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
  Object.assign(filter, { storeId: undefined, keyword: '', sourceType: '', status: '', dateRange: [] })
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
  gap: 12px;
}

.toolbar-tip {
  font-size: 12px;
  color: #8a94a6;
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

.submit-tip {
  padding-left: 96px;
  font-size: 12px;
  color: #8a94a6;
}

.add-row {
  margin-top: 8px;
}

.sale-detail {
  margin-bottom: 16px;

  :deep(.el-descriptions__label) {
    width: 96px;
    font-weight: 600;
  }
}

.import-summary {
  margin-bottom: 12px;
}

.sale-items {
  margin-top: 8px;
}
</style>
