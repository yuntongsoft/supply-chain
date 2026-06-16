<template>
  <view class="mine-page">
    <!-- 用户信息卡片 -->
    <view class="user-card">
      <view class="user-info">
        <view class="avatar">{{ storeInfo.storeName?.charAt(0) || '?' }}</view>
        <view class="info-text">
          <text class="store-name">{{ storeInfo.storeName }}</text>
          <text class="store-role">{{ storeInfo.storeAddress }}</text>
        </view>
      </view>
      <view class="settings-btn" @tap="goSettings">
        <image class="icon-img" src="/static/icon/shezhi.png" mode="aspectFit" />
      </view>
    </view>
    <!-- 其他功能 -->
    <view class="menu-section">
      <view class="menu-list">
        <view class="list-item" @tap="goAbnormals">
          <view class="item-left">
            <image class="item-icon" src="/static/icon/yichangguanli.png" mode="aspectFit" />
            <text class="item-label">异常管理</text>
          </view>
          <text class="arrow">›</text>
        </view>
        <view class="list-item" @tap="goMessage">
          <view class="item-left">
            <image class="item-icon" src="/static/icon/xiaoxitongzhi_1.png" mode="aspectFit" />
            <text class="item-label">消息通知</text>
          </view>
          <text class="arrow">›</text>
        </view>
        <view class="list-item" @tap="goAbout">
          <view class="item-left">
            <image class="item-icon" src="/static/icon/guanyuwomen.png" mode="aspectFit" />
            <text class="item-label">关于我们</text>
          </view>
          <text class="arrow">›</text>
        </view>
        <view class="list-item" @tap="goPrivacy">
          <view class="item-left">
            <image class="item-icon" src="/static/icon/yingsizhengce.png" mode="aspectFit" />
            <text class="item-label">隐私政策</text>
          </view>
          <text class="arrow">›</text>
        </view>
      </view>
    </view>

    <!-- 退出登录 -->
    <view class="logout-section">
      <button class="logout-btn" @tap="handleLogout">退出登录</button>
    </view>

    <!-- 自定义 TabBar -->
    <CustomTabBar ref="tabBarRef" />
  </view>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import CustomTabBar from '../../../components/CustomTabBar.vue'
import { getStoreInfo, storeLogout } from '../../../utils/store-api'

const tabBarRef = ref(null)
const storeInfo = ref({
  storeName: '',
  storeAddress: '',
  phone: ''
})

function goMessage() {
  uni.navigateTo({ url: '/pages/store/inquiry/message' })
}

function goAbnormals() {
  uni.navigateTo({ url: '/pages/store/mine/my-abnormals' })
}

function goSettings() {
  uni.navigateTo({ url: '/pages/store/mine/settings' })
}

function goAbout() {
  uni.navigateTo({ url: '/pages/store/mine/about' })
}

function goPrivacy() {
  uni.navigateTo({ url: '/pages/store/mine/privacy' })
}

async function fetchStoreInfo() {
  try {
    const res = await getStoreInfo()
    if (res.code === 200 && res.data) {
      storeInfo.value = {
        storeName: res.data.storeName || '',
        storeAddress: res.data.address || '',
        phone: res.data.phone || ''
      }
    }
  } catch (e) {
    console.error('获取门店信息失败', e)
  }
}

function handleLogout() {
  uni.showModal({
    title: '提示',
    content: '确定要退出登录吗？',
    success: async (res) => {
      if (res.confirm) {
        try {
          await storeLogout()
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
  fetchStoreInfo()
})

function onPageShow() {
  if (tabBarRef.value) {
    tabBarRef.value.onPageShow()
  }
}
</script>

<style scoped>
.mine-page {
  min-height: 100vh;
  background-color: #f9fafb;
  padding-bottom: 180rpx;
  box-sizing: border-box;
  width: 100%;
}

/* 用户卡片 */
.user-card {
  background: linear-gradient(135deg, #1a365d 0%, #2c5282 100%);
  padding: 48rpx 32rpx;
  display: flex;
  justify-content: space-between;
  align-items: center;
  box-sizing: border-box;
  width: 100%;
}

.user-info {
  display: flex;
  align-items: center;
  gap: 24rpx;
  flex: 1;
  min-width: 0;
}

.avatar {
  width: 100rpx;
  height: 100rpx;
  border-radius: 50rpx;
  background-color: rgba(255, 255, 255, 0.2);
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 48rpx;
  color: #ffffff;
  font-weight: bold;
  flex-shrink: 0;
}

.info-text {
  display: flex;
  flex-direction: column;
  gap: 8rpx;
  flex: 1;
  min-width: 0;
}

.store-name {
  font-size: 32rpx;
  font-weight: bold;
  color: #ffffff;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.store-role {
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

/* 菜单区域 */
.menu-section {
  margin-top: 24rpx;
  padding: 0 24rpx;
  box-sizing: border-box;
  width: 100%;
}

/* 列表菜单 */
.menu-list {
  background-color: #ffffff;
  border-radius: 24rpx;
  overflow: hidden;
  box-shadow: 0 2rpx 8rpx rgba(0, 0, 0, 0.04);
  box-sizing: border-box;
  width: 100%;
}

.list-item {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 28rpx 24rpx;
  border-bottom: 1rpx solid #f3f4f6;
  box-sizing: border-box;
  width: 100%;
}

.list-item:last-child {
  border-bottom: none;
}

.item-left {
  display: flex;
  align-items: center;
  gap: 16rpx;
  flex: 1;
  min-width: 0;
}

.item-icon {
  width: 65rpx;
  height: 65rpx;
  border-radius: 100%;
  padding: 10rpx;
  background-color: #dbeafe;
}

.icon-img {
  width: 42rpx;
  height: 42rpx;
}

.item-label {
  font-size: 28rpx;
  color: #374151;
}

.arrow {
  font-size: 40rpx;
  color: #d1d5db;
  flex-shrink: 0;
}

/* 退出登录 */
.logout-section {
  margin: 48rpx 24rpx 0;
  box-sizing: border-box;
  width: calc(100% - 48rpx);
}

.logout-btn {
  width: calc(100% - 48rpx);
  margin: 24rpx;
  height: 88rpx;
  line-height: 88rpx;
  background: linear-gradient(135deg, #1a365d 0%, #2c5282 50%, #1e40af 100%);
  color: #ffffff;
  border: none;
  border-radius: 44rpx;
  font-size: 30rpx;
  font-weight: 600;
  box-shadow: 0 4rpx 12rpx rgba(239, 68, 68, 0.3);
  transition: all 0.3s ease;
}
</style>
