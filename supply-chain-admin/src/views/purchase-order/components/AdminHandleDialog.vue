<template>
  <BaseDialog
    :model-value="visible"
    @update:model-value="$emit('update:visible', $event)"
    title="管理员处理异常"
    width="700px"
  >
    <el-form ref="formRef" :model="form" :rules="rules" label-width="120px">
      <el-form-item label="处理方式" prop="handleMethod">
        <el-select v-model="form.handleMethod" placeholder="请选择处理方式" style="width: 100%">
          <el-option
              v-for="item in getDictItems('handle_method')"
              :key="item.itemCode"
              :label="item.itemLabel"
              :value="item.itemValue"
          />
        </el-select>
      </el-form-item>

      <!-- 退款金额（部分退款/全额退款时显示） -->
      <el-form-item
        v-if="form.handleMethod === '2' || form.handleMethod === '3'"
        label="退款金额"
        prop="refundAmount"
      >
        <el-input-number
          v-model="form.refundAmount"
          :min="0"
          :precision="2"
          :step="100"
          placeholder="请输入退款金额"
          style="width: 100%"
        />
        <div class="form-tip">单位：元</div>
      </el-form-item>

      <!-- 赔偿金额（赔偿处理时显示） -->
      <el-form-item
        v-if="form.handleMethod === '4'"
        label="赔偿金额"
        prop="compensationAmount"
      >
        <el-input-number
          v-model="form.compensationAmount"
          :min="0"
          :precision="2"
          :step="100"
          placeholder="请输入赔偿金额"
          style="width: 100%"
        />
        <div class="form-tip">单位：元</div>
      </el-form-item>

      <el-form-item label="管理员备注" prop="adminRemark">
        <el-input
          v-model="form.adminRemark"
          type="textarea"
          :rows="4"
          placeholder="请填写处理说明和备注..."
        />
      </el-form-item>

      <el-alert
        type="warning"
        :closable="false"
      >
        <template #default>
          <div>注意：处理后将更新异常状态并重新计算供应商评分</div>
        </template>
      </el-alert>
    </el-form>

    <template #footer>
      <el-button @click="$emit('update:visible', false)">取消</el-button>
      <el-button type="primary" :loading="submitLoading" @click="handleSubmit">
        确认处理
      </el-button>
    </template>
  </BaseDialog>
</template>

<script setup lang="ts">
/**
 * 管理员处理履约异常弹窗：选择处理方式、填写退款/赔偿金额与备注后提交。
 * 数据来源：abnormalApi.adminHandle。
 */
import { ref, reactive, watch } from 'vue'
import BaseDialog from '@/components/BaseDialog.vue'
import { ElMessage } from 'element-plus'
import { abnormalApi } from '@/api'
import { useDict } from '@/utils/dict'

const { getDictLabel,getDictItems } = useDict()
const props = defineProps<{
  visible: boolean
  abnormalId: number
}>()

const emit = defineEmits<{
  'update:visible': [value: boolean]
  'success': []
}>()

const formRef = ref()
const submitLoading = ref(false)

const form = reactive({
  handleMethod: undefined as string | undefined,
  refundAmount: undefined as number | undefined,
  compensationAmount: undefined as number | undefined,
  adminRemark: ''
})

const rules = {
  handleMethod: [
    { required: true, message: '请选择处理方式', trigger: 'change' }
  ],
  refundAmount: [
    { required: true, message: '请输入退款金额', trigger: 'blur' }
  ],
  compensationAmount: [
    { required: true, message: '请输入赔偿金额', trigger: 'blur' }
  ]
}

// 提交处理
const handleSubmit = async () => {
  if (!formRef.value) return

  await formRef.value.validate(async (valid: boolean) => {
    if (!valid) return

    submitLoading.value = true
    try {
      await abnormalApi.adminHandle(props.abnormalId, {
        handleMethod: form.handleMethod!,
        refundAmount: form.refundAmount,
        compensationAmount: form.compensationAmount,
        adminRemark: form.adminRemark
      })

      ElMessage.success('处理成功')
      emit('update:visible', false)
      emit('success')
      resetForm()
    } catch {
      // 错误提示由 request 拦截器统一弹出，页面不再重复 toast
    } finally {
      submitLoading.value = false
    }
  })
}

/** 重置表单并清除校验状态 */
const resetForm = () => {
  form.handleMethod = undefined
  form.refundAmount = undefined
  form.compensationAmount = undefined
  form.adminRemark = ''
  formRef.value?.clearValidate()
}

watch(() => props.visible, (newVal) => {
  if (!newVal) {
    resetForm()
  }
})
</script>

<style scoped lang="scss">
.form-tip {
  font-size: 12px;
  color: #8a94a6;
  margin-top: 4px;
}
</style>
