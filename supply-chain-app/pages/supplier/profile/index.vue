<template>
  <view class="profile-page">
    <!-- 用户信息卡片 -->
    <view class="user-card">
      <view class="user-header">
        <view class="avatar-wrapper">
          <image class="avatar" src="/static/logo.png" mode="aspectFill" />
          <view class="avatar-badge">
            <text>✓</text>
          </view>
        </view>
        <view class="user-info">
          <text class="company-name">{{ supplierInfo.supplierName }}</text>
          <text class="user-role">{{ getLevelLabel(supplierInfo.level) }}供应商</text>
        </view>
      </view>
      <view class="settings-btn" @tap="goSettings">
        <image class="icon-img" src="/static/icon/shezhi.png" mode="aspectFit" />
      </view>
    </view>

    <!-- 功能菜单 -->
    <view class="menu-section">
      <view class="menu-group">
        <view class="menu-item" @click="goPage('消息通知')">
          <view class="menu-left">
            <image class="menu-icon" src="/static/icon/xiaoxitongzhi_1.png" mode="aspectFit" />
            <text class="menu-text">消息通知</text>
          </view>
          <view class="menu-right">
            <view class="badge" v-if="unreadCount > 0">{{ unreadCount }}</view>
            <text class="menu-arrow">›</text>
          </view>
        </view>
        <view class="menu-item" @click="goAbnormal">
          <view class="menu-left">
            <image class="menu-icon" src="/static/icon/yichangguanli.png" mode="aspectFit" />
            <text class="menu-text">异常管理</text>
          </view>
          <text class="menu-arrow">›</text>
        </view>
        <view class="menu-item" @click="goAbout">
          <view class="menu-left">
            <image class="menu-icon" src="/static/icon/guanyuwomen.png" mode="aspectFit" />
            <text class="menu-text">关于我们</text>
          </view>
          <text class="menu-arrow">›</text>
        </view>
        <view class="menu-item" @click="goPrivacy">
          <view class="menu-left">
            <image class="menu-icon" src="/static/icon/yingsizhengce.png" mode="aspectFit" />
            <text class="menu-text">隐私政策</text>
          </view>
          <text class="menu-arrow">›</text>
        </view>
      </view>
    </view>

    <!-- 退出登录按钮 -->
    <view class="logout-section">
      <button class="logout-btn" @click="handleLogout">
        退出登录
      </button>
    </view>

    <!-- 自定义 TabBar -->
    <CustomTabBar ref="tabBarRef" />
  </view>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import CustomTabBar from '../../../components/CustomTabBar.vue'
import { getSupplierInfo, supplierLogout } from '../../../utils/supplier-api'

const tabBarRef = ref(null)

const supplierInfo = ref({
  supplierName: '',
  level: '',
  contactName: '',
  phone: ''
})

const unreadCount = ref(0)

async function fetchSupplierInfo() {
  try {
    const res = await getSupplierInfo()
    if (res.code === 200 && res.data) {
      supplierInfo.value = {
        supplierName: res.data.supplierName || '',
        level: res.data.level || '',
        contactName: res.data.contactName || '',
        phone: res.data.phone || ''
      }
    }
  } catch (e) {
    console.error('获取供应商信息失败', e)
  }
}

function getLevelLabel(level) {
  const map = {
    'A': 'A级',
    'B': 'B级',
    'C': 'C级'
  }
  return map[level] || '认证'
}

function goSettings() {
  uni.navigateTo({ url: '/pages/supplier/profile/settings' })
}

function goAbout() {
  uni.navigateTo({ url: '/pages/supplier/profile/about' })
}

function goPrivacy() {
  uni.navigateTo({ url: '/pages/supplier/profile/privacy' })
}

function goPage(name) {
  if (name === '消息通知') {
    uni.navigateTo({ url: '/pages/supplier/notification/index' })
  }
}

function goAbnormal() {
  uni.navigateTo({ url: '/pages/supplier/fulfillment/abnormal' })
}

function handleLogout() {
  uni.showModal({
    title: '提示',
    content: '确定退出登录吗？',
    confirmColor: '#ef4444',
    success: async (res) => {
      if (res.confirm) {
        try {
          await supplierLogout()
        } catch (e) {
          console.error('退出登录失败', e)
        } finally {
          uni.clearStorageSync()
          uni.reLaunch({ url: '/pages/login/index' })
        }
      }
    }
  })
}

