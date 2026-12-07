<template>
  <BaseDialog 
    :model-value="visible" 
    @update:model-value="$emit('update:visible', $event)" 
    title="采购单预编辑" 
    width="900px"
  >
    <div v-if="order">
      <div class="order-summary">
        <el-descriptions :column="2" border size="small">
          <el-descriptions-item label="采购单号">{{ order.orderNo }}</el-descriptions-item>
          <el-descriptions-item label="供应商">{{ order.supplierName }}</el-descriptions-item>
          <el-descriptions-item label="总金额">¥{{ order.totalAmount?.toLocaleString(undefined, { minimumFractionDigits: 2 }) || '0.00' }}</el-descriptions-item>
          <el-descriptions-item label="当前状态">
            <el-tag :type="getStatusTag(order.status)" size="small">{{  getDictLabel('purchase_order_status', order.status) }}</el-tag>
          </el-descriptions-item>
        </el-descriptions>
      </div>

      <AiPurchaseDraftPanel :draft="aiDraft" />

      <el-form :model="editForm" label-width="100px" style="margin-top: 20px">
        <el-form-item label="预计到货日">
          <el-date-picker v-model="editForm.expectedDate" type="date" placeholder="选择日期" style="width:100%" />
        </el-form-item>
        <el-form-item label="备注说明">
          <el-input v-model="editForm.remark" type="textarea" :rows="3" placeholder="请输入备注信息" />
        </el-form-item>
        
        <div class="table-title">商品明细</div>
        <el-table :data="editForm.items" border stripe highlight-current-row size="small">
          <el-table-column type="index" label="序号" width="60" align="center" />
          <el-table-column prop="productName" label="商品名称" min-width="150" />
          <el-table-column prop="productCode" label="商品编码" width="120" />
          <el-table-column prop="specification" label="规格" width="100" />
          <el-table-column prop="unit" label="单位" width="70" align="center">
            <template #default="{ row }">{{ getDictLabel('product_unit', row.unit) }}</template>
          </el-table-column>
          <el-table-column prop="quantity" label="数量" width="90" align="right" />
          <el-table-column prop="unitPrice" label="单价(元)" width="110" align="right">
            <template #default="{ row }">
              <el-input-number v-model="row.unitPrice" :precision="2" :step="0.1" :min="0" size="small" controls-position="right" style="width:100%" />
            </template>
          </el-table-column>
          <el-table-column prop="subtotal" label="小计(元)" width="120" align="right">
            <template #default="{ row }">¥{{ ((row.unitPrice || 0) * (row.quantity || 0)).toLocaleString(undefined, { minimumFractionDigits: 2 }) }}</template>
          </el-table-column>
        </el-table>
      </el-form>
    </div>
    <template #footer>
      <el-button @click="$emit('update:visible', false)">取消</el-button>
      <el-button type="primary" :loading="submitLoading" :disabled="detailLoading" @click="handleSave">保存修改</el-button>
    </template>
  </BaseDialog>
</template>

<script setup lang="ts">
/**
 * 采购单预编辑弹窗：配货前调整预计到货日、备注与商品单价。
 * 数据来源：purchaseOrderApi.getDetail / getAiDraft / preEditUpdate。
 */
import { ref, reactive, watch } from 'vue'
import BaseDialog from '@/components/BaseDialog.vue'
import AiPurchaseDraftPanel from './AiPurchaseDraftPanel.vue'
import { ElMessage } from 'element-plus'
import { purchaseOrderApi } from '@/api'
import { useDict } from '@/utils/dict'
import { formatDate } from '@/utils/date'
import { PURCHASE_ORDER_STATUS_TAGS, getStatusTagType } from '@/utils/status'
import type { AiPurchaseDraft } from '../types'

const { getDictLabel } = useDict()

/** 采购单商品明细行（可编辑单价） */
interface OrderItemLine {
  id?: number
  productName?: string
  productCode?: string
  specification?: string
  unit?: string
  quantity?: number
  unitPrice?: number
}

