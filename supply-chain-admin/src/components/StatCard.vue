<template>
  <div class="stat-card" @click="$emit('click')">
    <div class="stat-card-header">
      <span class="stat-label">{{ label }}</span>
      <el-icon :size="24" :color="color">
        <component :is="icon" />
      </el-icon>
    </div>
    <div class="stat-value" :style="{ color }">{{ value }}</div>
    <div class="stat-trend" v-if="trend">
      <el-icon :size="12" :color="trend.startsWith('+') ? '#065f46' : '#991b1b'">
        <Top v-if="trend.startsWith('+')" />
        <Bottom v-else />
      </el-icon>
      <span :style="{ color: trend.startsWith('+') ? '#065f46' : '#991b1b' }">{{ trend }}</span>
    </div>
    <div class="stat-footer" v-else-if="footer">{{ footer }}</div>
  </div>
</template>

<script setup lang="ts">
import { Top, Bottom } from '@element-plus/icons-vue'

defineProps<{
  label: string
  value: string | number
  color?: string
  icon?: any
  trend?: string
  footer?: string
}>()

defineEmits<{ click: [] }>()
</script>

<style scoped>
.stat-card {
  background: #fff;
  border-radius: 8px;
  padding: 20px;
  transition: all 0.3s cubic-bezier(0.4, 0, 0.2, 1);
  cursor: default;
  position: relative;
  overflow: hidden;
}
.stat-card::before {
  content: '';
  position: absolute;
  top: 0;
  left: 0;
  width: 100%;
  height: 3px;
  background: linear-gradient(90deg, v-bind(color || '#1a365d'), transparent);
  opacity: 0.3;
}
.stat-card:hover {
  transform: translateY(-4px);
  box-shadow: 0 8px 24px rgba(0,0,0,0.1);
}
.stat-card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 12px;
}
.stat-label {
  font-size: 14px;
  color: #6b7280;
  font-weight: 500;
}
.stat-value {
  font-size: 28px;
  font-weight: 700;
  margin-bottom: 8px;
  line-height: 1.2;
}
.stat-trend {
  display: flex;
  align-items: center;
  gap: 4px;
  font-size: 13px;
  font-weight: 500;
}
.stat-footer {
  font-size: 13px;
  color: #9ca3af;
}
</style>
