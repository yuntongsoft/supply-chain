<script>
import { loadAllDict } from './utils/dict'

export default {
  async onLaunch() {
    console.log('App Launch')
    
    // ⭐ 全局初始化字典（从本地存储恢复）
    try {
      await loadAllDict()
      console.log('[App] 字典初始化完成')
    } catch (error) {
      console.error('[App] 字典初始化失败:', error)
    }
    
    // 检查登录状态
    const token = uni.getStorageSync('token')
    const userInfo = uni.getStorageSync('userInfo')
    
    if (!token || !userInfo) {
      // 未登录，跳转到登录页
      uni.reLaunch({
        url: '/pages/login/index'
      })
    } else {
      // 已登录，根据角色跳转
      const role = userInfo.role
      if (role === 'supplier') {
        uni.reLaunch({
          url: '/pages/supplier/inquiry/index'
        })
      } else if (role === 'store') {
        uni.reLaunch({
          url: '/pages/store/index/index'
        })
      }
    }
  },
  onShow: function() {
    console.log('App Show')
  },
  onHide: function() {
    console.log('App Hide')
  }
}
</script>

<style>
/*每个页面公共css */
page {
  background-color: #f9fafb;
  font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, 'Helvetica Neue', Arial, sans-serif;
}

view, text, image, scroll-view, button, input {
  box-sizing: border-box;
}
</style>