onMounted(() => {
  if (tabBarRef.value) {
    tabBarRef.value.onPageShow()
  }
  fetchSupplierInfo()
})

function onPageShow() {
  if (tabBarRef.value) {
    tabBarRef.value.onPageShow()
  }
}

onShow(onPageShow)
</script>

<style scoped>
.profile-page {
  min-height: 100vh;
  background: linear-gradient(180deg, #f0f4ff 0%, #f9fafb 100%);
  padding-bottom: 160rpx;
  box-sizing: border-box;
  width: 100%;
}

/* 用户信息卡片 */
.user-card {
  background: linear-gradient(135deg, #1a365d 0%, #2c5282 100%);
  padding: 48rpx 32rpx;
  display: flex;
  justify-content: space-between;
  align-items: center;
  box-sizing: border-box;
  width: 100%;
}

.user-header {
  display: flex;
  align-items: center;
  gap: 24rpx;
  flex: 1;
  min-width: 0;
}

.avatar-wrapper {
  position: relative;
  width: 120rpx;
  height: 120rpx;
  flex-shrink: 0;
}

.avatar {
  width: 100%;
  height: 100%;
  border-radius: 60rpx;
  border: 4rpx solid rgba(255, 255, 255, 0.3);
  background-color: #ffffff;
}

.avatar-badge {
  position: absolute;
  bottom: 0;
  right: 0;
  width: 36rpx;
  height: 36rpx;
  background: linear-gradient(135deg, #10b981 0%, #059669 100%);
  border-radius: 18rpx;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #ffffff;
  font-size: 20rpx;
  border: 2rpx solid #1a365d;
}

.user-info {
  flex: 1;
  min-width: 0;
}

.company-name {
  display: block;
  font-size: 32rpx;
  font-weight: bold;
  color: #ffffff;
  margin-bottom: 8rpx;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.user-role {
  display: block;
  font-size: 24rpx;
  color: rgba(255, 255, 255, 0.8);
}

.settings-btn {
  width: 64rpx;
  height: 64rpx;
  border-radius: 32rpx;
  background-color: rgba(255, 255, 255, 0.15);
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 32rpx;
  flex-shrink: 0;
}

/* 功能菜单 */
.menu-section {
  padding: 24rpx;
  box-sizing: border-box;
  width: 100%;
}

.menu-group {
  background-color: #ffffff;
  border-radius: 24rpx;
  margin-bottom: 20rpx;
  overflow: hidden;
  box-shadow: 0 2rpx 8rpx rgba(0, 0, 0, 0.04);
}

.menu-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 28rpx 24rpx;
  border-bottom: 1rpx solid #f3f4f6;
  transition: background-color 0.2s ease;
}

.menu-item:last-child {
  border-bottom: none;
}

.menu-item:active {
  background-color: #f9fafb;
}

.menu-left {
  display: flex;
  align-items: center;
  gap: 16rpx;
  flex: 1;
  min-width: 0;
}

.menu-icon {
  width: 65rpx;
  height: 65rpx;
  border-radius: 100%;
  padding: 10rpx;
  background-color: #dbeafe;
  flex-shrink: 0;
}

.icon-img {
  width: 42rpx;
  height: 42rpx;
}

.menu-text {
  font-size: 28rpx;
  color: #374151;
}

.menu-right {
  display: flex;
  align-items: center;
  gap: 12rpx;
}

.badge {
  min-width: 36rpx;
  height: 36rpx;
  padding: 0 8rpx;
  background: linear-gradient(135deg, #ef4444 0%, #dc2626 100%);
  border-radius: 18rpx;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 20rpx;
  color: #ffffff;
  font-weight: 600;
}

.menu-arrow {
  font-size: 40rpx;
  color: #d1d5db;
  flex-shrink: 0;
}

/* 退出登录按钮 */
.logout-section {
  padding: 0 24rpx;
  box-sizing: border-box;
  width: 100%;
}

.logout-btn {
  width: 100%;
  height: 88rpx;
  line-height: 88rpx;
  background: linear-gradient(135deg, #1a365d 0%, #2c5282 100%);
  color: #ffffff;
  border: none;
  border-radius: 44rpx;
  font-size: 30rpx;
  font-weight: 600;
  box-shadow: 0 4rpx 12rpx rgba(26, 54, 93, 0.3);
  transition: all 0.3s ease;
}

.logout-btn:active {
  transform: scale(0.98);
  box-shadow: 0 2rpx 8rpx rgba(26, 54, 93, 0.4);
}
</style>
