<template>
  <view class="page">
    <!-- 文档头 -->
    <view class="card head-card">
      <text class="doc-title">隐私政策</text>
      <text class="doc-date">更新日期：2026年1月1日</text>
    </view>

    <!-- 正文 -->
    <view class="card">
      <view class="sec">
        <text class="sec-title">一、隐私政策概述</text>
        <text class="sec-p">我们重视您的隐私。本隐私政策旨在帮助您了解我们如何收集、使用、存储和保护您的个人信息。本政策说明了我们在您使用供应链协同采购平台服务时的数据处理实践。</text>
      </view>

      <view class="sec">
        <text class="sec-title">二、信息收集与使用</text>
        <text class="sec-p">为向您提供服务和改善用户体验，我们可能会收集以下信息：</text>
        <text class="sec-p">1. 账户信息：包括您注册时提供的公司名称、联系人、联系电话等。</text>
        <text class="sec-p">2. 业务数据：包括要货单、询价单、采购订单等业务操作产生的相关数据。</text>
        <text class="sec-p">3. 设备信息：包括设备型号、操作系统版本等设备基本信息。</text>
        <text class="sec-p">4. 日志信息：您访问或使用服务时自动收集的服务器日志信息。</text>
      </view>

      <view class="sec">
        <text class="sec-title">三、信息使用目的</text>
        <text class="sec-p">我们收集的信息将用于以下目的：</text>
        <text class="sec-p">1. 提供、维护和改进我们的服务</text>
        <text class="sec-p">2. 处理您的业务请求和交易</text>
        <text class="sec-p">3. 向您发送服务相关的通知</text>
        <text class="sec-p">4. 保护我们的合法权益和用户安全</text>
      </view>

      <view class="sec">
        <text class="sec-title">四、信息共享与披露</text>
        <text class="sec-p">除以下情况外，我们不会与第三方共享您的个人信息：</text>
        <text class="sec-p">1. 获得您的明确同意</text>
        <text class="sec-p">2. 依据法律法规要求或政府主管部门要求</text>
        <text class="sec-p">3. 为保护我们的合法权益而必须披露</text>
      </view>

      <view class="sec">
        <text class="sec-title">五、AI 辅助与数据处理</text>
        <text class="sec-p">平台可能使用第三方大模型为部分业务环节生成辅助建议（例如报价要素识别、补货建议草稿），建议仅供核对，最终结果由人工确认。</text>
        <text class="sec-p">1. 是否调用外部模型由平台管理员统一开关，未开启时不会产生任何对外发送。</text>
        <text class="sec-p">2. 发送前先脱敏：姓名、手机号、身份证号等个人信息不进入模型输入；价格、成本等商业敏感内容默认只发送给自己本地或内网部署的模型。</text>
        <text class="sec-p">3. 您上传的报价附件（图片、PDF、Excel/CSV）默认只保存在平台内：图片与 PDF 仅在管理员启用具备视觉能力的模型且该环节需要识别时才发送，发送前由服务端重新编码，照片携带的定位与设备信息不会被带出；Excel/CSV 由平台本地读取，只有在列名无法识别时才把表头文字发给模型，单价与数量不出境；未启用时一律不外发。</text>
        <text class="sec-p">4. AI 只起草，不会直接写入或修改您的单据，也不会自动提交任何操作。</text>
        <text class="sec-p">5. 为核查建议是否被采纳，平台保留每次调用的过程记录（模型标识、涉及字段、耗时与结论状态），默认保留 180 天，其中不含个人信息原文。</text>
      </view>

      <view class="sec">
        <text class="sec-title">六、信息存储与安全</text>
        <text class="sec-p">我们采用业界领先的安全技术来保护您的数据安全，包括数据加密存储、访问控制、安全审计等措施。我们会按照法律法规要求保存您的个人信息，保存期限为您使用本服务期间。</text>
      </view>

      <view class="sec">
        <text class="sec-title">七、您的权利</text>
        <text class="sec-p">您对您的个人信息享有以下权利：</text>
        <text class="sec-p">1. 访问您的个人信息</text>
        <text class="sec-p">2. 更正不准确的个人信息</text>
        <text class="sec-p">3. 删除您的个人信息</text>
        <text class="sec-p">4. 联系我们行使上述权利</text>
      </view>

      <view class="sec">
        <text class="sec-title">八、政策更新</text>
        <text class="sec-p">我们可能会不时更新本隐私政策。更新后的政策自发布之日起生效。我们将通过应用内公告或邮件通知您重大变更。</text>
      </view>

      <view class="sec">
        <text class="sec-title">九、联系我们</text>
        <text class="sec-p">如您对本隐私政策有任何疑问，请通过以下方式联系我们：</text>
        <text class="sec-p">客服电话：18252040633</text>
        <text class="sec-p">服务邮箱：yuntongsoft@qq.com</text>
      </view>
    </view>

    <text class="footer">© 2026 供应链协同采购平台</text>
  </view>
</template>

<script setup>
</script>

<style scoped>
.page {
  min-height: 100vh;
  background: #f5f6f8;
  padding: 24rpx 24rpx calc(40rpx + env(safe-area-inset-bottom));
  box-sizing: border-box;
}

.card {
  padding: 32rpx 28rpx;
  background: #ffffff;
  border-radius: 20rpx;
  box-shadow: 0 2rpx 12rpx rgba(17, 24, 39, 0.04);
}

.card + .card {
  margin-top: 24rpx;
}

.head-card {
  display: flex;
  flex-direction: column;
  padding: 36rpx 28rpx;
}

.doc-title {
  font-size: 36rpx;
  font-weight: 700;
  color: #111827;
}

.doc-date {
  margin-top: 10rpx;
  font-size: 22rpx;
  color: #98a2b3;
}

/* 章节 */
.sec {
  padding: 28rpx 0;
}

.sec:first-child {
  padding-top: 0;
}

.sec:last-child {
  padding-bottom: 0;
}

.sec + .sec {
  border-top: 1rpx solid #f2f4f7;
}

.sec-title {
  display: block;
  font-size: 28rpx;
  font-weight: 600;
  color: #111827;
  margin-bottom: 16rpx;
}

.sec-p {
  display: block;
  font-size: 26rpx;
  color: #4b5563;
  line-height: 1.9;
}

.sec-p + .sec-p {
  margin-top: 10rpx;
}

.footer {
  display: block;
  margin-top: 40rpx;
  text-align: center;
  font-size: 22rpx;
  color: #98a2b3;
}
</style>
