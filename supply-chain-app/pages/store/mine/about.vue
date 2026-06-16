<template>
  <view class="about-page">
    <!-- 内容区域 -->
    <scroll-view class="content" scroll-y>
      <!-- Logo和名称 -->
      <view class="logo-section">
        <view class="logo">📦</view>
        <text class="app-name">供应链协同采购平台</text>
        <text class="app-version">v1.0.0</text>
      </view>

      <view class="section">
        <text class="section-title">平台介绍</text>
        <text class="section-content">
          供应链协同采购平台是一款专为连锁门店设计的采购管理系统，旨在简化采购流程，提高采购效率，降低采购成本。
        </text>
      </view>

      <view class="section">
        <text class="section-title">主要功能</text>
        <view class="feature-grid">
          <view class="feature-item">
            <text class="feature-icon">📝</text>
            <text class="feature-name">要货管理</text>
          </view>
          <view class="feature-item">
            <text class="feature-icon">🔍</text>
            <text class="feature-name">智能询价</text>
          </view>
          <view class="feature-item">
            <text class="feature-icon">📦</text>
            <text class="feature-name">采购履约</text>
          </view>
          <view class="feature-item">
            <text class="feature-icon">📊</text>
            <text class="feature-name">数据报表</text>
          </view>
        </view>
      </view>

      <view class="section">
        <text class="section-title">联系我们</text>
        <view class="contact-list">
          <view class="contact-item">
            <text class="contact-icon">📞</text>
            <text class="contact-text">客服热线：400-123-4567</text>
          </view>
          <view class="contact-item">
            <text class="contact-icon">⏰</text>
            <text class="contact-text">服务时间：9:00-18:00</text>
          </view>
          <view class="contact-item">
            <text class="contact-icon">📧</text>
            <text class="contact-text">邮箱：support@supplychain.com</text>
          </view>
        </view>
      </view>

      <view class="section">
        <text class="section-title">服务协议</text>
        <text class="section-content">
          使用本平台即表示您同意我们的服务协议和隐私政策。
        </text>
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
  padding: 60rpx 0;
}

.logo {
  width: 160rpx;
  height: 160rpx;
  border-radius: 80rpx;
  background: linear-gradient(135deg, #1a365d 0%, #2c5282 100%);
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 80rpx;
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

.section {
  background-color: #ffffff;
  border-radius: 24rpx;
  padding: 32rpx;
  margin-bottom: 24rpx;
  box-sizing: border-box;
  width: 100%;
}

.section-title {
  font-size: 28rpx;
  font-weight: bold;
  color: #1f2937;
  margin-bottom: 20rpx;
  display: block;
}

.section-content {
  font-size: 26rpx;
  color: #6b7280;
  line-height: 1.8;
  display: block;
}

.feature-grid {
  display: flex;
  flex-wrap: wrap;
  gap: 24rpx;
}

.feature-item {
  width: calc(50% - 12rpx);
  display: flex;
  flex-direction: column;
  align-items: center;
  padding: 24rpx;
  background-color: #f9fafb;
  border-radius: 16rpx;
}

.feature-icon {
  font-size: 48rpx;
  margin-bottom: 12rpx;
}

.feature-name {
  font-size: 24rpx;
  color: #374151;
}

.contact-list {
  display: flex;
  flex-direction: column;
  gap: 16rpx;
}

.contact-item {
  display: flex;
  align-items: center;
  gap: 16rpx;
}

.contact-icon {
  font-size: 32rpx;
}

.contact-text {
  font-size: 26rpx;
  color: #6b7280;
}
</style>
