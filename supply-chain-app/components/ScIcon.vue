<template>
  <view class="sc-icon" :style="wrapStyle">
    <image class="sc-icon__img" :src="src" :style="imgStyle" mode="aspectFit" />
  </view>
</template>

<script setup>
import { computed } from 'vue'
import { buildIconDataUri, getTone } from '../utils/icons.js'

/**
 * 全站唯一图标出口。
 *
 *   <ScIcon name="box" />                                          线稿，40rpx 墨色
 *   <ScIcon name="box" :size="48" :tile="96" :radius="24" solid />   一级入口宫格：实色底 + 白图形
 *   <ScIcon name="bell" :size="34" color="#ffffff" :stroke="1.9" />  深色 Hero 上的白图标
 *
 * 底板与图形共用同一个 tone，宫格才不会出现七种互不相干的彩色。
 */
const props = defineProps({
  name: { type: String, required: true },
  // 图形本体尺寸（rpx，也接受 '32rpx' 字符串）
  size: { type: [Number, String], default: 40 },
  // 底板边长：大于 0 时才画圆角底板
  tile: { type: [Number, String], default: 0 },
  tone: { type: String, default: 'ink' },
  // 直接指定颜色，优先级高于 tone（Hero、深色底用）
  color: { type: String, default: '' },
  // 实心底板：底板取 tone.solid，图形反白
  solid: { type: Boolean, default: false },
  stroke: { type: [Number, String], default: 2 },
  // 底板圆角，默认按边长 25% 算
  radius: { type: [Number, String], default: '' }
})

const unit = (v) => (typeof v === 'number' ? v + 'rpx' : v)

const palette = computed(() => getTone(props.tone))
const glyphColor = computed(() => props.color || (props.solid ? '#ffffff' : palette.value.fg))
const tileSize = computed(() => Number(props.tile) || 0)

// 图标名拼错时 buildIconDataUri 返回空串，<image> 会塌成空白块，
// 回落成 info 至少能看出「这里少一个图标」
const src = computed(() => {
  const stroke = Number(props.stroke) || 2
  return buildIconDataUri(props.name, glyphColor.value, stroke) ||
    buildIconDataUri('info', glyphColor.value, stroke)
})

const imgStyle = computed(() => ({ width: unit(props.size), height: unit(props.size) }))

const wrapStyle = computed(() => {
  const style = { width: unit(props.size), height: unit(props.size) }
  if (!tileSize.value) return style
  style.width = unit(tileSize.value)
  style.height = unit(tileSize.value)
  style.borderRadius = unit(props.radius || Math.round(tileSize.value * 0.25))
  style.background = props.solid ? palette.value.solid : palette.value.bg
  return style
})
</script>

<style scoped>
.sc-icon {
  position: relative;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  box-sizing: border-box;
  vertical-align: middle;
}

.sc-icon__img {
  display: block;
}
</style>
