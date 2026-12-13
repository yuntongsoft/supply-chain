<template>
  <div class="wms-transfer-page">
    <PageHeader title="调拨单" description="门店间调拨在此登记与审核：审核通过即扣减调出仓、调入仓记在途占用并生成出库/入库单，调入店收货后完成" />

    <ContentCard>
      <FilterBar>
        <el-select v-model="filter.fromStoreId" placeholder="调出门店" clearable filterable style="width: 160px">
          <el-option v-for="item in storeList" :key="item.id" :label="item.storeName" :value="item.id" />
        </el-select>
        <el-select v-model="filter.toStoreId" placeholder="调入门店" clearable filterable style="width: 160px">
          <el-option v-for="item in storeList" :key="item.id" :label="item.storeName" :value="item.id" />
        </el-select>
        <el-select v-model="filter.transferType" placeholder="调拨类型" clearable style="width: 130px">
          <el-option
            v-for="item in transferTypeOptions"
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
        <el-input
          v-model="filter.keyword"
          placeholder="调拨单号"
          clearable
          style="width: 190px"
          @keyup.enter="handleSearch"
        />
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

      <div class="table-toolbar">
        <div class="toolbar-left">
          <el-button v-permission="'wmsTransfer:create'" type="primary" @click="openCreate">新建调拨单</el-button>
        </div>
      </div>

      <el-table :data="tableData" v-loading="loading" border stripe>
        <el-table-column type="index" label="序号" width="56" align="center" />
        <el-table-column prop="transferNo" label="调拨单号" min-width="180" show-overflow-tooltip />
        <el-table-column label="调拨路径" min-width="210" show-overflow-tooltip>
          <template #default="{ row }">{{ row.fromStoreName || '-' }} → {{ row.toStoreName || '-' }}</template>
        </el-table-column>
        <el-table-column label="类型" min-width="100" align="center">
          <template #default="{ row }">
            <el-tag size="small" effect="plain">{{ getDictLabel('wms_transfer_type', row.transferType) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="totalItems" label="调拨项数" width="92" align="right" />
        <el-table-column label="状态" width="100" align="center">
          <template #default="{ row }">
            <el-tag :type="getStatusTagType(WMS_TRANSFER_STATUS_TAGS, row.status)" size="small">
              {{ getDictLabel('wms_transfer_status', row.status) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="审核时间" min-width="150" align="center">
          <template #default="{ row }">{{ formatDateTimeMinute(row.transferTime) || '-' }}</template>
        </el-table-column>
        <el-table-column label="收货时间" min-width="150" align="center">
          <template #default="{ row }">{{ formatDateTimeMinute(row.receiveTime) || '-' }}</template>
        </el-table-column>
        <el-table-column label="操作" width="150" fixed="right" align="center">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="showDetail(row)">详情</el-button>
            <el-button
              v-if="row.status === '0'"
              v-permission="'wmsTransfer:audit'"
              link
              type="success"
              size="small"
              @click="openAudit(row)"
            >审核</el-button>
            <el-button
              v-if="row.status === '0'"
              v-permission="'wmsTransfer:cancel'"
              link
              type="danger"
              size="small"
              @click="handleCancel(row)"
            >作废</el-button>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty :image-size="80" description="暂无调拨单" />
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

    <!-- 新建调拨单 -->
    <el-dialog v-model="createVisible" title="新建调拨单" width="900px" destroy-on-close>
      <el-form :model="createForm" label-width="96px">
        <el-form-item label="调出门店" required>
          <el-select
            v-model="createForm.fromStoreId"
            placeholder="请选择门店"
            filterable
            style="width: 260px"
            @change="onFromStoreChange"
          >
            <el-option v-for="item in storeList" :key="item.id" :label="item.storeName" :value="item.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="调入门店" required>
          <el-select v-model="createForm.toStoreId" placeholder="请选择门店" filterable style="width: 260px">
            <el-option v-for="item in toStoreOptions" :key="item.id" :label="item.storeName" :value="item.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="调拨类型" required>
          <el-select v-model="createForm.transferType" placeholder="请选择类型" style="width: 260px">
            <el-option
              v-for="item in transferTypeOptions"
              :key="item.itemValue"
              :label="item.itemLabel"
              :value="item.itemValue"
            />
          </el-select>
        </el-form-item>

        <el-form-item label="调拨明细" required>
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
              <el-table-column label="单位" width="76" align="center">
                <template #default="{ row }">{{ getDictLabel('product_unit', row.unit) }}</template>
              </el-table-column>
              <el-table-column label="调拨数量" width="130" align="center">
                <template #default="{ row }">
                  <el-input-number v-model="row.transferQty" :min="0.01" :precision="2" :controls="false" size="small" style="width: 106px" />
                </template>
              </el-table-column>
              <el-table-column label="备注" min-width="150">
                <template #default="{ row }">
                  <el-input v-model="row.remark" size="small" maxlength="100" placeholder="选填" />
                </template>
              </el-table-column>
              <el-table-column label="操作" width="60" align="center">
                <template #default="{ $index }">
                  <el-button link type="danger" size="small" @click="createForm.items.splice($index, 1)">移除</el-button>
                </template>
              </el-table-column>
            </el-table>
            <el-button size="small" @click="addItemRow">添加一行</el-button>
            <div class="items-hint">按调出仓可用数量校验（在库减去调拨在途），同商品请勿重复录入</div>
          </div>
        </el-form-item>

        <el-form-item label="备注">
          <el-input v-model="createForm.remark" type="textarea" :rows="2" maxlength="200" show-word-limit placeholder="调拨事由，如邻店缺货应急" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="createVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="handleCreate">提交</el-button>
      </template>
    </el-dialog>

    <!-- 审核 -->
    <el-dialog v-model="auditVisible" title="调拨审核" width="520px" destroy-on-close>
      <el-form :model="auditForm" label-width="96px">
        <el-form-item label="调拨单号">{{ auditForm.transferNo }}</el-form-item>
        <el-form-item label="调拨路径">{{ auditForm.route }}</el-form-item>
        <el-form-item label="结果">
          <el-radio-group v-model="auditForm.pass">
            <el-radio :value="true">通过</el-radio>
            <el-radio :value="false">驳回</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="审核意见" :required="auditForm.pass === false">
          <el-input
            v-model="auditForm.auditRemark"
            type="textarea"
            :rows="3"
            maxlength="200"
            show-word-limit
            :placeholder="auditForm.pass ? '选填' : '驳回必填'"
          />
        </el-form-item>
      </el-form>
      <div class="audit-tip">通过后立即扣减调出仓并生成出库单，调入仓记在途占用并生成待收货入库单；任一行库存不足整笔回滚</div>
      <template #footer>
        <el-button @click="auditVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="handleAudit">确认</el-button>
      </template>
    </el-dialog>

    <!-- 详情 -->
    <el-dialog v-model="detailVisible" title="调拨单详情" width="1000px" destroy-on-close>
      <el-descriptions :column="3" border class="transfer-detail">
        <el-descriptions-item label="调拨单号">{{ current.transferNo || '-' }}</el-descriptions-item>
        <el-descriptions-item label="状态">
          <el-tag :type="getStatusTagType(WMS_TRANSFER_STATUS_TAGS, current.status)" size="small">
            {{ getDictLabel('wms_transfer_status', current.status || '') }}
          </el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="调拨类型">{{ getDictLabel('wms_transfer_type', current.transferType || '') }}</el-descriptions-item>
        <el-descriptions-item label="调出门店">{{ current.fromStoreName || '-' }}</el-descriptions-item>
        <el-descriptions-item label="调入门店">{{ current.toStoreName || '-' }}</el-descriptions-item>
        <el-descriptions-item label="来源">{{ sourceLabel(current.sourceType) }}</el-descriptions-item>
        <el-descriptions-item label="调拨项数">{{ current.totalItems ?? '-' }}</el-descriptions-item>
        <el-descriptions-item label="调拨金额">{{ formatMoney(current.totalAmount) }}</el-descriptions-item>
        <el-descriptions-item label="登记时间">{{ formatDateTimeMinute(current.createTime) || '-' }}</el-descriptions-item>
        <el-descriptions-item label="审核人">{{ current.auditName || '-' }}</el-descriptions-item>
        <el-descriptions-item label="审核时间">{{ formatDateTimeMinute(current.auditTime) || '-' }}</el-descriptions-item>
        <el-descriptions-item label="出库单号">{{ current.outboundNo || '-' }}</el-descriptions-item>
        <el-descriptions-item label="收货人">{{ current.receiveOperatorName || '-' }}</el-descriptions-item>
        <el-descriptions-item label="收货时间">{{ formatDateTimeMinute(current.receiveTime) || '-' }}</el-descriptions-item>
        <el-descriptions-item label="入库单号">{{ current.inboundNo || '-' }}</el-descriptions-item>
        <el-descriptions-item label="审核意见" :span="2">{{ current.auditRemark || '-' }}</el-descriptions-item>
        <el-descriptions-item label="备注" :span="3">{{ current.remark || '-' }}</el-descriptions-item>
      </el-descriptions>

      <el-table :data="current.items || []" border stripe size="small" class="transfer-items">
        <el-table-column type="index" label="序号" width="56" align="center" />
        <el-table-column prop="productCode" label="商品编码" min-width="110" show-overflow-tooltip />
        <el-table-column prop="productName" label="商品名称" min-width="150" show-overflow-tooltip />
        <el-table-column prop="specification" label="规格" min-width="100" show-overflow-tooltip />
        <el-table-column label="单位" width="70" align="center">
          <template #default="{ row }">{{ getDictLabel('product_unit', row.unit) }}</template>
        </el-table-column>
        <el-table-column label="批次 / 有效期" min-width="170" show-overflow-tooltip>
          <template #default="{ row }">
            <template v-if="row.batchNo || row.expiryDate">
              {{ row.batchNo || '-' }}<span v-if="row.expiryDate"> · 效期至 {{ row.expiryDate }}</span>
            </template>
            <span v-else>-</span>
          </template>
        </el-table-column>
        <el-table-column label="账面可用" width="100" align="right">
          <template #default="{ row }">{{ row.bookQty ? formatQty(row.bookQty) : '-' }}</template>
        </el-table-column>
        <el-table-column label="调拨数量" width="100" align="right">
          <template #default="{ row }">{{ formatQty(row.transferQty) }}</template>
        </el-table-column>
        <el-table-column label="单价(元)" width="96" align="right">
          <template #default="{ row }">{{ formatUnitPrice(row.unitPrice) }}</template>
        </el-table-column>
        <el-table-column label="金额(元)" width="110" align="right">
          <template #default="{ row }">{{ formatMoney(row.amount) }}</template>
        </el-table-column>
        <el-table-column prop="remark" label="备注" min-width="140" show-overflow-tooltip />
        <template #empty>
          <el-empty :image-size="60" description="暂无调拨明细" />
        </template>
      </el-table>

      <template #footer>
        <el-button v-if="current.status === '0'" v-permission="'wmsTransfer:audit'" type="success" @click="openAudit(current)">审核</el-button>
        <el-button @click="detailVisible = false">关闭</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
/**
 * 调拨单页：总部代登记门店间调拨并审核门店发起的调拨。
 * 审核通过即调出扣减、调入在途入账并成对生成出库/入库单；调入店在门店端确认收货后完成。
 * 数据来源：wmsApi.getTransferList / getTransferDetail / createTransfer / auditTransfer / cancelTransfer。
 */
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { productApi, storeApi, wmsApi } from '@/api'
import PageHeader from '@/components/PageHeader.vue'
import ContentCard from '@/components/ContentCard.vue'
import FilterBar from '@/components/FilterBar.vue'
import RemoteSelect from '@/components/RemoteSelect.vue'
import { fetchAllPages } from '@/utils/fetchAll'
import { formatDateTimeMinute } from '@/utils/date'
import { formatMoney, formatQty, formatUnitPrice } from '@/utils/format'
import { useDict } from '@/utils/dict'
import { WMS_TRANSFER_STATUS_TAGS, getStatusTagType } from '@/utils/status'

interface TransferItem {
  id?: number
  productId?: number
  productCode?: string
  productName?: string
  specification?: string
  unit?: string
  batchNo?: string
  expiryDate?: string
  bookQty?: number
  transferQty?: number
  unitPrice?: number
  amount?: number
  remark?: string
}

interface TransferOrder {
  id?: number
  transferNo?: string
  transferType?: string
  sourceType?: string
  fromStoreId?: number
  fromStoreName?: string
  toStoreId?: number
  toStoreName?: string
  totalItems?: number
  totalAmount?: number
  status?: string
  outboundNo?: string
  inboundNo?: string
  transferTime?: string
  receiveTime?: string
  createTime?: string
  auditName?: string
  auditTime?: string
  auditRemark?: string
  receiveOperatorName?: string
  remark?: string
  items?: TransferItem[]
}

/** 调拨明细行：商品快照与账面可用量由后端取值 */
interface ItemRow {
  productId?: number
  productName: string
  unit?: string
  transferQty?: number
  remark: string
}

interface TransferQuery {
  pageNum: number
  pageSize: number
  fromStoreId?: number
  toStoreId?: number
  transferType?: string
  status?: string
  keyword?: string
  startTime?: string
  endTime?: string
}

const route = useRoute()
const { getDictLabel, getDictItems, getBuiltinDictItems } = useDict()

const loading = ref(false)
const submitting = ref(false)
const detailVisible = ref(false)
const createVisible = ref(false)
const auditVisible = ref(false)
const total = ref(0)
const tableData = ref<TransferOrder[]>([])
const storeList = ref<Array<{ id: number; storeName: string }>>([])
const current = reactive<TransferOrder>({})

const pageParam = reactive({ pageNum: 1, pageSize: 10 })
const filter = reactive<{
  fromStoreId?: number
  toStoreId?: number
  transferType: string
  status: string
  keyword: string
  dateRange: string[]
}>({ fromStoreId: undefined, toStoreId: undefined, transferType: '', status: '', keyword: '', dateRange: [] })

const createForm = reactive<{
  fromStoreId?: number
  toStoreId?: number
  transferType: string
  remark: string
  items: ItemRow[]
}>({ fromStoreId: undefined, toStoreId: undefined, transferType: '2', remark: '', items: [] })

const auditForm = reactive<{
  id?: number
  transferNo: string
  route: string
  pass: boolean
  auditRemark: string
}>({ id: undefined, transferNo: '', route: '', pass: true, auditRemark: '' })

/** 后端字典未建分类时用内置兜底渲染筛选项，否则下拉只剩「全部」 */
const dictOptions = (category: string) => computed(() => {
  const items = getDictItems(category)
  return items && items.length ? items : getBuiltinDictItems(category)
})

const transferTypeOptions = dictOptions('wms_transfer_type')
const statusOptions = dictOptions('wms_transfer_status')
/** 调入门店不能与调出门店相同，选择调出门店后从下拉里排除 */
const toStoreOptions = computed(() => storeList.value.filter((item) => item.id !== createForm.fromStoreId))

const sourceLabel = (sourceType?: string) => {
  if (sourceType === 'store_submit') return '门店发起'
  if (sourceType === 'manual') return '总部代登记'
  return '-'
}

const buildParams = (): TransferQuery => {
  const params: TransferQuery = { ...pageParam }
  if (filter.fromStoreId) params.fromStoreId = filter.fromStoreId
  if (filter.toStoreId) params.toStoreId = filter.toStoreId
  if (filter.transferType) params.transferType = filter.transferType
  if (filter.status) params.status = filter.status
  if (filter.keyword) params.keyword = filter.keyword.trim()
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
    const res = await wmsApi.getTransferList(buildParams()) as { records?: TransferOrder[]; total?: number } | null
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

const fetchProductOptions = async (params: { pageNum: number; pageSize: number; keyword: string }) => {
  // 不按状态过滤：停售商品同样可能还有库存需要调拨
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
}

const addItemRow = () => {
  createForm.items.push({ productId: undefined, productName: '', unit: undefined, transferQty: undefined, remark: '' })
}

const onFromStoreChange = () => {
  if (createForm.toStoreId === createForm.fromStoreId) {
    createForm.toStoreId = undefined
  }
}

const openCreate = () => {
  Object.assign(createForm, {
    fromStoreId: undefined,
    toStoreId: undefined,
    transferType: '2',
    remark: '',
    items: []
  })
  addItemRow()
  createVisible.value = true
}

const handleCreate = async () => {
  if (!createForm.fromStoreId) {
    ElMessage.warning('请选择调出门店')
    return
  }
  if (!createForm.toStoreId) {
    ElMessage.warning('请选择调入门店')
    return
  }
  if (createForm.fromStoreId === createForm.toStoreId) {
    ElMessage.warning('调入与调出门店不能相同')
    return
  }
  if (!createForm.transferType) {
    ElMessage.warning('请选择调拨类型')
    return
  }
  const rows = createForm.items.filter((row) => row.productId)
  if (createForm.items.some((row) => !row.productId && row.transferQty != null)) {
    ElMessage.warning('存在未选择商品的调拨行')
    return
  }
  if (!rows.length) {
    ElMessage.warning('请至少填写一行调拨明细')
    return
  }
  const productIds = rows.map((row) => Number(row.productId))
  if (new Set(productIds).size !== productIds.length) {
    ElMessage.warning('同一商品不能重复调拨，请合并调拨数量')
    return
  }
  const missing = rows.find((row) => !(Number(row.transferQty) > 0))
  if (missing) {
    ElMessage.warning(`请填写「${missing.productName || '该商品'}」的调拨数量`)
    return
  }

  submitting.value = true
  try {
    await wmsApi.createTransfer({
      fromStoreId: createForm.fromStoreId,
      toStoreId: createForm.toStoreId,
      transferType: createForm.transferType,
      remark: createForm.remark || undefined,
      items: rows.map((row) => ({
        productId: Number(row.productId),
        transferQty: Number(row.transferQty),
        remark: row.remark || undefined
      }))
    })
    ElMessage.success('调拨单已提交，等待审核')
    createVisible.value = false
    fetchData()
  } catch {
    // 错误提示由 request 拦截器统一弹出
  } finally {
    submitting.value = false
  }
}

const openAudit = (row: TransferOrder) => {
  if (!row.id) return
  Object.assign(auditForm, {
    id: row.id,
    transferNo: row.transferNo || '',
    route: `${row.fromStoreName || '-'} → ${row.toStoreName || '-'}`,
    pass: true,
    auditRemark: ''
  })
  auditVisible.value = true
}

const handleAudit = async () => {
  if (!auditForm.id) return
  if (!auditForm.pass && !auditForm.auditRemark.trim()) {
    ElMessage.warning('驳回时必须填写审核意见')
    return
  }
  submitting.value = true
  try {
    await wmsApi.auditTransfer(auditForm.id, {
      pass: auditForm.pass,
      auditRemark: auditForm.auditRemark.trim() || undefined
    })
    ElMessage.success(auditForm.pass ? '已通过，两侧库存已入账并生成出库/入库单' : '已驳回')
    auditVisible.value = false
    detailVisible.value = false
    fetchData()
  } catch {
    // 单据状态已被其他审核改动等错误由拦截器提示，单据留在待审核
  } finally {
    submitting.value = false
  }
}

const handleCancel = async (row: TransferOrder) => {
  if (!row.id) return
  try {
    await ElMessageBox.confirm(
      `作废后调拨单 ${row.transferNo} 不会产生库存变动，是否继续？`,
      '作废调拨单',
      { confirmButtonText: '确认作废', cancelButtonText: '取消', type: 'warning' }
    )
  } catch {
    return
  }
  try {
    await wmsApi.cancelTransfer(row.id)
    ElMessage.success('调拨单已作废')
    detailVisible.value = false
    fetchData()
  } catch {
    // 错误提示由 request 拦截器统一弹出
  }
}

/** 列表接口不返回明细，详情单独拉一次 */
const showDetail = async (row: TransferOrder) => {
  if (!row.id) return
  try {
    const res = await wmsApi.getTransferDetail(row.id) as TransferOrder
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
  Object.assign(filter, {
    fromStoreId: undefined,
    toStoreId: undefined,
    transferType: '',
    status: '',
    keyword: '',
    dateRange: []
  })
  pageParam.pageNum = 1
  fetchData()
}

onMounted(() => {
  // 调拨的待办只有一档：调出已扣减、调入未入账，看板按 status=1 落到本页同一筛选
  const statusParam = route.query.status as string
  if (statusParam) filter.status = statusParam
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

.audit-tip {
  padding-left: 96px;
  font-size: 12px;
  color: #8a94a6;
}

.transfer-detail {
  margin-bottom: 16px;

  :deep(.el-descriptions__label) {
    width: 96px;
    font-weight: 600;
  }
}

.transfer-items {
  margin-top: 8px;
}
</style>
