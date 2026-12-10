<template>
  <!--
    直接采购建单/改单弹窗：选已审核要货单 + 选供应商，带出该供应商可供且有剩余的需求行，
    改数量与单价后保存，单据停在「待审核」，审核通过才通知供应商配货。
    传入 order 即编辑态：回显本单已有的行，本单占掉的量算回余量。
  -->
  <el-dialog
    :model-value="visible"
    :title="editing ? '编辑采购订单' : '新建采购订单'"
    width="1080px"
    destroy-on-close
    @update:model-value="emit('update:visible', $event)"
    @open="handleOpen"
  >
    <el-form label-width="88px" class="pick-form">
      <el-row :gutter="16">
        <el-col :span="12">
          <el-form-item label="要货单" required>
            <el-select
              v-model="requestIds"
              multiple
              filterable
              collapse-tags
              collapse-tags-tooltip
              :loading="requestLoading"
              placeholder="选择还有剩余需求的要货单"
              style="width: 100%"
              @change="loadCandidates"
            >
              <el-option
                v-for="item in requestOptions"
                :key="item.requestId"
                :label="`${item.requestNo} · ${item.storeName || '-'}`"
                :value="item.requestId"
              >
                <div class="option-row">
                  <span>{{ item.requestNo }}</span>
                  <span class="option-meta">
                    {{ item.storeName || '-' }} · {{ formatDateTimeMinute(item.expectedArrivalTime) || '-' }}
                    · 待采 {{ item.openItemCount ?? '-' }} 项
                  </span>
                </div>
              </el-option>
            </el-select>
          </el-form-item>
        </el-col>
        <el-col :span="12">
          <el-form-item label="供应商" required>
            <el-select
              v-model="supplierId"
              filterable
              :loading="supplierLoading"
              placeholder="选择已审核通过的供应商"
              style="width: 100%"
              @change="loadCandidates"
            >
              <el-option
                v-for="item in supplierOptions"
                :key="item.id"
                :label="item.supplierName"
                :value="item.id"
              >
                <div class="option-row">
                  <span>{{ item.supplierName }}</span>
                  <span class="option-meta">{{ item.supplierCode || '-' }}</span>
                </div>
              </el-option>
            </el-select>
          </el-form-item>
        </el-col>
      </el-row>
      <el-row :gutter="16">
        <el-col :span="12">
          <el-form-item label="期望到货">
            <el-date-picker
              v-model="form.deliveryTime"
              type="datetime"
              value-format="YYYY-MM-DD HH:mm:ss"
              placeholder="可留空，按供应商常规周期"
              style="width: 100%"
            />
          </el-form-item>
        </el-col>
        <el-col :span="12">
          <el-form-item label="备注">
            <el-input v-model="form.remark" maxlength="500" placeholder="采购说明，仅总部可见" />
          </el-form-item>
        </el-col>
      </el-row>
    </el-form>

    <el-table :data="rows" border v-loading="candidateLoading" max-height="380" size="small">
      <el-table-column width="46" align="center">
        <template #header>
          <el-checkbox
            :model-value="allChecked"
            :indeterminate="someChecked"
            :disabled="!rows.length"
            @change="toggleAll"
          />
        </template>
        <template #default="{ row }">
          <el-checkbox v-model="row.checked" />
        </template>
      </el-table-column>
      <el-table-column prop="requestNo" label="要货单号" width="150" show-overflow-tooltip />
      <el-table-column prop="storeName" label="门店" width="110" show-overflow-tooltip />
      <el-table-column prop="productName" label="商品名称" min-width="150" show-overflow-tooltip />
      <el-table-column prop="specification" label="规格" width="100" show-overflow-tooltip />
      <el-table-column label="单位" width="66" align="center">
        <template #default="{ row }">{{ getDictLabel('product_unit', row.unit) }}</template>
      </el-table-column>
      <el-table-column :label="editing ? '可购上限' : '剩余需求'" width="90" align="right">
        <template #default="{ row }">{{ formatQty(row.remainingQuantity) }}</template>
      </el-table-column>
      <el-table-column label="采购数量" width="120" align="center">
        <template #default="{ row }">
          <el-input-number
            v-model="row.quantity"
            :min="0"
            :max="Number(row.remainingQuantity)"
            :step="1"
            :precision="2"
            size="small"
            controls-position="right"
          />
        </template>
      </el-table-column>
      <el-table-column label="采购单价(元)" width="130" align="center">
        <template #default="{ row }">
          <el-input-number
            v-model="row.unitPrice"
            :min="0"
            :step="0.1"
            :precision="4"
            size="small"
            controls-position="right"
            :placeholder="'供货价'"
          />
        </template>
      </el-table-column>
      <el-table-column label="小计(元)" width="110" align="right">
        <template #default="{ row }">{{ formatMoney(row.checked ? (row.quantity || 0) * (row.unitPrice || 0) : 0) }}</template>
      </el-table-column>
      <template #empty>
        <el-empty :image-size="64" :description="emptyText" />
      </template>
    </el-table>

    <div class="summary-bar">
      <span class="summary-text">已选 <b>{{ checkedRows.length }}</b> 项</span>
      <span class="summary-amount">合计 <b>{{ formatMoney(totalAmount) }}</b></span>
      <p class="summary-tip">保存后单据为「待审核」，审核通过后供应商才能配货发货；需求数量会先占住，驳回或作废时退回。</p>
    </div>

    <template #footer>
      <el-button @click="emit('update:visible', false)">取消</el-button>
      <el-button
        v-permission="['purchaseOrder:create', 'purchaseOrder:edit']"
        type="primary"
        :loading="submitting"
        @click="submit"
      >
        保存
      </el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
