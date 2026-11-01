<template>
  <view class="page">
    <!-- 品牌区 -->
    <view class="brand">
      <image class="brand-logo" src="/static/logo.png" mode="aspectFit" />
      <text class="brand-name">供应链协同采购平台</text>
      <text class="brand-ver">v1.0.0</text>
    </view>

    <!-- 平台介绍 -->
    <view class="card">
      <text class="card-title">平台介绍</text>
      <text class="para">
        供应链协同采购平台连接连锁门店、总部仓与供应商，覆盖要货提报、总部审核、询价报价、比价定标、采购履约、门店收货与异常处理。
      </text>
    </view>

    <!-- 主要功能 -->
    <view class="card">
      <text class="card-title">主要功能</text>
      <view class="feat">
        <view class="feat-icon tone-blue">
          <image src="/static/icon/fenjian.png" mode="aspectFit" />
        </view>
        <view class="feat-body">
          <text class="feat-name">要货管理</text>
          <text class="feat-desc">快捷提交要货需求，实时跟踪审核状态</text>
        </view>
      </view>
      <view class="feat">
        <view class="feat-icon tone-green">
          <image src="/static/icon/daibaojia.png" mode="aspectFit" />
        </view>
        <view class="feat-body">
          <text class="feat-name">智能询价</text>
          <text class="feat-desc">多供应商在线比价，透明公正</text>
        </view>
      </view>
      <view class="feat">
        <view class="feat-icon tone-orange">
          <image src="/static/icon/peihuowancheng.png" mode="aspectFit" />
        </view>
        <view class="feat-body">
          <text class="feat-name">采购履约</text>
          <text class="feat-desc">从下单到收货全流程可视化管理</text>
        </view>
      </view>
      <view class="feat">
        <view class="feat-icon tone-purple">
          <image src="/static/icon/kucun.png" mode="aspectFit" />
        </view>
        <view class="feat-body">
          <text class="feat-name">数据报表</text>
          <text class="feat-desc">采购数据多维度统计，辅助经营决策</text>
        </view>
      </view>
    </view>

    <!-- 联系我们 -->
    <view class="card">
      <text class="card-title">联系我们</text>
      <view class="cell">
        <text class="cell-label">客服热线</text>
        <text class="cell-value">400-123-4567</text>
      </view>
      <view class="cell">
        <text class="cell-label">服务时间</text>
        <text class="cell-value">9:00 - 18:00</text>
      </view>
      <view class="cell">
        <text class="cell-label">服务邮箱</text>
        <text class="cell-value">support@supplychain.com</text>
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

/* 品牌区 */
.brand {
  display: flex;
  flex-direction: column;
  align-items: center;
  padding: 48rpx 0;
  background: #ffffff;
  border-radius: 24rpx;
  box-shadow: 0 4rpx 16rpx rgba(17, 24, 39, 0.05);
}

.brand-logo {
  width: 112rpx;
  height: 112rpx;
  border-radius: 26rpx;
  box-shadow: 0 4rpx 16rpx rgba(17, 24, 39, 0.08);
}

.brand-name {
  margin-top: 24rpx;
  font-size: 34rpx;
  font-weight: 700;
  color: #111827;
}

.brand-ver {
  margin-top: 8rpx;
  font-size: 22rpx;
  color: #9aa3b2;
}

/* 卡片 */
.card {
  margin-top: 24rpx;
  padding: 28rpx;
  background: #ffffff;
  border-radius: 24rpx;
  box-shadow: 0 4rpx 16rpx rgba(17, 24, 39, 0.05);
}

.card-title {
  display: block;
  font-size: 28rpx;
  font-weight: 600;
  color: #111827;
  margin-bottom: 20rpx;
}

.para {
  display: block;
  font-size: 26rpx;
  color: #4b5563;
  line-height: 1.9;
}

/* 功能列表 */
.feat {
  display: flex;
  gap: 20rpx;
  padding: 18rpx 0;
}

.feat + .feat {
  border-top: 1rpx solid #f3f5f9;
}

.feat-icon {
  width: 72rpx;
  height: 72rpx;
  border-radius: 18rpx;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.feat-icon image {
  width: 40rpx;
  height: 40rpx;
}

.tone-blue { background: #e8edff; }
.tone-green { background: #e9f9f1; }
.tone-orange { background: #fff4e5; }
.tone-purple { background: #f1ecff; }

.feat-body {
  flex: 1;
  min-width: 0;
}

.feat-name {
  display: block;
  font-size: 27rpx;
  font-weight: 500;
  color: #1f2937;
}

.feat-desc {
  display: block;
  margin-top: 6rpx;
  font-size: 23rpx;
  color: #9aa3b2;
  line-height: 1.6;
}

/* 联系信息 */
.cell {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 20rpx 0;
}

.cell + .cell {
  border-top: 1rpx solid #f3f5f9;
}

.cell-label {
  font-size: 26rpx;
  color: #8a94a6;
}

.cell-value {
  font-size: 26rpx;
  color: #1f2937;
}

.footer {
  display: block;
  margin-top: 40rpx;
  text-align: center;
  font-size: 22rpx;
  color: #9aa3b2;
}
</style>
