<template>
  <el-dialog
    :model-value="visible"
    @update:model-value="$emit('update:visible', $event)"
    :width="width"
    :close-on-click-modal="false"
    :destroy-on-close="true"
    class="base-dialog"
  >
    <template #header>
      <div class="dialog-header">
        <span class="dialog-title">{{ title }}</span>
      </div>
    </template>
    <slot />
    <template #footer v-if="$slots.footer">
      <slot name="footer" />
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
defineProps<{
  visible: boolean
  title: string
  width?: string
}>()

defineEmits<{ 'update:visible': [value: boolean] }>()
</script>

<style scoped>
.dialog-header {
  padding: 16px 20px;
  display: flex;
  align-items: center;
  justify-content: flex-start;
  margin: -20px -20px 0;
  border-bottom: 1px solid #e5e7eb;
}
.dialog-title {
  color: #1f2937;
  font-size: 16px;
  font-weight: 600;
}
:deep(.el-dialog__headerbtn) {
  top: 16px;
  right: 16px;
}
:deep(.el-dialog__close) {
  font-size: 18px;
}
</style>
