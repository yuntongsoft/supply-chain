<template>
  <div class="finance-bill-page">
    <PageHeader
      title="结算登记"
      description="发票与付款都在这一处登记，审核确认才写往来台账，作废按已入账的明细行反向冲回"
    />

    <ContentCard>
      <FilterBar>
        <RemoteSelect
          v-model="filter.supplierId"
          :fetch-data="fetchSupplierOptions"
          label-key="supplierName"
          value-key="id"
          :initial-label="filter.supplierName"
          placeholder="全部供应商"
          clearable
          width="200px"
        />
        <el-select v-model="filter.billType" placeholder="结算类型" clearable style="width: 140px">
          <el-option
            v-for="item in billTypeOptions"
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
          placeholder="结算单号 / 发票号码"
          clearable
          style="width: 200px"
          @keyup.enter="handleSearch"
        />
        <el-date-picker
          v-model="filter.dateRange"
          type="daterange"
          range-separator="至"
          start-placeholder="票据日期起"
          end-placeholder="票据日期止"
          style="max-width: 260px"
          format="YYYY-MM-DD"
          value-format="YYYY-MM-DD"
        />
        <template #extra>
          <el-button type="primary" :loading="loading" @click="handleSearch">查询</el-button>
          <el-button @click="resetFilter">重置</el-button>
          <el-button
            v-permission.all="['finance:bill:view', 'finance:bill:create']"
            type="primary"
            @click="openCreate"
          >登记结算单</el-button>
        </template>
      </FilterBar>

      <el-table :data="tableData" v-loading="loading" border stripe>
        <el-table-column type="index" label="序号" width="56" align="center" />
        <el-table-column prop="billNo" label="结算单号" min-width="180" show-overflow-tooltip />
        <el-table-column label="类型" width="110" align="center">
          <template #default="{ row }">
            <el-tag :type="getStatusTagType(FINANCE_BILL_TYPE_TAGS, row.billType)" size="small" effect="plain">
              {{ getDictLabel('finance_bill_type', row.billType) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="supplierName" label="供应商" min-width="160" show-overflow-tooltip />
        <el-table-column label="票据日期" width="110" align="center">
          <template #default="{ row }">{{ formatDate(row.billDate) || formatDate(row.createTime) }}</template>
        </el-table-column>
        <el-table-column label="发票号码" min-width="150" show-overflow-tooltip>
          <template #default="{ row }">{{ row.invoiceNo || '-' }}</template>
        </el-table-column>
        <el-table-column label="金额(元)" min-width="120" align="right">
          <template #default="{ row }">{{ formatMoney(row.amount) }}</template>
        </el-table-column>
        <el-table-column label="状态" width="100" align="center">
          <template #default="{ row }">
            <el-tag :type="getStatusTagType(FINANCE_BILL_STATUS_TAGS, row.status)" size="small">
              {{ getDictLabel('finance_bill_status', row.status) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="operatorName" label="登记人" min-width="100" show-overflow-tooltip />
        <el-table-column label="审核人" min-width="100" show-overflow-tooltip>
          <template #default="{ row }">{{ row.auditName || '-' }}</template>
        </el-table-column>
        <el-table-column label="操作" width="170" fixed="right" align="center">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="showDetail(row)">详情</el-button>
            <el-button
              v-if="row.status === '0'"
              v-permission.all="['finance:bill:view', 'finance:bill:audit']"
              link
              type="success"
              size="small"
              @click="openAudit(row)"
            >审核</el-button>
            <el-button
              v-if="row.status !== '3'"
              v-permission.all="['finance:bill:view', 'finance:bill:cancel']"
              link
              type="danger"
              size="small"
              @click="handleCancel(row)"
            >作废</el-button>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty :image-size="80" description="暂无结算单" />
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

    <el-dialog v-model="createVisible" title="登记结算单" width="1120px" destroy-on-close>
      <el-form label-width="100px">
        <el-form-item label="结算类型" required>
          <el-radio-group v-model="createForm.billType">
            <el-radio v-for="item in billTypeOptions" :key="item.itemValue" :value="item.itemValue">
              {{ item.itemLabel }}
            </el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="供应商" required>
          <RemoteSelect
            v-model="createForm.supplierId"
            :fetch-data="fetchSupplierOptions"
            label-key="supplierName"
            value-key="id"
            placeholder="输入供应商名称搜索"
            width="320px"
          />
        </el-form-item>
        <el-form-item label="票据日期" required>
          <el-date-picker
            v-model="createForm.billDate"
            type="date"
            placeholder="开票日或付款日"
            format="YYYY-MM-DD"
            value-format="YYYY-MM-DD"
            :disabled-date="disableFuture"
            style="width: 200px"
          />
        </el-form-item>
        <el-form-item v-if="isInvoice" label="发票号码" required>
          <el-input v-model="createForm.invoiceNo" placeholder="含税口径登记，不拆税额" style="width: 320px" />
        </el-form-item>
        <el-form-item label="结算明细" required>
          <div class="items-block">
            <el-table :data="createForm.items" border size="small">
              <el-table-column type="index" label="序号" width="52" align="center" />
              <el-table-column label="关联采购单" min-width="200">
                <template #default="{ row }">
                  <RemoteSelect
                    v-model="row.orderId"
                    :fetch-data="fetchOrderOptions"
                    label-key="orderLabel"
                    value-key="id"
                    :initial-label="row.orderNo"
                    :extra-params="orderExtraParams"
                    :disabled="!createForm.supplierId"
                    :placeholder="createForm.supplierId ? '整单核销可不填' : '先选供应商'"
                    clearable
                    width="100%"
                    @change="onOrderChange(row, $event)"
                  />
                </template>
              </el-table-column>
              <el-table-column label="采购明细" min-width="230">
                <template #default="{ row }">
                  <el-select
                    v-model="row.orderItemId"
                    size="small"
                    filterable
                    clearable
                    :disabled="!row.orderId"
                    :loading="row.itemsLoading"
                    placeholder="按行核销时选到商品"
                    style="width: 100%"
                    @change="onItemChange(row)"
                  >
                    <el-option
                      v-for="item in row.orderItems || []"
                      :key="item.id"
                      :label="item.label"
                      :value="item.id"
                    >
                      <span class="item-option-label">{{ item.label }}</span>
                      <span class="item-option-amount">{{ formatMoney(itemSettleAmount(item)) }}</span>
                    </el-option>
                  </el-select>
                </template>
              </el-table-column>
              <el-table-column label="数量" width="104" align="center">
                <template #default="{ row }">
                  <el-input-number
                    v-model="row.quantity"
                    :min="0"
                    :precision="2"
                    :controls="false"
                    size="small"
                    :disabled="!row.orderItemId"
                    style="width: 100%"
                  />
                </template>
              </el-table-column>
              <el-table-column label="金额(元)" width="130" align="center">
                <template #default="{ row }">
                  <el-input-number
                    v-model="row.amount"
                    :min="0"
                    :precision="2"
                    :controls="false"
                    size="small"
                    style="width: 100%"
                  />
                </template>
              </el-table-column>
              <el-table-column label="备注" min-width="150">
                <template #default="{ row }">
                  <el-input v-model="row.remark" size="small" placeholder="折让/尾款说明" />
                </template>
              </el-table-column>
              <el-table-column label="操作" width="60" align="center">
                <template #default="{ $index }">
                  <el-button link type="danger" size="small" @click="removeItem($index)">删除</el-button>
                </template>
              </el-table-column>
            </el-table>
            <div class="items-foot">
              <el-button link type="primary" size="small" @click="addItem">添加一行</el-button>
              <span class="items-total">合计 {{ formatMoney(itemsTotal) }}</span>
            </div>
            <div class="items-hint">
              只能挂所选供应商已生效的采购单。选到采购明细即按行核销，数量与金额按该行整单金额预填、可改，
              同一明细在一张单里不能重复登记；只挂单不选明细，或整行不挂单，都按整单核销记，只进供应商合计
            </div>
          </div>
        </el-form-item>
        <el-form-item :label="isInvoice ? '发票照片' : '付款凭证'">
          <el-upload
            v-model:file-list="attachmentFileList"
            list-type="picture-card"
            accept="image/*"
            :limit="6"
            :on-exceed="onAttachmentExceed"
            :http-request="uploadAttachment"
          >
            <el-icon><Plus /></el-icon>
          </el-upload>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="createForm.remark" type="textarea" :rows="2" maxlength="200" show-word-limit />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="createVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="handleCreate">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="auditVisible" title="审核结算单" width="520px" destroy-on-close>
      <el-form label-width="100px">
        <el-form-item label="结算单号">{{ auditForm.billNo }}</el-form-item>
        <el-form-item label="供应商">{{ auditForm.supplierName }}</el-form-item>
        <el-form-item label="金额">{{ formatMoney(auditForm.amount) }}</el-form-item>
        <el-form-item label="结果">
          <el-radio-group v-model="auditForm.pass">
            <el-radio :value="true">确认入账</el-radio>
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
            :placeholder="auditForm.pass === false ? '驳回必填，登记人会看到这段说明' : '可留空'"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="auditVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="handleAudit">
          {{ auditForm.pass ? '确认入账' : '确认驳回' }}
        </el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="detailVisible" title="结算单详情" width="1000px" destroy-on-close>
      <el-descriptions :column="3" border class="bill-detail">
        <el-descriptions-item label="结算单号">{{ current.billNo || '-' }}</el-descriptions-item>
        <el-descriptions-item label="类型">
          <el-tag :type="getStatusTagType(FINANCE_BILL_TYPE_TAGS, current.billType)" size="small" effect="plain">
            {{ getDictLabel('finance_bill_type', current.billType || '') }}
          </el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="状态">
          <el-tag :type="getStatusTagType(FINANCE_BILL_STATUS_TAGS, current.status)" size="small">
            {{ getDictLabel('finance_bill_status', current.status || '') }}
          </el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="供应商">{{ current.supplierName || '-' }}</el-descriptions-item>
        <el-descriptions-item label="票据日期">{{ formatDate(current.billDate) || formatDate(current.createTime) }}</el-descriptions-item>
        <el-descriptions-item label="发票号码">{{ current.invoiceNo || '-' }}</el-descriptions-item>
        <el-descriptions-item label="金额">{{ formatMoney(current.amount) }}</el-descriptions-item>
        <el-descriptions-item label="登记人">{{ current.operatorName || '-' }}</el-descriptions-item>
        <el-descriptions-item label="登记时间">{{ formatDateTimeMinute(current.createTime) || '-' }}</el-descriptions-item>
        <el-descriptions-item label="审核人">{{ current.auditName || '-' }}</el-descriptions-item>
        <el-descriptions-item label="审核时间">{{ formatDateTimeMinute(current.auditTime) || (current.voidTime ? formatDateTimeMinute(current.voidTime) : '-') }}</el-descriptions-item>
        <el-descriptions-item label="审核意见">{{ current.auditRemark || '-' }}</el-descriptions-item>
        <el-descriptions-item label="备注" :span="3">{{ current.remark || '-' }}</el-descriptions-item>
      </el-descriptions>

      <el-table :data="current.items || []" border stripe size="small" class="bill-items">
        <el-table-column type="index" label="序号" width="52" align="center" />
        <el-table-column label="关联采购单" min-width="170" show-overflow-tooltip>
          <template #default="{ row }">{{ row.orderNo || '整单核销' }}</template>
        </el-table-column>
        <el-table-column label="商品" min-width="150" show-overflow-tooltip>
          <template #default="{ row }">{{ row.productName || '-' }}</template>
        </el-table-column>
        <el-table-column label="数量" width="90" align="right">
          <template #default="{ row }">{{ formatQty(row.quantity) }}</template>
        </el-table-column>
        <el-table-column label="金额(元)" width="120" align="right">
          <template #default="{ row }">{{ formatMoney(row.amount) }}</template>
        </el-table-column>
        <el-table-column label="台账" width="90" align="center">
          <template #default="{ row }">
            <el-tag :type="row.ledgerId ? 'success' : 'info'" size="small" effect="plain">
              {{ row.ledgerId ? '已入账' : '未入账' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="备注" min-width="140" show-overflow-tooltip>
          <template #default="{ row }">{{ row.remark || '-' }}</template>
        </el-table-column>
        <template #empty>
          <el-empty :image-size="60" description="暂无结算明细" />
        </template>
      </el-table>

      <div v-if="attachmentUrls.length" class="attachment-block">
        <div class="attachment-title">{{ isCurrentInvoice ? '发票照片' : '付款凭证' }}</div>
        <el-image
          v-for="(url, idx) in attachmentUrls"
          :key="idx"
          :src="url"
          :preview-src-list="attachmentUrls"
          :initial-index="idx"
          fit="cover"
          class="attachment-img"
        />
      </div>

      <template #footer>
        <el-button
          v-if="current.status === '0'"
          v-permission.all="['finance:bill:view', 'finance:bill:audit']"
          type="success"
          @click="openAudit(current)"
        >审核</el-button>
        <el-button
          v-if="current.status && current.status !== '3'"
          v-permission.all="['finance:bill:view', 'finance:bill:cancel']"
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
 * 结算登记页：发票登记与付款登记共用一套单据，登记后进待审核，确认才写往来台账。
 * 作废只对已确认的单据按明细反向冲回，未确认的单据只改状态。
 * 数据来源：financeApi.getBillList、getBillDetail、createBill、auditBill、cancelBill。
 */
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus } from '@element-plus/icons-vue'
import { financeApi, purchaseOrderApi, supplierApi, fileApi } from '@/api'
import PageHeader from '@/components/PageHeader.vue'
import ContentCard from '@/components/ContentCard.vue'
import FilterBar from '@/components/FilterBar.vue'
import RemoteSelect from '@/components/RemoteSelect.vue'
import { formatDate, formatDateTimeMinute } from '@/utils/date'
import { formatMoney, formatQty } from '@/utils/format'
import { useDict } from '@/utils/dict'
import { FINANCE_BILL_STATUS_TAGS, FINANCE_BILL_TYPE_TAGS, getStatusTagType } from '@/utils/status'
import type { FinanceBill, FinanceBillQuery, FinanceBillSave, PageResult } from '@/types'

/** 采购单里可选的结算行：一行是一个门店的一个商品，同一商品分多店时要靠门店名区分 */
interface OrderItemOption {
  id: number
  label: string
  quantity?: number
  unitPrice?: number
  subtotal?: number
}

interface BillItemRow {
  orderId?: number
  orderNo?: string
  orderItemId?: number
  orderItems?: OrderItemOption[]
  itemsLoading?: boolean
  quantity?: number
  amount?: number
  remark?: string
}

const { getDictLabel, getDictItems, getBuiltinDictItems } = useDict()
const route = useRoute()
const router = useRouter()

const loading = ref(false)
const submitting = ref(false)
const total = ref(0)
const tableData = ref<FinanceBill[]>([])

const createVisible = ref(false)
const auditVisible = ref(false)
const detailVisible = ref(false)

const current = reactive<FinanceBill>({})
const attachmentUrls = ref<string[]>([])
const attachmentFileList = ref<Array<{ uid?: number; name?: string; url?: string; response?: { id?: number } }>>([])

const pageParam = reactive({ pageNum: 1, pageSize: 10 })
const filter = reactive<{
  supplierId?: number
  /** 下钻带过来的供应商名，只用于下拉首帧回显 */
  supplierName: string
  billType: string
  status: string
  keyword: string
  dateRange: string[]
}>({
  supplierId: undefined,
  supplierName: String(route.query.supplierName || ''),
  billType: '',
  status: '',
  keyword: '',
  dateRange: []
})

const createForm = reactive<{
  billType: string
  supplierId?: number
  billDate?: string
  invoiceNo: string
  remark: string
  items: BillItemRow[]
}>({ billType: '1', supplierId: undefined, billDate: '', invoiceNo: '', remark: '', items: [] })

const auditForm = reactive<{ id?: number; billNo?: string; supplierName?: string; amount?: number | null; pass: boolean; auditRemark: string }>({
  id: undefined, billNo: '', supplierName: '', amount: null, pass: true, auditRemark: ''
})

const billTypeOptions = computed(() => {
  const items = getDictItems('finance_bill_type')
  return items && items.length ? items : getBuiltinDictItems('finance_bill_type')
})
const statusOptions = computed(() => {
  const items = getDictItems('finance_bill_status')
  return items && items.length ? items : getBuiltinDictItems('finance_bill_status')
})

const isInvoice = computed(() => createForm.billType === '1')
const isCurrentInvoice = computed(() => current.billType === '1')
const itemsTotal = computed(() =>
  createForm.items.reduce((sum, row) => sum + (Number(row.amount) || 0), 0)
)

/** 票据日期是台账行的归期依据，晚于今天会把钱记进还没发生的期间 */
const disableFuture = (date: Date) => date.getTime() > Date.now()

const today = () => {
  const now = new Date()
  return `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}-${String(now.getDate()).padStart(2, '0')}`
}

/** 请求序号：连续筛选/翻页时只采用最后一次请求的结果，避免旧响应覆盖新条件 */
let fetchSeq = 0

const fetchData = async () => {
  const seq = ++fetchSeq
  loading.value = true
  try {
    const params: FinanceBillQuery & { pageNum: number; pageSize: number } = { ...pageParam }
    if (filter.supplierId) params.supplierId = filter.supplierId
    if (filter.billType) params.billType = filter.billType
    if (filter.status) params.status = filter.status
    if (filter.keyword.trim()) params.keyword = filter.keyword.trim()
    if (filter.dateRange?.length === 2) {
      params.startDate = filter.dateRange[0]
      params.endDate = filter.dateRange[1]
    }
    const res = await financeApi.getBillList(params)
    if (seq !== fetchSeq) return
    tableData.value = res?.records || []
    total.value = res?.total || 0
  } catch {
    // 错误提示由 request 拦截器统一弹出，保留上一次列表让用户知道是加载失败而非无数据
  } finally {
    if (seq === fetchSeq) loading.value = false
  }
}

const fetchSupplierOptions = async (params: { pageNum: number; pageSize: number; keyword: string }) => {
  const res = await supplierApi.getList({
    pageNum: params.pageNum,
    pageSize: params.pageSize,
    keyword: params.keyword || undefined,
    status: '0'
  }) as PageResult<{ id: number; supplierName: string }>
  return { records: res?.records || [], total: res?.total || 0 }
}

/** 与后端结算挂单校验同口径：待审核 9、已驳回 10、已作废 11 的单不能登记结算 */
const SETTLEABLE_ORDER_STATUSES = '0,1,2,3,4,5,6,7,8'

/** 供应商一变就重查候选单，别把其他供应商的单摆到人面前再拦 */
const orderExtraParams = computed(() => ({ supplierId: createForm.supplierId }))

const fetchOrderOptions = async (params: { pageNum: number; pageSize: number; keyword: string; supplierId?: unknown }) => {
  const res = await purchaseOrderApi.getList({
    pageNum: params.pageNum,
    pageSize: params.pageSize,
    keyword: params.keyword,
    supplierId: params.supplierId as number | undefined,
    statuses: SETTLEABLE_ORDER_STATUSES
  }) as PageResult<Record<string, string | number>>
  const records = (res?.records || []).map((item) => ({
    ...item,
    orderLabel: `${item.orderNo}${item.supplierName ? ` / ${item.supplierName}` : ''}`
  }))
  return { records, total: res?.total || 0 }
}

/** 采购单明细缓存：同一张单在多行里被反复选到时不再请求 */
const orderDetails = new Map<number, OrderItemOption[]>()

const loadOrderDetail = async (orderId: number) => {
  const cached = orderDetails.get(orderId)
  if (cached) return cached
  const res = await purchaseOrderApi.getDetail(orderId) as {
    items?: Array<Record<string, unknown>>
  } | null
  const items = (res?.items || []).map((item) => ({
    id: Number(item.id),
    label: `${item.productName || ''}`
      + `${item.specification ? ` / ${item.specification}` : ''}`
      + `${item.storeName ? `（${item.storeName}）` : ''}`,
    quantity: item.quantity as number | undefined,
    unitPrice: item.unitPrice as number | undefined,
    subtotal: item.subtotal as number | undefined
  }))
  orderDetails.set(orderId, items)
  return items
}

/**
 * 一行的整行结清金额：小计列在手工建单等路径会留空，缺失时按单价 × 数量回算，
 * 与迁移脚本回填台账行的口径一致，否则预填出来是 0，看着像没有金额
 */
const itemSettleAmount = (item: OrderItemOption) => {
  if (Number(item.subtotal) > 0) return Number(item.subtotal)
  const amount = (Number(item.unitPrice) || 0) * (Number(item.quantity) || 0)
  return amount > 0 ? Math.round(amount * 100) / 100 : undefined
}

const clearOrderBinding = (row: BillItemRow) => {
  row.orderItemId = undefined
  row.orderItems = []
  row.quantity = undefined
}

const onOrderChange = async (row: BillItemRow, picked?: number) => {
  clearOrderBinding(row)
  if (!picked) return
  row.itemsLoading = true
  try {
    const items = await loadOrderDetail(picked)
    // 人在等待期间又换了单，这次结果不再写进这一行
    if (row.orderId !== picked) return
    row.orderItems = items
  } catch {
    // 错误提示由 request 拦截器统一弹出，明细取不到时这一行仍可只挂单按整单核销
  } finally {
    if (row.orderId === picked) row.itemsLoading = false
  }
}

/** 按行核销默认整行结清：数量与金额直接带出，部分核销由人改小 */
const onItemChange = (row: BillItemRow) => {
  const option = row.orderItems?.find((item) => item.id === row.orderItemId)
  if (!option) {
    row.quantity = undefined
    return
  }
  row.quantity = option.quantity != null ? Number(option.quantity) : undefined
  row.amount = itemSettleAmount(option)
}

/** 换供应商后已挂的采购单必然全部对不上，一起清掉比保存时被打回省事 */
watch(() => createForm.supplierId, () => {
  createForm.items.forEach((row) => {
    row.orderId = undefined
    row.orderNo = ''
    clearOrderBinding(row)
  })
})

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
    supplierId: undefined, supplierName: '', billType: '', status: '', keyword: '', dateRange: []
  })
  // 地址栏一起清掉，否则刷新后又按下钻的那家供应商筛回去
  router.replace({ query: {} })
  pageParam.pageNum = 1
  fetchData()
}

const addItem = () => {
  createForm.items.push({ orderId: undefined, orderNo: '', amount: undefined, remark: '' })
}

const removeItem = (index: number) => {
  createForm.items.splice(index, 1)
}

const openCreate = () => {
  Object.assign(createForm, {
    billType: '1',
    supplierId: undefined,
    billDate: today(),
    invoiceNo: '',
    remark: '',
    items: [{ orderId: undefined, orderNo: '', amount: undefined, remark: '' }]
  })
  // 采购单的行在别处会被改（收货、作废），每次开单重新取一次
  orderDetails.clear()
  attachmentFileList.value = []
  createVisible.value = true
}

const onAttachmentExceed = () => {
  ElMessage.warning('附件最多 6 个')
}

/** 走后端上传接口换取文件 ID，picture-card 用返回地址做本图预览 */
const uploadAttachment = async (options: {
  file: File
  onSuccess: (res: unknown) => void
  onError: (err: Error) => void
}) => {
  try {
    const res = await fileApi.uploadFile(options.file) as { id: number; url?: string }
    options.onSuccess(res)
  } catch (e) {
    options.onError(e as Error)
  }
}

const handleCreate = async () => {
  if (!createForm.supplierId) {
    ElMessage.warning('请选择供应商')
    return
  }
  if (!createForm.billDate) {
    ElMessage.warning('请选择票据日期')
    return
  }
  if (isInvoice.value && !createForm.invoiceNo.trim()) {
    ElMessage.warning('发票登记需填写发票号码')
    return
  }
  const filled = createForm.items.filter((row) => Number(row.amount) > 0)
  if (!filled.length) {
    ElMessage.warning('请至少填写一行结算金额')
    return
  }
  if (createForm.items.some((row) => !Number(row.amount) && row.orderId)) {
    ElMessage.warning('存在填了采购单但没填金额的明细行')
    return
  }
  const rowLevel = filled.map((row) => row.orderItemId).filter((id): id is number => Boolean(id))
  if (new Set(rowLevel).size !== rowLevel.length) {
    ElMessage.warning('同一采购明细不能重复登记，请合并成一行的结算金额')
    return
  }
  const fileIds = attachmentFileList.value
    .map((file) => file.response?.id)
    .filter((id): id is number => Boolean(id))
  const payload: FinanceBillSave = {
    billType: createForm.billType,
    supplierId: createForm.supplierId,
    billDate: createForm.billDate,
    invoiceNo: isInvoice.value ? createForm.invoiceNo.trim() : undefined,
    attachmentFileIds: fileIds.length ? JSON.stringify(fileIds) : undefined,
    remark: createForm.remark || undefined,
    items: filled.map((row) => ({
      orderId: row.orderId || undefined,
      orderItemId: row.orderItemId || undefined,
      // 数量只在按行核销时有意义：整单核销没有单一分母，写个数字反而误导对账
      quantity: row.orderItemId ? Number(row.quantity) || undefined : undefined,
      amount: Number(row.amount),
      remark: row.remark || undefined
    }))
  }
  submitting.value = true
  try {
    await financeApi.createBill(payload)
    ElMessage.success('结算单已保存，等待审核')
    createVisible.value = false
    fetchData()
  } catch {
    // 错误提示由 request 拦截器统一弹出
  } finally {
    submitting.value = false
  }
}

const openAudit = (row: FinanceBill) => {
  if (!row.id) return
  Object.assign(auditForm, {
    id: row.id,
    billNo: row.billNo,
    supplierName: row.supplierName,
    amount: row.amount,
    pass: true,
    auditRemark: ''
  })
  auditVisible.value = true
}

const handleAudit = async () => {
  if (!auditForm.id) return
  if (auditForm.pass === false && !auditForm.auditRemark.trim()) {
    ElMessage.warning('驳回时必须填写审核意见')
    return
  }
  submitting.value = true
  try {
    await financeApi.auditBill(auditForm.id, {
      pass: auditForm.pass,
      auditRemark: auditForm.auditRemark.trim() || undefined
    })
    ElMessage.success(auditForm.pass ? '已确认入账，往来台账已更新' : '结算单已驳回')
    auditVisible.value = false
    detailVisible.value = false
    fetchData()
  } catch {
    // 并发下状态已被他人改动时后端拦截，错误提示由 request 拦截器统一弹出
  } finally {
    submitting.value = false
  }
}

const handleCancel = async (row: FinanceBill) => {
  if (!row.id) return
  const confirmed = row.status === '1'
  try {
    await ElMessageBox.confirm(
      confirmed
        ? `作废 ${row.billNo} 会按已入账的明细写反向行，往来台账随即回冲，是否继续？`
        : `作废 ${row.billNo}？未入账的单据只改状态，不影响台账`,
      '作废结算单',
      { confirmButtonText: '确认作废', cancelButtonText: '取消', type: 'warning' }
    )
  } catch {
    return
  }
  try {
    await financeApi.cancelBill(row.id)
    ElMessage.success('结算单已作废')
    detailVisible.value = false
    fetchData()
  } catch {
    // 错误提示由 request 拦截器统一弹出
  }
}

const showDetail = async (row: FinanceBill) => {
  if (!row.id) return
  try {
    const res = await financeApi.getBillDetail(row.id)
    Object.assign(current, res)
    attachmentUrls.value = []
    fetchAttachments(res.attachmentFileIds)
    detailVisible.value = true
  } catch {
    // 错误提示由 request 拦截器统一弹出
  }
}

/** 附件字段存的是文件 ID 的 JSON 数组，逐个换取预览地址 */
const fetchAttachments = async (raw?: string) => {
  if (!raw) return
  let ids: unknown
  try {
    ids = JSON.parse(raw)
  } catch {
    return
  }
  if (!Array.isArray(ids)) return
  const urls = await Promise.all((ids as number[]).map(async (id) => {
    try {
      const res = await fileApi.getFilePreviewUrl(Number(id))
      return (res as unknown as string) || ''
    } catch {
      return ''
    }
  }))
  attachmentUrls.value = urls.filter((url) => url)
}

onMounted(() => {
  // 从应付台账带供应商下钻，名称只用于下拉首帧回显
  const supplierId = Number(route.query.supplierId)
  if (Number.isFinite(supplierId) && supplierId > 0) filter.supplierId = supplierId
  fetchData()
})
</script>

<style scoped lang="scss">
.items-block {
  width: 100%;
}

.items-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 8px;
}

.items-total {
  font-size: 13px;
  font-weight: 600;
  color: #1b2233;
}

.items-hint {
  margin-top: 4px;
  font-size: 12px;
  color: #8a94a6;
}

/* 下拉弹层被 teleport 出本组件，:deep 选不到 .el-select-dropdown__item，两端排布只能靠这两个 span 自己 float */
.item-option-label {
  float: left;
}

.item-option-amount {
  float: right;
  margin-left: 16px;
  font-size: 12px;
  color: #8a94a6;
}

.bill-detail {
  margin-bottom: 16px;

  :deep(.el-descriptions__label) {
    width: 96px;
    font-weight: 600;
  }
}

.bill-items {
  margin-top: 8px;
}

.attachment-block {
  margin-top: 16px;
}

.attachment-title {
  font-size: 13px;
  color: #5c6679;
  margin-bottom: 8px;
}

.attachment-img {
  width: 96px;
  height: 96px;
  border-radius: 8px;
  margin-right: 8px;
}
</style>
