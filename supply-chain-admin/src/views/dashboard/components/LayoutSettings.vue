<template>
  <el-popover placement="bottom-end" :width="264" trigger="click">
    <template #reference>
      <el-button text class="layout-button">
        <el-icon><Setting /></el-icon>
        <span>显示内容</span>
      </el-button>
    </template>

    <div class="layout-body">
      <div class="layout-presets">
        <button
          v-for="preset in presets"
          :key="preset.label"
          type="button"
          class="preset-chip"
          :class="{ 'is-active': preset.label === matchedPreset }"
          @click="emit('preset', preset.label)"
        >
          {{ preset.label }}
        </button>
      </div>

      <el-checkbox
        v-for="section in sections"
        :key="section.key"
        :model-value="visibleKeys.includes(section.key)"
        class="layout-checkbox"
        @change="emit('toggle', section.key)"
      >
        {{ section.label }}
      </el-checkbox>

      <p class="layout-hint">至少保留一块，偏好按当前账号保存。</p>
    </div>
  </el-popover>
</template>

<script setup lang="ts">
import { Setting } from '@element-plus/icons-vue'
import { DASHBOARD_PRESETS, DASHBOARD_SECTIONS } from '@/utils/useDashboardLayout'
import type { DashboardSection } from '@/utils/useDashboardLayout'

defineProps<{
  sections: typeof DASHBOARD_SECTIONS
  presets: typeof DASHBOARD_PRESETS
  visibleKeys: DashboardSection[]
  matchedPreset: string
}>()

const emit = defineEmits<{
  toggle: [key: DashboardSection]
  preset: [label: string]
}>()
</script>

<style scoped>
.layout-button {
  gap: 4px;
  color: #5c6679;
}

.layout-presets {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  padding-bottom: 10px;
  margin-bottom: 6px;
  border-bottom: 1px solid #eef1f5;
}

.preset-chip {
  padding: 3px 10px;
  font-size: 12px;
  color: #5c6679;
  background: #f4f6f9;
  border: 1px solid transparent;
  border-radius: 999px;
  cursor: pointer;
  transition: color 0.16s ease, background-color 0.16s ease;
}

.preset-chip:hover {
  color: #006be6;
  background: #eaf2fd;
}

.preset-chip.is-active {
  color: #006be6;
  background: #e6f0fd;
  border-color: #cce4fa;
}

.layout-checkbox {
  display: flex;
  width: 100%;
  height: 28px;
  margin-right: 0;
}

.layout-hint {
  margin: 6px 0 0;
  font-size: 12px;
  line-height: 1.5;
  color: #98a2b3;
}
</style>
