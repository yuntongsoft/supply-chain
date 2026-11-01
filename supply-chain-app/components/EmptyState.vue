<template>
  <view class="empty">
    <image class="empty-img" :style="{ width: size + 'rpx', height: size + 'rpx' }"
      src="/static/icon/empty.png" mode="aspectFit" />
    <text class="empty-text">{{ title }}</text>
    <text v-if="desc" class="empty-desc">{{ desc }}</text>
    <slot></slot>
  </view>
</template>

<script setup>
defineProps({
  title: { type: String, default: '暂无数据' },
  desc: { type: String, default: '' },
  size: { type: Number, default: 150 }
})
</script>

<style scoped>
.empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  padding: 120rpx 48rpx;
}

.empty-img {
  opacity: 0.85;
}

.empty-text {
  margin-top: 28rpx;
  font-size: 26rpx;
  color: #98a2b3;
}

.empty-desc {
  margin-top: 10rpx;
  font-size: 22rpx;
  color: #c0c7d2;
  text-align: center;
}
</style>
