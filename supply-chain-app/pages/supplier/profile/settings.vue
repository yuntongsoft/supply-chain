<template>
  <view class="page">
    <!-- 账号与安全 -->
    <view class="group">
      <text class="g-title">账号与安全</text>
      <view class="card">
        <view class="cell" hover-class="cell-hover" :hover-stay-time="60" @tap="goChangePassword">
          <image class="cell-icon" src="/static/icon/xiugaimima.png" mode="aspectFit" />
          <text class="cell-label">修改密码</text>
          <view class="sc-arrow"></view>
        </view>
      </view>
    </view>

    <!-- 通知与存储 -->
    <view class="group">
      <text class="g-title">通知与存储</text>
      <view class="card">
        <view class="cell">
          <image class="cell-icon" src="/static/icon/xiaoxitongzhi_1.png" mode="aspectFit" />
          <text class="cell-label">消息通知</text>
          <switch class="cell-switch" :checked="messageEnabled" color="#3b5bdb" @change="onNotificationChange" />
        </view>
        <view class="cell" hover-class="cell-hover" :hover-stay-time="60" @tap="goClearCache">
          <image class="cell-icon" src="/static/icon/qingchuhuancun.png" mode="aspectFit" />
          <text class="cell-label">清除缓存</text>
          <view class="sc-arrow"></view>
        </view>
      </view>
    </view>

    <!-- 关于平台 -->
    <view class="group">
      <text class="g-title">关于平台</text>
      <view class="card">
        <view class="cell" hover-class="cell-hover" :hover-stay-time="60" @tap="goAbout">
          <image class="cell-icon" src="/static/icon/guanyuwomen.png" mode="aspectFit" />
          <text class="cell-label">关于我们</text>
          <view class="sc-arrow"></view>
        </view>
        <view class="cell" hover-class="cell-hover" :hover-stay-time="60" @tap="goPrivacy">
          <image class="cell-icon" src="/static/icon/yinsizhengce.png" mode="aspectFit" />
          <text class="cell-label">隐私政策</text>
          <view class="sc-arrow"></view>
        </view>
      </view>
    </view>

    <text class="footer">供应链协同采购平台 v1.0.0</text>
  </view>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { getNotificationPreference, updateNotificationPreference } from '../../../utils/supplier-api'
import { clearDictCache } from '../../../utils/dict'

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

async function onNotificationChange(e) {
  const enabled = e.detail.value
  if (toggling.value) return
  toggling.value = true
  messageEnabled.value = enabled
  try {
    await updateNotificationPreference({ notificationEnabled: enabled ? '0' : '1' })
    uni.showToast({ title: enabled ? '已开启消息通知' : '已关闭消息通知', icon: 'none' })
  } catch (err) {
    // 原生 switch 已先翻过去，失败必须回滚，避免界面与后端偏好不一致
    messageEnabled.value = !enabled
    console.error('更新通知偏好失败', err)
    // request 层已弹后端 msg，这里只兜本地异常
    if (!err || !err.code) uni.showToast({ title: '设置失败，请重试', icon: 'none' })
  } finally {
    toggling.value = false
  }
}

function goChangePassword() {
  uni.navigateTo({ url: '/pages/supplier/profile/change-password' })
}

function goClearCache() {
  uni.showModal({
    title: '清除缓存',
    content: '确定要清除本地缓存吗？',
    success: (res) => {
      if (res.confirm) {
        // 只清字典等业务缓存，token 与登录信息保留，避免清缓存把人踢下线
        clearDictCache()
        uni.showToast({ title: '缓存已清除', icon: 'success' })
      }
    }
  })
}

function goAbout() {
  uni.navigateTo({ url: '/pages/supplier/profile/about' })
}

function goPrivacy() {
  uni.navigateTo({ url: '/pages/supplier/profile/privacy' })
}
</script>

<style scoped>
/* 分组标题只承担层级，不加装饰条；图标直接铺在白卡上，不套色块 */
.page {
  min-height: 100vh;
  background: #f5f6f8;
  display: flex;
  flex-direction: column;
  box-sizing: border-box;
  padding: 0 32rpx calc(40rpx + env(safe-area-inset-bottom));
}

.g-title {
  display: block;
  padding: 30rpx 0 12rpx;
  font-size: 26rpx;
  color: #8a94a6;
}

.card {
  background: #ffffff;
  border-radius: 24rpx;
  overflow: hidden;
  box-shadow: 0 2rpx 12rpx rgba(16, 24, 40, 0.04);
}

.cell {
  display: flex;
  align-items: center;
  padding: 28rpx 24rpx;
  border-bottom: 1rpx solid #f0f2f6;
}

.cell:last-child {
  border-bottom: none;
}

/* 小程序不支持 :active 伪类，改用 hover-class 才能三端都有按压反馈 */
.cell-hover {
  background: #f7f9fc;
}

.cell-icon {
  width: 44rpx;
  height: 44rpx;
  flex-shrink: 0;
  /* 用 margin 代替 flex gap：旧版安卓 WebView 不支持 gap */
  margin-right: 22rpx;
  /* 线稿原图是近黑色，压一点免得比正文还重 */
  opacity: 0.8;
}

.cell-label {
  flex: 1;
  font-size: 28rpx;
  color: #1f2937;
}

/* 原生 switch 尺寸按 px 固定，会压过 28rpx 的文字行，收一档 */
.cell-switch {
  transform: scale(0.85);
  transform-origin: right center;
}

.footer {
  /* 内容不足时把版本号压到页面底部，避免悬在半空 */
  margin-top: auto;
  padding-top: 40rpx;
  text-align: center;
  font-size: 22rpx;
  color: #b3bac6;
  letter-spacing: 0.5rpx;
}
</style>
