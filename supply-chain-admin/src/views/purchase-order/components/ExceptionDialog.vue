<template>
  <BaseDialog
    :visible="visible"
    @update:visible="$emit('update:visible', $event)"
    title="采购单异常处理"
    width="700px"
  >
    <div v-if="order" class="exception-dialog">
      <!-- 订单基本信息 -->
      <div class="order-summary">
        <el-descriptions :column="2" border size="small">
          <el-descriptions-item label="采购单号" :span="2">{{ order.orderNo }}</el-descriptions-item>
          <el-descriptions-item label="供应商">{{ order.supplierName }}</el-descriptions-item>
          <el-descriptions-item label="当前状态">
            <el-tag :type="getStatusTag(order.status)" size="small">{{ getDictLabel('purchase_order_status', order.status)}}</el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="订单金额" :span="2">
            ¥{{ order.totalAmount?.toLocaleString(undefined, { minimumFractionDigits: 2 }) || '0.00' }}
          </el-descriptions-item>
        </el-descriptions>
      </div>

      <!-- 异常表单 -->
      <el-form :model="exceptionForm" label-width="100px" style="margin-top: 20px">
        <el-form-item label="异常类型" required>
          <el-select v-model="exceptionForm.abnormalType" placeholder="请选择异常类型" style="width:100%">
            <el-option
                v-for="item in getDictItems('abnormal_type')"
                :key="item.itemCode"
                :label="item.itemLabel"
                :value="item.itemValue"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="异常描述" required>
          <el-input 
            v-model="exceptionForm.description" 
            type="textarea" 
            :rows="4" 
            placeholder="请详细描述异常情况，包括问题、数量、原因等..." 
            maxlength="500"
            show-word-limit
          />
        </el-form-item>
      </el-form>

      <!-- 提示信息 -->
      <el-alert
        type="warning"
        :closable="false"
        show-icon
        style="margin-top: 16px"
      >
        <template #title>
          <div style="line-height: 1.8">
            <div><strong>说明：</strong></div>
            <div style="margin-top: 8px">• 此操作将由管理员标记该订单为异常状态</div>
            <div>• 提交后将同时通知门店和供应商</div>
            <div>• 供应商需在小程序端响应此异常</div>
            <div>• 后续处理在“履约异常管理”页面完成</div>
          </div>
        </template>
      </el-alert>
    </div>

    <template #footer>
      <el-button @click="$emit('update:visible', false)">取消</el-button>
      <el-button type="primary" :loading="submitLoading" @click="handleSubmit">
        提交异常
      </el-button>
    </template>
  </BaseDialog>
</template>

<script setup lang="ts">
import { ref, reactive, watch } from 'vue'
import BaseDialog from '@/components/BaseDialog.vue'
import { ElMessage } from 'element-plus'
import { abnormalApi } from '@/api'
import { useDict } from '@/utils/dict'

const { getDictLabel,getDictItems } = useDict()
interface OrderItem {
  id: number
  orderNo: string
  supplierName: string
  status: string
  totalAmount?: number
}

const props = defineProps<{ visible: boolean; order: OrderItem | null }>()
const emit = defineEmits<{ 'update:visible': [value: boolean]; 'success': [] }>()

const submitLoading = ref(false)

const exceptionForm = reactive({
  abnormalType: '',
  description: ''
})


const getStatusTag = (status?: string) => {
  const map: Record<string, string> = {
    '0': 'primary',
    '1': 'warning',
    '2': 'info',
    '3': 'info',
    '4': 'warning',
    '5': 'success',
    '6': 'danger'
  }
  return map[status || ''] || 'info'
}

// 提交异常
const handleSubmit = async () => {
  if (!props.order?.id) {
    return
  }
  
  if (!exceptionForm.abnormalType) {
    return ElMessage.warning('请选择异常类型')
  }
  
  if (!exceptionForm.description) {
    return ElMessage.warning('请填写异常描述')
  }

  submitLoading.value = true
  try {
    // 管理员标记异常，通知门店和供应商
    await abnormalApi.adminMark(props.order.id, {
      abnormalType: exceptionForm.abnormalType,
      description: exceptionForm.description
    })
    
    ElMessage.success('异常标记成功，已通知门店和供应商')
    emit('update:visible', false)
    emit('success')
    resetForm()
  } catch (error) {
    console.error('标记异常失败:', error)
    // 错误信息已在拦截器中显示
  } finally {
    submitLoading.value = false
  }
}

const resetForm = () => {
  exceptionForm.abnormalType = ''
  exceptionForm.description = ''
}

watch(() => props.visible, (newVal) => {
  if (!newVal) {
    resetForm()
  }
})
</script>

<style scoped lang="scss">
.exception-dialog {
  .order-summary {
    margin-bottom: 16px;
  }

  .existing-abnormals {
    margin-top: 20px;
  }
}
</style>
