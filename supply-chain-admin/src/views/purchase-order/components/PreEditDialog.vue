<template>
  <BaseDialog 
    :visible="visible" 
    @update:visible="$emit('update:visible', $event)" 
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
import { ref, reactive, watch } from 'vue'
import BaseDialog from '@/components/BaseDialog.vue'
import { ElMessage } from 'element-plus'
import { purchaseOrderApi } from '@/api'
import { useDict } from '@/utils/dict'

const { getDictLabel } = useDict()
interface OrderItem {
  id: number
  orderNo: string
  supplierName: string
  totalAmount: number
  status: string
  items?: any[]
}

const props = defineProps<{ visible: boolean; order: OrderItem | null }>()
const emit = defineEmits<{ 'update:visible': [value: boolean]; 'success': [] }>()

const submitLoading = ref(false)
const editForm = reactive({
  expectedDate: '',
  remark: '',
  items: [] as any[]
})

const getStatusTag = (status?: string) => {
  const map: Record<string, string> = {
    '待配货': 'primary',
    '配货中': 'warning',
    '已发货': 'info',
    '门店待收货': 'warning',
    '已完结': 'success',
    '履约异常': 'danger'
  }
  return map[status || ''] || 'info'
}

const fetchDetail = async (id: number) => {
  try {
    const res:any = await purchaseOrderApi.getDetail(id)
    if (res) {
      editForm.items = res.items || []
      editForm.remark = res.remark || ''
    }
  } catch (error) {
    console.error('获取采购单详情失败:', error)
    ElMessage.error('获取采购单详情失败')
  }
}

const handleSave = async () => {
  if (!props.order?.id) {
    ElMessage.error('采购单ID不存在')
    return
  }

  submitLoading.value = true
  try {
    // ⭐ 构造请求参数
    const params = {
      orderId: props.order.id,
      expectedDate: editForm.expectedDate ? new Date(editForm.expectedDate).toISOString() : undefined,
      remark: editForm.remark || '',
      items: editForm.items.map(item => ({
        id: item.id,
        unitPrice: item.unitPrice
      }))
    }

    await purchaseOrderApi.preEditUpdate(params)
    ElMessage.success('采购单信息更新成功')
    emit('update:visible', false)
    emit('success')
  } catch (error: any) {
    console.error('保存失败:', error)
    ElMessage.error(error.message || '保存失败')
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
  font-size: 14px;
  font-weight: 600;
  color: #374151;
  margin: 16px 0 12px;
}
</style>
