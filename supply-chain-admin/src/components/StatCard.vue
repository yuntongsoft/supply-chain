<template>
  <div
    class="stat-card"
    :class="{ 'is-clickable': clickable }"
    :role="clickable ? 'button' : undefined"
    :tabindex="clickable ? 0 : undefined"
    @click="$emit('click')"
    @keydown.enter.prevent="$emit('click')"
    @keydown.space.prevent="$emit('click')"
  >
    <div class="stat-top">
      <span class="stat-label">{{ label }}</span>
      <span v-if="icon" class="stat-icon" :style="{ color: accent, background: iconBackground }">
        <el-icon :size="20"><component :is="icon" /></el-icon>
      </span>
    </div>

    <div class="stat-value">{{ value }}</div>

    <div class="stat-foot">
      <span v-if="trend" class="stat-trend" :class="trendClass">
        <el-icon :size="12">
          <Top v-if="trendUp" />
          <Bottom v-else />
        </el-icon>
        {{ trend }}
      </span>
      <span v-else-if="footer" class="stat-footer">{{ footer }}</span>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import type { Component } from 'vue'
import { Top, Bottom } from '@element-plus/icons-vue'

const props = withDefaults(
  defineProps<{
    label: string
    value: string | number
    color?: string
    icon?: Component
    trend?: string
    footer?: string
    clickable?: boolean
  }>(),
  {
    // value 缺省时首帧会渲染出 undefined，补 0 兜底
    value: 0,
    color: '#006be6',
    clickable: false
  }
)

defineEmits<{ click: [] }>()

/**
 * 全站语义色板：主色=进行中/汇总，绿=已完成，红=异常，橙=待处理，靛=分类区分，灰=停用/归档。
 * 各页历史调用散落着 Element 默认色、Tailwind 色和自定深蓝三套色板，
 * 同一个「已完成」在不同页面显示成三种绿，这里统一归一到上面这一套。
 */
const LEGACY_COLOR_MAP: Record<string, string> = {
  '#1a365d': '#006be6',
  '#2c5282': '#6172f3',
  '#2b6cb0': '#006be6',
  '#3a6da0': '#6172f3',
  '#2563eb': '#006be6',
  '#409eff': '#006be6',
  '#088ab2': '#006be6',
  '#059669': '#12b76a',
  '#065f46': '#12b76a',
  '#67c23a': '#12b76a',
  '#16a34a': '#12b76a',
  '#f56c6c': '#f04438',
  '#dc2626': '#f04438',
  '#e6a23c': '#f79009',
  '#f59e0b': '#f79009'
}

const accent = computed(() => {
  const raw = (props.color || '').trim().toLowerCase()
  return LEGACY_COLOR_MAP[raw] || props.color || '#006be6'
})
const trendUp = computed(() => !!props.trend && props.trend.startsWith('+'))
const trendClass = computed(() => (trendUp.value ? 'is-up' : 'is-down'))

// 图标底色：主色 14% 透明度，非标准色回退到品牌色
const iconBackground = computed(() =>
  /^#[0-9a-fA-F]{6}$/.test(accent.value) ? `${accent.value}24` : 'rgba(0, 107, 230, 0.14)'
)
</script>

<style scoped>
.stat-card {
  position: relative;
  background: #fff;
  border: 1px solid #e4e7ee;
  border-radius: 12px;
  padding: 16px 18px;
  cursor: default;
  overflow: hidden;
  transition: transform 0.2s cubic-bezier(0.4, 0, 0.2, 1), box-shadow 0.2s ease, border-color 0.2s ease;
}

.stat-card:hover {
  transform: translateY(-2px);
  border-color: #cce4fa;
  box-shadow: 0 12px 24px -8px rgba(16, 24, 40, 0.1), 0 4px 8px -4px rgba(16, 24, 40, 0.04);
}

/* 只有真能点的卡才给出可点的信号，键盘也要能走到 */
.stat-card.is-clickable {
  cursor: pointer;
}

.stat-card.is-clickable:focus-visible {
  outline: 2px solid #006be6;
  outline-offset: 2px;
}

.stat-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 8px;
}

.stat-label {
  font-size: 12px;
  font-weight: 400;
  color: #5c6679;
  line-height: 1.4;
}

.stat-icon {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 40px;
  height: 40px;
  border-radius: 12px;
  flex-shrink: 0;
}

.stat-value {
  font-size: 24px;
  font-weight: 700;
  line-height: 1.2;
  color: #1b2233;
  letter-spacing: -0.4px;
  font-variant-numeric: tabular-nums;
  font-feature-settings: 'tnum';
}

.stat-foot {
  margin-top: 8px;
  min-height: 18px;
}

.stat-trend {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  font-size: 12px;
  font-weight: 600;
  padding: 1px 7px;
  border-radius: 999px;
}

.stat-trend.is-up {
  color: #0b7a48;
  background: #e7f8f1;
}

.stat-trend.is-down {
  color: #b42318;
  background: #feedec;
}

.stat-footer {
  font-size: 12px;
  color: #8a94a6;
}
</style>