/**
 * 直接采购建单/改单：候选行由后端按 product_supplier_binding 过滤，页面不判绑定关系。
 * 建单时数量默认剩余需求、单价默认供货价；编辑时两者都取本单已存的值，未勾的行不进 items。
 */
import { computed, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { purchaseOrderApi, supplierApi } from '@/api'
import { useDict } from '@/utils/dict'
import { formatDateTimeMinute } from '@/utils/date'
import { formatMoney, formatQty } from '@/utils/format'
import type { ManualPurchaseCandidate, ManualPurchaseRequestOption, PurchaseOrder } from '../types'
import type { PageResult } from '@/views/purchase-request/types'

/** 候选行 + 表单态：勾选、数量、单价都只活在本弹窗 */
interface CandidateRow extends ManualPurchaseCandidate {
  checked: boolean
  quantity: number
  unitPrice: number | null
}

interface SupplierOption {
  id: number
  supplierName: string
  supplierCode?: string
  /** 停用（status 非 0）或未审核通过的供应商下不了单 */
  auditStatus?: string
}

const props = defineProps<{
  visible: boolean
  /** 传入即编辑态，只用于待审核的单，入口按钮已由父页面按状态和权限藏好 */
  order?: PurchaseOrder | null
}>()

const emit = defineEmits<{
  'update:visible': [value: boolean]
  /** 保存成功（新建或改单），父页面刷新列表与统计 */
  saved: []
}>()

const { getDictLabel } = useDict()

const editing = computed(() => !!props.order)
/** 编辑态下余量含本单自己的占用，列名与超限提示都要跟着换口径 */
const limitLabel = computed(() => (editing.value ? '可购上限' : '剩余需求'))

const requestIds = ref<number[]>([])
const supplierId = ref<number | undefined>(undefined)
const form = ref<{ deliveryTime: string; remark: string }>({ deliveryTime: '', remark: '' })

const requestOptions = ref<ManualPurchaseRequestOption[]>([])
const supplierOptions = ref<SupplierOption[]>([])
const rows = ref<CandidateRow[]>([])

const requestLoading = ref(false)
const supplierLoading = ref(false)
const candidateLoading = ref(false)
const submitting = ref(false)

const checkedRows = computed(() => rows.value.filter((row) => row.checked && Number(row.quantity) > 0))
const totalAmount = computed(() =>
  checkedRows.value.reduce((sum, row) => sum + (row.quantity || 0) * (row.unitPrice || 0), 0)
)
const allChecked = computed(() => rows.value.length > 0 && rows.value.every((row) => row.checked))
const someChecked = computed(() => rows.value.some((row) => row.checked) && !allChecked.value)

const emptyText = computed(() => {
  if (!requestIds.value.length) return '先选择要货单'
  if (!supplierId.value) return '再选择供应商'
  return '这些要货单里没有该供应商可供、且还有剩余的需求'
})

/** 只列还有剩余需求的要货单：需求买满或已进询价流程的单会被服务端筛掉 */
const fetchRequests = async () => {
  requestLoading.value = true
  try {
    const res = (await purchaseOrderApi.manualRequests()) as unknown as ManualPurchaseRequestOption[]
    requestOptions.value = res || []
  } catch {
    // 错误提示由 request 拦截器统一弹出
    requestOptions.value = []
  } finally {
    requestLoading.value = false
  }
}

/** 停用或未通过审核的供应商下不了单，直接不进选项；每次打开都重取，刚审核过的供应商要能马上建单 */
const fetchSuppliers = async () => {
  supplierLoading.value = true
  try {
    const res = (await supplierApi.getList({ pageNum: 1, pageSize: 100, status: '0' })) as unknown as PageResult<SupplierOption>
    supplierOptions.value = (res.records || []).filter((item) => item.auditStatus === '1')
  } catch {
    supplierOptions.value = []
  } finally {
    supplierLoading.value = false
  }
}

/** 候选行转表单行：编辑态只有本单已占的行默认勾上，新带出的余量行要人再点一下才算加购 */
const toRow = (item: ManualPurchaseCandidate): CandidateRow => {
  const ordered = Number(item.orderedQuantity ?? 0)
  const price = ordered > 0 ? item.orderedPrice : item.supplyPrice
  return {
    ...item,
    checked: ordered > 0 || !editing.value,
    quantity: ordered > 0 ? ordered : Number(item.remainingQuantity),
    unitPrice: price == null ? null : Number(price)
  }
}

/** 要货单与供应商都选定后才拉候选行，避免空条件下扫全表；编辑态把本单占用算回余量 */
const loadCandidates = async () => {
  rows.value = []
  if (!requestIds.value.length || !supplierId.value) return
  candidateLoading.value = true
  try {
    const res = (await purchaseOrderApi.manualCandidates(
      requestIds.value, supplierId.value, props.order?.id
    )) as unknown as ManualPurchaseCandidate[]
    rows.value = (res || []).map(toRow)
  } catch {
    rows.value = []
  } finally {
    candidateLoading.value = false
  }
}

/** 编辑回显：表头取自列表行，明细由服务端返回本单已占的行加同批要货单的可用需求 */
const prefillOrder = async () => {
  const order = props.order
  if (!order) return
  // 表头先回填：保存是整单覆盖，漏了这两项会把已填的到货时间与说明清成空
  form.value = { deliveryTime: order.deliveryTime || '', remark: order.remark || '' }
  candidateLoading.value = true
  try {
    const res = (await purchaseOrderApi.manualRows(order.id)) as unknown as ManualPurchaseCandidate[]
    rows.value = (res || []).map(toRow)
    requestIds.value = [...new Set(rows.value.map((row) => row.requestId))]
    // 被本单买满的要货单已经退出可选列表，按回显行补上，否则多选框里只剩一串 ID
    const known = new Set(requestOptions.value.map((item) => item.requestId))
    rows.value.forEach((row) => {
      if (known.has(row.requestId)) return
      known.add(row.requestId)
      requestOptions.value.push({ requestId: row.requestId, requestNo: row.requestNo, storeName: row.storeName })
    })
    // 供应商可能在建单后被停用或撤回审核，不在可选列表里时按单据上的名称补一项，否则下拉只剩 ID
    if (order.supplierId && !supplierOptions.value.some((item) => item.id === order.supplierId)) {
      supplierOptions.value.unshift({ id: order.supplierId, supplierName: order.supplierName })
    }
    supplierId.value = order.supplierId
  } catch {
    rows.value = []
  } finally {
    candidateLoading.value = false
  }
}

const toggleAll = (value: boolean) => {
  rows.value.forEach((row) => {
    row.checked = !!value
  })
}

/** 选项先就位再回显，否则补进去的要货单和供应商会被随后的列表覆盖掉 */
const handleOpen = async () => {
  requestIds.value = []
  supplierId.value = undefined
  form.value = { deliveryTime: '', remark: '' }
  rows.value = []
  await Promise.all([fetchRequests(), fetchSuppliers()])
  if (props.order) await prefillOrder()
}

const submit = async () => {
  if (!requestIds.value.length) return ElMessage.warning('请选择要货单')
  if (!supplierId.value) return ElMessage.warning('请选择供应商')
  if (!checkedRows.value.length) return ElMessage.warning('请至少勾选一条采购商品')
  const noPrice = checkedRows.value.find((row) => !row.unitPrice || row.unitPrice <= 0)
  if (noPrice) return ElMessage.warning(`请填写「${noPrice.productName}」的采购单价`)
  const over = checkedRows.value.find((row) => row.quantity > Number(row.remainingQuantity))
  if (over) return ElMessage.warning(`「${over.productName}」采购数量不能超过${limitLabel.value} ${formatQty(over.remainingQuantity)}`)

  submitting.value = true
  const payload = {
    supplierId: supplierId.value,
    deliveryTime: form.value.deliveryTime || undefined,
    remark: form.value.remark || undefined,
    items: checkedRows.value.map((row) => ({
      aggItemId: row.aggItemId,
      quantity: row.quantity,
      unitPrice: row.unitPrice as number
    }))
  }
  try {
    if (props.order) {
      await purchaseOrderApi.manualUpdate(props.order.id, payload)
      ElMessage.success('修改已保存，仍停在待审核')
    } else {
      await purchaseOrderApi.manualCreate(payload)
      ElMessage.success('采购单已保存，等待审核')
    }
    emit('saved')
    emit('update:visible', false)
  } catch {
    // 错误提示由 request 拦截器统一弹出
  } finally {
    submitting.value = false
  }
}
</script>

<style scoped>
.pick-form {
  margin-bottom: 4px;
}

.option-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
}

.option-meta {
  font-size: 12px;
  color: #8a94a6;
}

.summary-bar {
  display: flex;
  align-items: center;
  gap: 18px;
  flex-wrap: wrap;
  margin-top: 12px;
}

.summary-text,
.summary-amount {
  font-size: 13px;
  color: #5c6679;
}

.summary-bar b {
  color: #006be6;
  font-variant-numeric: tabular-nums;
}

.summary-tip {
  flex: 1 1 320px;
  margin: 0;
  font-size: 12px;
  color: #8a94a6;
}
</style>
