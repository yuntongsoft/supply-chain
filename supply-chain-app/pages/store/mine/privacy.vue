<template>
  <view class="privacy-page">
    <!-- 内容区域 -->
    <scroll-view class="content" scroll-y>
      <view class="section">
        <text class="section-title">一、隐私政策概述</text>
        <text class="section-content">
          我们重视您的隐私。本隐私政策旨在帮助您了解我们如何收集、使用、存储和保护您的个人信息。
        </text>
      </view>

      <view class="section">
        <text class="section-title">二、信息收集</text>
        <text class="section-content">
          我们可能收集以下信息：
        </text>
        <view class="list-item">• 您的姓名、联系方式</view>
        <view class="list-item">• 门店信息</view>
        <view class="list-item">• 采购历史记录</view>
        <view class="list-item">• 设备信息和使用数据</view>
      </view>

      <view class="section">
        <text class="section-title">三、信息使用</text>
        <text class="section-content">
          我们使用收集的信息来：
        </text>
        <view class="list-item">• 提供和改进我们的服务</view>
        <view class="list-item">• 处理您的采购请求</view>
        <view class="list-item">• 发送重要通知</view>
        <view class="list-item">• 确保服务安全</view>
      </view>

      <view class="section">
        <text class="section-title">四、信息保护</text>
        <text class="section-content">
          我们采取合理的安全措施来保护您的信息，防止未经授权的访问、使用或泄露。
        </text>
      </view>

      <view class="section">
        <text class="section-title">五、隐私政策变更</text>
        <text class="section-content">
          我们可能会不定期更新本隐私政策。更新后的政策将在本页面发布。
        </text>
      </view>

      <view class="section">
        <text class="section-title">六、联系我们</text>
        <text class="section-content">
          如果您对本隐私政策有任何疑问，请联系我们的客服团队。
        </text>
      </view>
    </scroll-view>
  </view>
</template>

<script setup>
</script>

<style scoped>
.privacy-page {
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

.list-item {
  font-size: 26rpx;
  color: #6b7280;
  line-height: 2;
  margin-left: 20rpx;
}
</style>
