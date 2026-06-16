<template>
  <BaseDialog
    :visible="visible"
    @update:visible="$emit('update:visible', $event)"
    title="供应商响应异常"
    width="600px"
  >
    <el-form ref="formRef" :model="form" :rules="rules" label-width="100px">
      <el-form-item label="回复内容" prop="response">
        <el-input
          v-model="form.response"
          type="textarea"
          :rows="6"
          placeholder="请输入您的处理方案和回复..."
        />
      </el-form-item>
      
      <el-alert
        type="info"
        :closable="false"
        style="margin-top: 10px"
      >
        <template #default>
          <div>提示：请及时响应异常，避免升级处理</div>
        </template>
      </el-alert>
    </el-form>

    <template #footer>
      <el-button @click="$emit('update:visible', false)">取消</el-button>
      <el-button type="primary" :loading="submitLoading" @click="handleSubmit">
        提交回复
      </el-button>
    </template>
  </BaseDialog>
</template>

<script setup lang="ts">
import { ref, reactive } from 'vue'
import BaseDialog from '@/components/BaseDialog.vue'
import { ElMessage } from 'element-plus'
import { abnormalApi } from '@/api'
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
  response: ''
})

const rules = {
  response: [
    { required: true, message: '请输入回复内容', trigger: 'blur' },
    { min: 10, message: '回复内容至少10个字符', trigger: 'blur' }
  ]
}

// 提交响应
const handleSubmit = async () => {
  if (!formRef.value) return
  
  await formRef.value.validate(async (valid: boolean) => {
    if (!valid) return
    
    submitLoading.value = true
    try {
      await abnormalApi.supplierRespond(props.abnormalId, {
        response: form.response
      })
      
      ElMessage.success('响应提交成功')
      emit('update:visible', false)
      emit('success')
      resetForm()
    } catch (error) {
      console.error('提交响应失败:', error)
      ElMessage.error('提交响应失败')
    } finally {
      submitLoading.value = false
    }
  })
}

// 重置表单
const resetForm = () => {
  form.response = ''
  formRef.value?.clearValidate()
}
</script>
