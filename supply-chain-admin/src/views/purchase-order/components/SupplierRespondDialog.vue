<template>
  <BaseDialog
    :model-value="visible"
    @update:model-value="$emit('update:visible', $event)"
    title="供应商响应异常"
    width="600px"
  >
    <AiAbnormalDraftPanel
      mode="respond"
      :draft="draft"
      :generating="generating"
      :ready="ready"
      @generate="generate(props.abnormalId)"
      @apply-reply="applyReply"
    />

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
/**
 * 供应商响应异常弹窗：填写处理方案回复异常单。
 * AI 草稿只填不发：aiTaskId 随本次提交带回，不带时按人工填写处理。
 * 数据来源：abnormalApi.supplierRespond。
 */
import { ref, reactive, watch } from 'vue'
import BaseDialog from '@/components/BaseDialog.vue'
import AiAbnormalDraftPanel from './AiAbnormalDraftPanel.vue'
import { ElMessage } from 'element-plus'
import { abnormalApi } from '@/api'
import { useAiAbnormalDraft } from '@/utils/useAiAbnormalDraft'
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
const { draft, generating, ready, adoptedTaskId, load, generate, markApplied, reset } = useAiAbnormalDraft()

const form = reactive({
  response: ''
})

const rules = {
  response: [
    { required: true, message: '请输入回复内容', trigger: 'blur' },
    { min: 10, message: '回复内容至少10个字符', trigger: 'blur' }
  ]
}

/** 填入后清掉上一次提交留下的校验红字，否则内容已经够了提示还在 */
const applyReply = (value: string) => {
  form.response = value
  markApplied()
  formRef.value?.clearValidate('response')
}

// 提交响应
const handleSubmit = async () => {
  if (!formRef.value) return

  await formRef.value.validate(async (valid: boolean) => {
    if (!valid) return

    submitLoading.value = true
    try {
      await abnormalApi.supplierRespond(props.abnormalId, {
        response: form.response,
        aiTaskId: adoptedTaskId.value
      })

      ElMessage.success('响应提交成功')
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

/** 清空回复内容与 AI 草稿并清除校验状态 */
const resetForm = () => {
  form.response = ''
  reset()
  formRef.value?.clearValidate()
}

// 关闭时连回复内容一起清掉：弹窗实例常驻，留着上一单的回复，换个异常单打开就会把那段话提交到别的工单
watch(() => props.visible, (newVal) => {
  if (newVal) {
    load(props.abnormalId)
  } else {
    resetForm()
  }
})
</script>
