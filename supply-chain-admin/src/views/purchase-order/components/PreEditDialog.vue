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
      <el-button type="primary" :loading="submitLoading" @click="handleSave">保存修改</el-button>
    </template>
  </BaseDialog>
</template>

<script setup lang="ts">
/**
 * 采购单预编辑弹窗：配货前调整预计到货日、备注与商品单价。
 * 数据来源：purchaseOrderApi.getDetail / preEditUpdate。
 */
import { ref, reactive, watch } from 'vue'
import BaseDialog from '@/components/BaseDialog.vue'
import { ElMessage } from 'element-plus'
import { purchaseOrderApi } from '@/api'
import { useDict } from '@/utils/dict'

const { getDictLabel } = useDict()

type TagType = 'success' | 'warning' | 'info' | 'danger' | 'primary'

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
}

interface OrderItem {
  id: number
  orderNo: string
  supplierName: string
  totalAmount: number
  status: string
  items?: OrderItemLine[]
}

const props = defineProps<{ visible: boolean; order: OrderItem | null }>()
const emit = defineEmits<{ 'update:visible': [value: boolean]; 'success': [] }>()

const submitLoading = ref(false)
const editForm = reactive({
  expectedDate: '',
  remark: '',
  items: [] as OrderItemLine[]
})

/** 履约状态 → 标签色（与列表页状态码口径一致） */
const STATUS_TAGS: Record<string, TagType> = {
  '0': 'primary',
  '1': 'warning',
  '2': 'info',
  '3': 'info',
  '4': 'warning',
  '5': 'success',
  '6': 'danger',
  '7': 'primary',
  '8': 'warning'
}

const getStatusTag = (status?: string): TagType => STATUS_TAGS[status || ''] || 'info'

/** 拉取采购单详情并回填可编辑字段 */
const fetchDetail = async (id: number) => {
  try {
    const res = (await purchaseOrderApi.getDetail(id)) as OrderDetail | null
    if (res) {
      editForm.items = res.items || []
      editForm.remark = res.remark || ''
    }
  } catch {
    // 错误提示由 request 拦截器统一弹出，页面不再重复 toast
  }
}

/** 提交预编辑：更新预计到货日、备注与商品单价 */
const handleSave = async () => {
  if (!props.order?.id) {
    ElMessage.error('采购单ID不存在')
    return
  }

  submitLoading.value = true
  try {
    const params = {
      orderId: props.order.id,
      expectedDate: editForm.expectedDate ? new Date(editForm.expectedDate).toISOString() : undefined,
      remark: editForm.remark || '',
      items: editForm.items.map((item) => ({
        id: item.id,
        unitPrice: item.unitPrice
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

watch(() => props.visible, (val) => {
  if (val && props.order?.id) {
    fetchDetail(props.order.id)
  }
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
