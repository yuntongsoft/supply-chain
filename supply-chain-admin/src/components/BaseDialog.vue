<template>
  <el-dialog
    :model-value="modelValue"
    @update:model-value="handleClose"
    :title="title"
    :width="width"
    :close-on-click-modal="false"
    :destroy-on-close="true"
    class="base-dialog"
  >
    <slot />
    <template v-if="showFooter" #footer>
      <slot name="footer">
        <div v-if="showConfirm" class="dialog-footer">
          <el-button @click="handleClose">取 消</el-button>
          <el-button type="primary" :loading="confirmLoading" @click="$emit('confirm')">
            {{ confirmText || '确 定' }}
          </el-button>
        </div>
        <div v-else class="dialog-footer">
          <el-button @click="handleClose">关 闭</el-button>
        </div>
      </slot>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
withDefaults(defineProps<{
  modelValue: boolean
  title: string
  width?: string
  showFooter?: boolean
  showConfirm?: boolean
  confirmText?: string
  confirmLoading?: boolean
}>(), {
  showFooter: true,
  showConfirm: true,
  confirmLoading: false
})

const emit = defineEmits<{
  'update:modelValue': [value: boolean]
  'confirm': []
}>()

const handleClose = () => {
  emit('update:modelValue', false)
}
</script>

<style scoped>
:deep(.el-dialog__header) {
  border-bottom: 1px solid #e5e7eb;
  padding-bottom: 16px;
}
.dialog-footer {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}
:deep(.el-dialog__headerbtn) {
  top: 16px;
  right: 16px;
}
:deep(.el-dialog__close) {
  font-size: 16px;
}
</style>
