<template>
  <view class="page">
    <!-- 品牌区 -->
    <view class="brand">
      <image class="brand-logo" src="/static/logo.png" mode="aspectFit" />
      <text class="brand-name">{{ brandName }}</text>
      <text class="brand-ver">v{{ appVersion }}</text>
    </view>

    <!-- 平台介绍 -->
    <view class="card">
      <text class="card-title">平台介绍</text>
      <text class="para">
        店采销运营平台连接连锁门店、中心仓与供应商，覆盖要货提报、审核、询价报价、入库分拣、配送签收与对账结算。
      </text>
    </view>

    <!-- 主要功能 -->
    <view class="card">
      <text class="card-title">主要功能</text>
      <view class="feat">
        <view class="feat-icon tone-blue">
          <ScIcon name="clipboard-plus" :size="38" :stroke="1.8" />
        </view>
        <view class="feat-body">
          <text class="feat-name">要货管理</text>
          <text class="feat-desc">快捷提交要货需求，实时跟踪审核状态</text>
        </view>
      </view>
      <view class="feat">
        <view class="feat-icon tone-green">
          <ScIcon name="tag" :size="38" :stroke="1.8" />
        </view>
        <view class="feat-body">
          <text class="feat-name">智能询价</text>
          <text class="feat-desc">多供应商在线比价，透明公正</text>
        </view>
      </view>
      <view class="feat">
        <view class="feat-icon tone-orange">
          <ScIcon name="box-check" :size="38" :stroke="1.8" />
        </view>
        <view class="feat-body">
          <text class="feat-name">采购履约</text>
          <text class="feat-desc">从下单到收货全流程可视化管理</text>
        </view>
      </view>
      <view class="feat">
        <view class="feat-icon tone-purple">
          <ScIcon name="chart" :size="38" :stroke="1.8" />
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
        <view class="cell-right">
          <text class="cell-value">{{ servicePhone }}</text>
          <view class="cell-act cell-act-call" hover-class="cell-act-hover" @tap="callService">拨打</view>
          <view class="cell-act" hover-class="cell-act-hover" @tap="copyPhone">复制</view>
        </view>
      </view>
      <view class="cell">
        <text class="cell-label">服务时间</text>
        <text class="cell-value">9:00 - 18:00</text>
      </view>
      <view class="cell">
        <text class="cell-label">服务邮箱</text>
        <text class="cell-value">yuntongsoft@qq.com</text>
      </view>
    </view>

    <text class="footer">© {{ copyrightYear }} {{ brandName }}</text>
  </view>
</template>

<script setup>
import ScIcon from '../../../components/ScIcon.vue'
import { BRAND_NAME, COPYRIGHT_YEAR, getAppVersion } from '../../../utils/app-info'

const brandName = BRAND_NAME
const copyrightYear = COPYRIGHT_YEAR
const appVersion = getAppVersion()

const servicePhone = '18252040633'

function callService() {
  uni.makePhoneCall({
    phoneNumber: servicePhone,
    // 桌面端与部分模拟器不允许拨号，失败就把号码复制出去，至少能手动粘贴
    fail: () => {
      uni.setClipboardData({
        data: servicePhone,
        success: () => uni.showToast({ title: '拨号不可用，号码已复制', icon: 'none' })
      })
    }
  })
}

function copyPhone() {
  uni.setClipboardData({
    data: servicePhone,
    success: () => uni.showToast({ title: '电话已复制', icon: 'none' })
  })
}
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
  border-radius: 24rpx;
  box-shadow: 0 4rpx 16rpx rgba(17, 24, 39, 0.08);
}

.brand-name {
  margin-top: 24rpx;
  font-size: 32rpx;
  font-weight: 700;
  color: #1f2937;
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

.card-title  {
  display: block;
  font-size: 28rpx;
  font-weight: 600;
  color: #1f2937;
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
  border-top: 1rpx solid #f0f2f5;
}

.feat-icon {
  width: 72rpx;
  height: 72rpx;
  border-radius: 16rpx;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}


.tone-blue { background: #eef3ff; }
.tone-green { background: #e9f9f1; }
.tone-orange { background: #fff4e5; }
.tone-purple { background: #f1ecff; }

.feat-body {
  flex: 1;
  min-width: 0;
}

.feat-name {
  display: block;
  font-size: 26rpx;
  font-weight: 500;
  color: #1f2937;
}

.feat-desc {
  display: block;
  margin-top: 6rpx;
  font-size: 22rpx;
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
  border-top: 1rpx solid #f0f2f5;
}

.cell-label {
  font-size: 26rpx;
  color: #8a94a6;
}

.cell-value {
  font-size: 26rpx;
  color: #1f2937;
}

.cell-right {
  display: flex;
  align-items: center;
  gap: 12rpx;
}

.cell-act {
  padding: 0 18rpx;
  height: 48rpx;
  line-height: 48rpx;
  border-radius: 24rpx;
  background: #f3f4f8;
  font-size: 22rpx;
  color: #4b5563;
}

.cell-act-call {
  background: #eef2ff;
  color: #3b5bdb;
  font-weight: 600;
}

.cell-act-hover {
  opacity: 0.7;
}

.footer {
  display: block;
  margin-top: 40rpx;
  text-align: center;
  font-size: 22rpx;
  color: #9aa3b2;
}
</style>
