<template>
  <view class="about-page">
    <scroll-view class="content" scroll-y>
      <!-- Logo和名称 -->
      <view class="logo-section">
        <view class="logo">📦</view>
        <text class="app-name">供应链协同采购平台</text>
        <text class="app-version">v1.0.0</text>
      </view>

      <!-- 公司信息 -->
      <view class="info-section">
        <view class="info-item">
          <text class="info-label">开发商</text>
          <text class="info-value">供应链科技公司</text>
        </view>
        <view class="info-item">
          <text class="info-label">联系电话</text>
          <text class="info-value">400-123-4567</text>
        </view>
        <view class="info-item">
          <text class="info-label">服务邮箱</text>
          <text class="info-value">support@supplychain.com</text>
        </view>
      </view>

      <!-- 平台介绍 -->
      <view class="intro-section">
        <text class="section-title">平台介绍</text>
        <text class="intro-text">
          供应链协同采购平台是一款面向连锁门店和供应商的智能化采购管理系统。平台致力于简化采购流程，提高供应链效率，帮助门店实现高效采购管理。
        </text>
        <text class="intro-text">
          通过本平台，门店可以便捷地提交要货需求，供应商可以快速响应询价报价，双方实现信息共享、协同高效采购。
        </text>
      </view>

      <!-- 核心功能 -->
      <view class="feature-section">
        <text class="section-title">核心功能</text>
        <view class="feature-list">
          <view class="feature-item">
            <text class="feature-icon">📋</text>
            <view class="feature-content">
              <text class="feature-title">智能要货</text>
              <text class="feature-desc">支持门店快速提交要货需求，实时跟踪审核状态</text>
            </view>
          </view>
          <view class="feature-item">
            <text class="feature-icon">💰</text>
            <view class="feature-content">
              <text class="feature-title">询价报价</text>
              <text class="feature-desc">供应商在线报价，透明公正的比价机制</text>
            </view>
          </view>
          <view class="feature-item">
            <text class="feature-icon">📦</text>
            <view class="feature-content">
              <text class="feature-title">采购履约</text>
              <text class="feature-desc">全流程采购管理，从下单到收货全程可视化</text>
            </view>
          </view>
          <view class="feature-item">
            <text class="feature-icon">📊</text>
            <view class="feature-content">
              <text class="feature-title">数据报表</text>
              <text class="feature-desc">采购数据多维度分析，辅助经营决策</text>
            </view>
          </view>
        </view>
      </view>
    </scroll-view>
  </view>
</template>

<script setup>
</script>

<style scoped>
.about-page {
  min-height: 100vh;
  background-color: #f9fafb;
  width: 100%;
}

.content {
  min-height: 100vh;
  padding: 32rpx;
  box-sizing: border-box;
  width: 100%;
}

.logo-section {
  display: flex;
  flex-direction: column;
  align-items: center;
  padding: 48rpx 0;
}

.logo {
  font-size: 120rpx;
  margin-bottom: 24rpx;
}

.app-name {
  font-size: 36rpx;
  font-weight: bold;
  color: #1f2937;
  margin-bottom: 12rpx;
}

.app-version {
  font-size: 24rpx;
  color: #9ca3af;
}

.info-section {
  background-color: #ffffff;
  border-radius: 24rpx;
  padding: 32rpx;
  margin-bottom: 24rpx;
}

.info-item {
  display: flex;
  justify-content: space-between;
  padding: 20rpx 0;
  border-bottom: 1rpx solid #f3f4f6;
}

.info-item:last-child {
  border-bottom: none;
}

.info-label {
  font-size: 28rpx;
  color: #6b7280;
}

.info-value {
  font-size: 28rpx;
  color: #1f2937;
}

.intro-section {
  background-color: #ffffff;
  border-radius: 24rpx;
  padding: 32rpx;
  margin-bottom: 24rpx;
}

.section-title {
  display: block;
  font-size: 32rpx;
  font-weight: bold;
  color: #1f2937;
  margin-bottom: 24rpx;
}

.intro-text {
  display: block;
  font-size: 28rpx;
  color: #6b7280;
  line-height: 1.8;
  margin-bottom: 16rpx;
}

.intro-text:last-child {
  margin-bottom: 0;
}

.feature-section {
  background-color: #ffffff;
  border-radius: 24rpx;
  padding: 32rpx;
  margin-bottom: 24rpx;
}

.feature-list {
  display: flex;
  flex-direction: column;
  gap: 24rpx;
}

.feature-item {
  display: flex;
  gap: 20rpx;
}

.feature-icon {
  font-size: 48rpx;
  flex-shrink: 0;
}

.feature-content {
  flex: 1;
}

.feature-title {
  display: block;
  font-size: 30rpx;
  font-weight: bold;
  color: #1f2937;
  margin-bottom: 8rpx;
}

.feature-desc {
  display: block;
  font-size: 26rpx;
  color: #6b7280;
  line-height: 1.6;
}
</style>
