<template>
  <!--
    审核直接采购单：先看明细与审批风险核对，再决定通过或驳回。
    通过后系统才补履约记录并通知供应商；驳回会把这张单占用的需求数量退回汇总。
  -->
  <el-dialog
    :model-value="visible"
    title="审核采购单"
    width="900px"
    destroy-on-close
    @update:model-value="emit('update:visible', $event)"
    @open="loadDetail"
  >
    <el-descriptions :column="2" border size="small" class="summary-block">
      <el-descriptions-item label="采购单号">{{ detail?.orderNo || '-' }}</el-descriptions-item>
      <el-descriptions-item label="供应商">{{ detail?.supplierName || '-' }}</el-descriptions-item>
      <el-descriptions-item label="总金额">{{ formatMoney(detail?.totalAmount) }}</el-descriptions-item>
      <el-descriptions-item label="制单人">{{ detail?.operatorName || '-' }}</el-descriptions-item>
      <el-descriptions-item label="创建时间">{{ formatDateTimeMinute(detail?.createTime) || '-' }}</el-descriptions-item>
      <el-descriptions-item label="期望到货">{{ formatDateTimeMinute(detail?.deliveryTime) || '-' }}</el-descriptions-item>
      <el-descriptions-item label="采购说明" :span="2">{{ detail?.remark || '-' }}</el-descriptions-item>
    </el-descriptions>

    <ApprovalRiskPanel doc-type="purchase_order" :doc-id="order?.id" />

    <el-table :data="detail?.items || []" border stripe size="small" v-loading="loading" max-height="300">
      <el-table-column type="index" label="序号" width="56" align="center" />
      <el-table-column prop="storeName" label="门店" width="120" show-overflow-tooltip />
      <el-table-column prop="productName" label="商品名称" min-width="150" show-overflow-tooltip />
      <el-table-column prop="specification" label="规格" width="100" show-overflow-tooltip />
      <el-table-column label="单位" width="70" align="center">
        <template #default="{ row }">{{ getDictLabel('product_unit', row.unit) }}</template>
      </el-table-column>
      <el-table-column label="数量" width="90" align="right">
        <template #default="{ row }">{{ formatQty(row.quantity) }}</template>
      </el-table-column>
      <el-table-column label="单价(元)" width="100" align="right">
        <template #default="{ row }">{{ formatUnitPrice(row.unitPrice) }}</template>
      </el-table-column>
      <el-table-column label="小计(元)" width="110" align="right">
        <template #default="{ row }">{{ formatMoney((row.unitPrice || 0) * (row.quantity || 0)) }}</template>
      </el-table-column>
    </el-table>

    <el-radio-group v-model="result" class="result-block">
      <el-radio value="pass">通过</el-radio>
      <el-radio value="reject">驳回</el-radio>
    </el-radio-group>
    <el-input
      v-if="result === 'reject'"
      v-model="auditRemark"
      type="textarea"
      :rows="3"
      maxlength="200"
      placeholder="请输入驳回原因（必填），制单人会据此改单后重新提交"
    />

    <template #footer>
      <el-button @click="emit('update:visible', false)">取消</el-button>
      <el-button v-permission="'purchaseOrder:audit'" type="primary" :loading="submitting" @click="submit">
        {{ result === 'pass' ? '确认通过' : '确认驳回' }}
      </el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { ref } from 'vue'
import { ElMessage } from 'element-plus'
import ApprovalRiskPanel from '@/components/ApprovalRiskPanel.vue'
import { purchaseOrderApi } from '@/api'
import { useDict } from '@/utils/dict'
import { formatDateTimeMinute } from '@/utils/date'
import { formatMoney, formatQty, formatUnitPrice } from '@/utils/format'
import type { PurchaseOrder } from '../types'

const props = defineProps<{
  visible: boolean
  /** 列表行传入的最小字段，明细在弹窗里重新拉一次，避免用陈旧行审核 */
  order: Pick<PurchaseOrder, 'id'> | null
}>()

const emit = defineEmits<{
  'update:visible': [value: boolean]
  audited: []
}>()

const { getDictLabel } = useDict()

const loading = ref(false)
const submitting = ref(false)
const detail = ref<PurchaseOrder | null>(null)
const result = ref<'pass' | 'reject'>('pass')
const auditRemark = ref('')

const loadDetail = async () => {
  result.value = 'pass'
  auditRemark.value = ''
  detail.value = null
  if (!props.order?.id) return
  loading.value = true
  try {
    detail.value = (await purchaseOrderApi.getDetail(props.order.id)) as unknown as PurchaseOrder
  } catch {
    // 错误提示由 request 拦截器统一弹出
  } finally {
    loading.value = false
  }
}

const submit = async () => {
  if (!props.order?.id) return
  if (result.value === 'reject' && !auditRemark.value.trim()) {
    return ElMessage.warning('请输入驳回原因')
  }
  submitting.value = true
  try {
    await purchaseOrderApi.manualAudit(props.order.id, {
      pass: result.value === 'pass',
      auditRemark: auditRemark.value.trim() || undefined
    })
    ElMessage.success(result.value === 'pass' ? '审核通过，已通知供应商配货' : '已驳回，需求数量已退回汇总')
    emit('audited')
    emit('update:visible', false)
  } catch {
    // 错误提示由 request 拦截器统一弹出
  } finally {
    submitting.value = false
  }
}
</script>

<style scoped>
.summary-block {
  margin-bottom: 16px;
}

.result-block {
  display: block;
  margin: 16px 0 12px;
}
</style>
