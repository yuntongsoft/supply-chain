<template>
  <view class="tabbar">
    <view class="tabbar-inner">
      <view
        v-for="(item, index) in tabList"
        :key="index"
        class="tab-item"
        :class="{ active: currentPath === item.pagePath }"
        hover-class="tab-item-hover"
        :hover-stay-time="80"
        @tap="onTap(item)"
      >
        <image
          class="tab-icon"
          :src="currentPath === item.pagePath ? item.selectedIconPath : item.iconPath"
          mode="aspectFit"
        />
        <text class="tab-text">{{ item.text }}</text>
      </view>
    </view>
    <view class="tabbar-safe" :style="{ height: safeBottom + 'px' }"></view>
  </view>
</template>
<script setup>
import { ref, computed } from 'vue'

const currentPath = ref('')

// 底部安全区：优先 safeAreaInsets，其次 screenHeight-safeArea.bottom；
// Android/工具端常见返回 0，兜底 10px 避免手势条压住 tab 文字
const safeBottom = ref(10)
try {
  const sys = uni.getSystemInfoSync()
  let sb = 0
  if (sys.safeAreaInsets && typeof sys.safeAreaInsets.bottom === 'number') {
    sb = sys.safeAreaInsets.bottom
  } else if (sys.safeArea && sys.screenHeight) {
    sb = Math.max(0, sys.screenHeight - sys.safeArea.bottom)
  }
  safeBottom.value = Math.max(sb, 10)
} catch (e) {}

// 供应商端
const supplierTabs = [
  { pagePath: '/pages/supplier/inquiry/index', text: '询价', iconPath: '/static/tabbar/inquiry.png', selectedIconPath: '/static/tabbar/inquiry-active.png' },
  { pagePath: '/pages/supplier/fulfillment/index', text: '履约', iconPath: '/static/tabbar/fulfillment.png', selectedIconPath: '/static/tabbar/fulfillment-active.png' },
  { pagePath: '/pages/supplier/profile/index', text: '我的', iconPath: '/static/tabbar/profile.png', selectedIconPath: '/static/tabbar/profile-active.png' }
]

// 门店端
const storeTabs = [
  { pagePath: '/pages/store/index/index', text: '要货', iconPath: '/static/tabbar/order.png', selectedIconPath: '/static/tabbar/order-active.png' },
  { pagePath: '/pages/store/inquiry/index', text: '进度', iconPath: '/static/tabbar/progress.png', selectedIconPath: '/static/tabbar/progress-active.png' },
  { pagePath: '/pages/store/receipt/index', text: '收货', iconPath: '/static/tabbar/receipt.png', selectedIconPath: '/static/tabbar/receipt-active.png' },
  { pagePath: '/pages/store/mine/index', text: '我的', iconPath: '/static/tabbar/profile.png', selectedIconPath: '/static/tabbar/profile-active.png' }
]

// 本端仅门店与供应商两种角色
const tabList = computed(() => {
  const role = uni.getStorageSync('userInfo')?.role
  if (role === 'store') return storeTabs
  return supplierTabs
})

function syncPath() {
  const pages = getCurrentPages()
  const currentPage = pages[pages.length - 1]
  if (currentPage) currentPath.value = '/' + currentPage.route
}

function onTap(item) {
  if (currentPath.value === item.pagePath) return
  // 原生 tabBar 已移除，统一 reLaunch 保证页面栈干净
  uni.reLaunch({
    url: item.pagePath,
    fail: () => uni.navigateTo({ url: item.pagePath })
  })
}

syncPath()

// 供页面 onShow 调用，刷新选中态
defineExpose({ onPageShow: syncPath })
</script>

<style scoped>
.tabbar {
  position: fixed;
  left: 0;
  right: 0;
  bottom: 0;
  z-index: 999;
  box-sizing: border-box;
  /* 半透明 + 模糊让下方内容透上来，层次比纯白平涂更轻；
     旧版安卓 WebView 不支持 backdrop-filter 时靠 0.94 的白底兜底 */
  background: rgba(255, 255, 255, 0.94);
  -webkit-backdrop-filter: blur(24rpx) saturate(180%);
  backdrop-filter: blur(24rpx) saturate(180%);
  border-top: 1rpx solid rgba(17, 24, 39, 0.06);
  box-shadow: 0 -8rpx 28rpx rgba(17, 24, 39, 0.06);
}

.tabbar-inner {
  display: flex;
  align-items: center;
  height: 108rpx;
  padding: 0 12rpx;
  box-sizing: border-box;
}

/* 安全区高度由行内 style 给定，背景沿用父级，避免多叠一层白 */
.tabbar-safe {
  width: 100%;
  background: transparent;
}

.tab-item {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  height: 88rpx;
  margin: 0 6rpx;
  border-radius: 24rpx;
  transition: background-color 0.22s ease, transform 0.12s ease;
}

/* 小程序不支持 :active 伪类，统一用 hover-class 做按压缩放 */
.tab-item-hover {
  transform: scale(0.94);
}

/* 选中态用淡色胶囊承载，比只换文字颜色更明确 */
.tab-item.active {
  background: rgba(59, 91, 219, 0.08);
}

.tab-icon {
  width: 46rpx;
  height: 46rpx;
  display: block;
  transition: transform 0.22s ease;
}

.tab-item.active .tab-icon {
  transform: translateY(-1rpx) scale(1.08);
}

/* 用 margin 代替 flex gap：旧版安卓 WebView / 小程序不支持 gap 时会图标文字相贴 */
.tab-text {
  margin-top: 6rpx;
  font-size: 20rpx;
  line-height: 1.2;
  color: #98a2b3;
  font-weight: 500;
  white-space: nowrap;
  transition: color 0.22s ease;
}

.tab-item.active .tab-text {
  color: #3b5bdb;
  font-weight: 600;
}
</style>
