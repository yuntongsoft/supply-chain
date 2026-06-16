<template>
  <view class="privacy-page">
    <scroll-view class="content" scroll-y>
      <!-- 标题 -->
      <view class="section">
        <text class="section-title">隐私政策</text>
        <text class="section-date">更新日期：2024年1月1日</text>
      </view>

      <!-- 概述 -->
      <view class="section">
        <text class="section-title">一、隐私政策概述</text>
        <text class="section-content">
          我们重视您的隐私。本隐私政策旨在帮助您了解我们如何收集、使用、存储和保护您的个人信息。本政策说明了我们在您使用供应链协同采购平台服务时的数据处理实践。
        </text>
      </view>

      <!-- 信息收集 -->
      <view class="section">
        <text class="section-title">二、信息收集与使用</text>
        <text class="section-content">
          为向您提供服务和改善用户体验，我们可能会收集以下信息：
        </text>
        <text class="section-content">
          1. 账户信息：包括您注册时提供的公司名称、联系人、联系电话等。
        </text>
        <text class="section-content">
          2. 业务数据：包括要货单、询价单、采购订单等业务操作产生的相关数据。
        </text>
        <text class="section-content">
          3. 设备信息：包括设备型号、操作系统版本等设备基本信息。
        </text>
        <text class="section-content">
          4. 日志信息：您访问或使用服务时自动收集的服务器日志信息。
        </text>
      </view>

      <!-- 信息使用 -->
      <view class="section">
        <text class="section-title">三、信息使用目的</text>
        <text class="section-content">
          我们收集的信息将用于以下目的：
        </text>
        <text class="section-content">
          1. 提供、维护和改进我们的服务
        </text>
        <text class="section-content">
          2. 处理您的业务请求和交易
        </text>
        <text class="section-content">
          3. 向您发送服务相关的通知
        </text>
        <text class="section-content">
          4. 保护我们的合法权益和用户安全
        </text>
      </view>

      <!-- 信息共享 -->
      <view class="section">
        <text class="section-title">四、信息共享与披露</text>
        <text class="section-content">
          除以下情况外，我们不会与第三方共享您的个人信息：
        </text>
        <text class="section-content">
          1. 获得您的明确同意
        </text>
        <text class="section-content">
          2. 依据法律法规要求或政府主管部门要求
        </text>
        <text class="section-content">
          3. 为保护我们的合法权益而必须披露
        </text>
      </view>

      <!-- 信息存储 -->
      <view class="section">
        <text class="section-title">五、信息存储与安全</text>
        <text class="section-content">
          我们采用业界领先的安全技术来保护您的数据安全，包括数据加密存储、访问控制、安全审计等措施。我们会按照法律法规要求保存您的个人信息，保存期限为您使用本服务期间。
        </text>
      </view>

      <!-- 您的权利 -->
      <view class="section">
        <text class="section-title">六、您的权利</text>
        <text class="section-content">
          您对您的个人信息享有以下权利：
        </text>
        <text class="section-content">
          1. 访问您的个人信息
        </text>
        <text class="section-content">
          2. 更正不准确的个人信息
        </text>
        <text class="section-content">
          3. 删除您的个人信息
        </text>
        <text class="section-content">
          4. 联系我们行使上述权利
        </text>
      </view>

      <!-- 政策更新 -->
      <view class="section">
        <text class="section-title">七、政策更新</text>
        <text class="section-content">
          我们可能会不时更新本隐私政策。更新后的政策自发布之日起生效。我们将通过应用内公告或邮件通知您重大变更。
        </text>
      </view>

      <!-- 联系我们 -->
      <view class="section">
        <text class="section-title">八、联系我们</text>
        <text class="section-content">
          如您对本隐私政策有任何疑问，请通过以下方式联系我们：
        </text>
        <text class="section-content">
          客服电话：400-123-4567
        </text>
        <text class="section-content">
          服务邮箱：privacy@supplychain.com
        </text>
        <text class="section-content">
          办公地址：北京市海淀区科技园区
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
}

.section-title {
  display: block;
  font-size: 32rpx;
  font-weight: bold;
  color: #1f2937;
  margin-bottom: 16rpx;
}

.section-date {
  display: block;
  font-size: 24rpx;
  color: #9ca3af;
  margin-bottom: 24rpx;
}

.section-content {
  display: block;
  font-size: 28rpx;
  color: #6b7280;
  line-height: 1.8;
  margin-bottom: 12rpx;
}

.section-content:last-child {
  margin-bottom: 0;
}
</style>
