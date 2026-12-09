<template>
  <div class="chart-box">
    <div v-if="title || $slots.extra" class="chart-head">
      <div class="chart-head-main">
        <h4 v-if="title" class="chart-title">{{ title }}</h4>
        <p v-if="description" class="chart-desc">{{ description }}</p>
      </div>
      <div v-if="$slots.extra" class="chart-head-extra">
        <slot name="extra" />
      </div>
    </div>

    <div v-if="loading" class="chart-skeleton" :style="{ height }" aria-hidden="true"></div>
    <div v-else-if="empty" class="chart-empty" :style="{ height }">
      <el-icon class="chart-empty-icon"><DataAnalysis /></el-icon>
      <span>{{ emptyText }}</span>
    </div>
    <div v-else ref="chartEl" class="chart-canvas" :style="{ height }"></div>
  </div>
</template>

<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import * as echarts from 'echarts'
import type { EChartsOption } from 'echarts'
import { DataAnalysis } from '@element-plus/icons-vue'

const props = withDefaults(
  defineProps<{
    title?: string
    description?: string
    option?: EChartsOption | null
    loading?: boolean
    empty?: boolean
    height?: string
    emptyText?: string
  }>(),
  {
    title: '',
    description: '',
    option: null,
    loading: false,
    empty: false,
    height: '320px',
    emptyText: '所选区间内没有数据'
  }
)

const chartEl = ref<HTMLDivElement>()
let chart: echarts.ECharts | null = null
let observer: ResizeObserver | null = null

/** 加载中与空态都不挂 canvas：实例留在隐藏容器上，恢复显示时宽度会算成 0 */
const mounted = computed(() => !props.loading && !props.empty && !!props.option)

const destroy = () => {
  observer?.disconnect()
  observer = null
  chart?.dispose()
  chart = null
}

const create = async () => {
  await nextTick()
  if (!chartEl.value || chart || !props.option) return
  chart = echarts.init(chartEl.value)
  chart.setOption(props.option)
  // 容器宽度由外层栅格与断点决定，监听容器本身比监听 window 更准
  observer = new ResizeObserver(() => chart?.resize())
  observer.observe(chartEl.value)
}

watch(mounted, (on) => (on ? create() : destroy()))
watch(
  () => props.option,
  (option) => {
    // notMerge：区间从 7 天切到 6 个月时刻度数量变了，增量合并会把旧桶留在图上
    if (chart && option) chart.setOption(option, true)
  }
)

onMounted(() => {
  if (mounted.value) create()
})
onBeforeUnmount(destroy)
</script>

<style scoped>
.chart-box {
  display: flex;
  flex-direction: column;
}

.chart-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
}

.chart-title {
  margin: 0;
  font-size: 14px;
  font-weight: 600;
  color: #1b2233;
  line-height: 1.4;
}

.chart-desc {
  margin: 4px 0 0;
  font-size: 12px;
  color: #8a94a6;
  line-height: 1.5;
}

.chart-head-extra {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
}

.chart-canvas {
  width: 100%;
}

.chart-skeleton {
  border-radius: 8px;
  background: linear-gradient(90deg, #f2f4f7 25%, #e9edf2 37%, #f2f4f7 63%);
  background-size: 400% 100%;
  animation: chart-shimmer 1.3s ease infinite;
}

.chart-empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 8px;
  border: 1px dashed #dfe3ea;
  border-radius: 8px;
  color: #8a94a6;
  font-size: 13px;
}

.chart-empty-icon {
  font-size: 26px;
  color: #c6ccd8;
}

@keyframes chart-shimmer {
  0% {
    background-position: 100% 50%;
  }
  100% {
    background-position: 0 50%;
  }
}

@media (prefers-reduced-motion: reduce) {
  .chart-skeleton {
    animation: none;
  }
}
</style>