/** 预编辑回填的详情数据 */
interface OrderDetail {
  items?: OrderItemLine[]
  remark?: string
  deliveryTime?: string
}

interface OrderItem {
  id: number
  orderNo: string
  supplierName: string
  totalAmount: number
  status: string
}

const props = defineProps<{ visible: boolean; order: OrderItem | null }>()
const emit = defineEmits<{ 'update:visible': [value: boolean]; 'success': [] }>()

const submitLoading = ref(false)
const detailLoading = ref(false)
const aiDraft = ref<AiPurchaseDraft | null>(null)
const adoptedTaskId = ref<number | undefined>(undefined)
const editForm = reactive({
  expectedDate: null as Date | null,
  remark: '',
  items: [] as OrderItemLine[]
})

/** 履约状态 → 标签色（与列表页状态码口径一致） */
const getStatusTag = (status?: string) => getStatusTagType(PURCHASE_ORDER_STATUS_TAGS, status)

let loadToken = 0

/**
 * 详情与草稿建议一起拉：备注是否预填要等两边的值都到手才能判，
 * 分开发请求会让先回来的那次判错，把 aiTaskId 带到一个没被 AI 填过的表单上。
 */
const fetchDetail = async (id: number) => {
  const token = ++loadToken
  detailLoading.value = true
  try {
    const [res, draft] = await Promise.all([
      purchaseOrderApi.getDetail(id).catch(() => null) as Promise<OrderDetail | null>,
      purchaseOrderApi.getAiDraft(id).catch(() => null) as Promise<AiPurchaseDraft | null>
    ])
    if (token !== loadToken) return
    editForm.items = res?.items || []
    editForm.remark = res?.remark || ''
    editForm.expectedDate = res?.deliveryTime ? new Date(res.deliveryTime) : null
    aiDraft.value = draft
    // 只填空备注：采购员写过的话不能被模型盖掉；预填成立才登记 aiTaskId
    const suggested = draft?.aiReason === 'READY' ? (draft.rationale || '').trim() : ''
    if (draft?.aiTaskId && suggested && !editForm.remark.trim()) {
      // rationale 是 text 列，remark 只有 500：超长先截，否则保存被数据库挡回来
      editForm.remark = suggested.slice(0, 500)
      adoptedTaskId.value = draft.aiTaskId
    }
  } catch {
    // 错误提示由 request 拦截器统一弹出，页面不再重复 toast
  } finally {
    if (token === loadToken) {
      detailLoading.value = false
    }
  }
}

/** 切换单据时清空上一单的数据，避免加载完成前提交错误明细 */
const resetEditForm = () => {
  editForm.expectedDate = null
  editForm.remark = ''
  editForm.items = []
  aiDraft.value = null
  adoptedTaskId.value = undefined
}

/** 提交预编辑：更新预计到货日、备注与商品单价 */
const handleSave = async () => {
  if (!props.order?.id) {
    ElMessage.error('采购单ID不存在')
    return
  }
  if (detailLoading.value) {
    return
  }

  submitLoading.value = true
  try {
    const params = {
      orderId: props.order.id,
      expectedDate: editForm.expectedDate ? `${formatDate(editForm.expectedDate)}T00:00:00` : undefined,
      remark: editForm.remark || '',
      aiTaskId: adoptedTaskId.value,
      items: editForm.items.map((item) => ({
        id: item.id!,
        unitPrice: item.unitPrice ?? 0
      }))
    }

    await purchaseOrderApi.preEditUpdate(params)
    ElMessage.success('采购单信息更新成功')
    emit('update:visible', false)
    emit('success')
  } catch (error) {
    // 错误提示由 request 拦截器统一弹出，页面不再重复 toast
  } finally {
    submitLoading.value = false
  }
}

watch([() => props.visible, () => props.order?.id], ([visible, id]) => {
  if (!visible || !id) return
  resetEditForm()
  fetchDetail(id)
})
</script>

<style scoped>
.order-summary {
  margin-bottom: 20px;
}
.table-title {
  font-size: 13px;
  font-weight: 600;
  color: #5c6679;
  margin: 16px 0 12px;
}
</style>
