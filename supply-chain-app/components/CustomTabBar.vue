<template>
  <view class="custom-tabbar">
    <view 
      v-for="(item, index) in tabList" 
      :key="index"
      class="tab-item"
      :class="{ active: currentPath === item.pagePath }"
      @click="switchTab(item)"
    >
      <image 
        class="tab-icon" 
        :src="currentPath === item.pagePath ? item.selectedIconPath : item.iconPath" 
        mode="aspectFit"
      />
      <text class="tab-text">{{ item.text }}</text>
    </view>
  </view>
</template>

<script setup>
import { ref, computed, onMounted } from 'vue'

const currentPath = ref('')

// 供应商端 TabBar 配置
const supplierTabs = [
  {
    pagePath: '/pages/supplier/inquiry/index',
    text: '询价',
    iconPath: '/static/tabbar/inquiry.png',
    selectedIconPath: '/static/tabbar/inquiry-active.png'
  },
  {
    pagePath: '/pages/supplier/fulfillment/index',
    text: '履约',
    iconPath: '/static/tabbar/fulfillment.png',
    selectedIconPath: '/static/tabbar/fulfillment-active.png'
  },
  {
    pagePath: '/pages/supplier/profile/index',
    text: '我的',
    iconPath: '/static/tabbar/profile.png',
    selectedIconPath: '/static/tabbar/profile-active.png'
  }
]

// 门店端 TabBar 配置
const storeTabs = [
  {
    pagePath: '/pages/store/index/index',
    text: '要货',
    iconPath: '/static/tabbar/order.png',
    selectedIconPath: '/static/tabbar/order-active.png'
  },
  {
    pagePath: '/pages/store/inquiry/index',
    text: '进度',
    iconPath: '/static/tabbar/progress.png',
    selectedIconPath: '/static/tabbar/progress-active.png'
  },
  {
    pagePath: '/pages/store/receipt/index',
    text: '收货',
    iconPath: '/static/tabbar/receipt.png',
    selectedIconPath: '/static/tabbar/receipt-active.png'
  },
  {
    pagePath: '/pages/store/mine/index',
    text: '我的',
    iconPath: '/static/tabbar/profile.png',
    selectedIconPath: '/static/tabbar/profile-active.png'
  }
]

// 根据角色返回对应的 TabBar 配置
const tabList = computed(() => {
  const userInfo = uni.getStorageSync('userInfo')
  const role = userInfo?.role
  
  if (role === 'store') {
    return storeTabs
  }
  return supplierTabs
})

onMounted(() => {
  // 获取当前页面路径
  const pages = getCurrentPages()
  const currentPage = pages[pages.length - 1]
  currentPath.value = '/' + currentPage.route
})

function switchTab(item) {
  if (currentPath.value === item.pagePath) {
    return
  }
  
  // 根据角色决定跳转方式
  const userInfo = uni.getStorageSync('userInfo')
  const role = userInfo?.role
  
  // 供应商端页面使用 switchTab
  if (item.pagePath.startsWith('/pages/supplier/')) {
    uni.switchTab({
      url: item.pagePath,
      fail: (err) => {
        console.error('switchTab failed:', err)
      }
    })
  } 
  // 门店端页面使用 reLaunch（因为门店页面不在 tabBar.list 中）
  else if (item.pagePath.startsWith('/pages/store/')) {
    uni.reLaunch({
      url: item.pagePath,
      fail: (err) => {
        console.error('reLaunch failed:', err)
        // 降级为 navigateTo
        uni.navigateTo({
          url: item.pagePath
        })
      }
    })
  }
}

// 监听页面显示，更新当前路径
function onPageShow() {
  const pages = getCurrentPages()
  const currentPage = pages[pages.length - 1]
  currentPath.value = '/' + currentPage.route
}

// 暴露方法供页面调用
defineExpose({
  onPageShow
})
</script>

<style scoped>
.custom-tabbar {
  position: fixed;
  bottom: 0;
  left: 0;
  right: 0;
  height: 120rpx;
  background-color: #ffffff;
  border-top: 1rpx solid #e5e7eb;
  display: flex;
  align-items: center;
  justify-content: space-around;
  padding-bottom: env(safe-area-inset-bottom);
  z-index: 9999;
  box-shadow: 0 -2rpx 8rpx rgba(0, 0, 0, 0.05);
}

.tab-item {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: flex-start;
  padding-top: 10rpx;
  transition: all 0.3s ease;
  overflow: visible;
}

.tab-item:active {
  opacity: 0.7;
}

.tab-icon {
  width: 45rpx;
  height: 45rpx;
  margin-bottom: 8rpx;
  display: block;
}

.tab-text {
  font-size: 26rpx;
  color: #9ca3af;
  transition: color 0.3s ease;
  line-height: 1.2;
  white-space: nowrap;
}

.tab-item.active .tab-text {
  color: #1a365d;
  font-weight: 600;
}
</style>
