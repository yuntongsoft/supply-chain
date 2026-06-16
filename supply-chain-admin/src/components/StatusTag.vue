<template>
  <el-tag :style="tagStyle" size="small">
    {{ statusInfo.label }}
  </el-tag>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { getStatusInfo } from '@/utils/status'

const props = defineProps<{ status: string }>()
const statusInfo = computed(() => getStatusInfo(props.status))
const tagStyle = computed(() => ({
  background: statusInfo.value.bg,
  color: statusInfo.value.color,
  border: 'none',
  borderRadius: '4px',
  padding: '0 8px',
  fontWeight: 500,
}))
</script>