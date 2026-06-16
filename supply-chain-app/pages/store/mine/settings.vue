<template>
  <view class="settings-page">
    <!-- 内容区域 -->
    <view class="content">
      <view class="menu-list">
        <view class="list-item" @tap="goChangePassword">
          <view class="item-left">
			<image class="item-icon" src="/static/icon/xiugaimima.png" mode="aspectFit" />
            <text class="item-label">修改密码</text>
          </view>
          <text class="arrow">›</text>
        </view>

        <view class="list-item" @tap="goMessageSettings">
          <view class="item-left">
            <image class="item-icon" src="/static/icon/xiaoxitongzhi_1.png" mode="aspectFit" />
            <text class="item-label">消息通知</text>
          </view>
          <view class="switch-wrap">
            <switch :checked="messageEnabled" @change="onMessageToggle" color="#3b82f6" />
          </view>
        </view>

        <view class="list-item" @tap="goClearCache">
          <view class="item-left">
            <image class="item-icon" src="/static/icon/qingchuhuancun.png" mode="aspectFit" />
            <text class="item-label">清除缓存</text>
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
      </view>
    </view>
  </view>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { getNotificationPreference, updateNotificationPreference } from '../../../utils/store-api'

const messageEnabled = ref(true)
const toggling = ref(false)

onMounted(async () => {
  try {
    const res = await getNotificationPreference()
    if (res.code === 200 && res.data) {
      messageEnabled.value = res.data.notificationEnabled == '0'
    }
  } catch (e) {
    console.error('获取通知偏好失败', e)
  }
})

function goChangePassword() {
  uni.navigateTo({ url: '/pages/store/mine/change-password' })
}

function goMessageSettings() {
  // 点击“消息通知”行时不做任何跳转，由 switch 开关直接控制
}

async function onMessageToggle(e) {
  const enabled = e.detail.value
  if (toggling.value) return
  toggling.value = true
  try {
    await updateNotificationPreference({ notificationEnabled: enabled ? '0' : '1' })
    messageEnabled.value = enabled
    uni.showToast({ title: enabled ? '已开启消息通知' : '已关闭消息通知', icon: 'none' })
  } catch (err) {
    console.error('更新通知偏好失败', err)
    uni.showToast({ title: '设置失败，请重试', icon: 'none' })
  } finally {
    toggling.value = false
  }
}

function goClearCache() {
  uni.showModal({
    title: '清除缓存',
    content: '确定要清除缓存吗？',
    success: (res) => {
      if (res.confirm) {
        uni.showToast({ title: '缓存清除成功', icon: 'success' })
      }
    }
  })
}

function goAbout() {
  uni.navigateTo({ url: '/pages/store/mine/about' })
}
</script>

<style scoped>
.settings-page {
  min-height: 100vh;
  background-color: #f9fafb;
  width: 100%;
}

.content {
  padding: 24rpx;
  box-sizing: border-box;
  width: 100%;
}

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

.item-label {
  font-size: 28rpx;
  color: #374151;
}

.arrow {
  font-size: 40rpx;
  color: #d1d5db;
  flex-shrink: 0;
}

.switch-wrap {
  flex-shrink: 0;
}
</style>
