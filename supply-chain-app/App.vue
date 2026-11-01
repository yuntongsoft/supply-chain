<script>
import { loadAllDict } from './utils/dict'
import { installStatusBarSync } from './utils/nav.js'

export default {
  async onLaunch() {
    console.log('App Launch')

    // 最先注册：跳转到原生导航栏页面时把状态栏底色复位成该页导航栏色，
    // 否则从深色自定义头部页进入普通页面会残留一条深色拼接带
    installStatusBarSync()
    
    // 全局初始化字典（从本地存储恢复）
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
      // 已登录，根据角色跳转（本端仅门店与供应商两种角色）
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
/* ========== 全局基础 ========== */
page {
  background-color: #f5f6f8;
  font-family: -apple-system, BlinkMacSystemFont, 'PingFang SC', 'HarmonyOS Sans SC',
    'Microsoft YaHei', sans-serif;
  font-size: 28rpx;
  color: #1b2233;
  -webkit-font-smoothing: antialiased;
  /* H5/App WebView 点击时不再出现蓝色高亮块 */
  -webkit-tap-highlight-color: transparent;
}

view, text, image, scroll-view, button, input, textarea {
  box-sizing: border-box;
}

/* 去掉小程序/App 按钮默认边框 */
button::after {
  border: none;
}

/* ========== 状态栏占位 ==========
 * App（immersed）取真实状态栏高度，小程序固定 25px，H5 为 0 需补留白
 */
.sc-status-pad {
  height: var(--status-bar-height);
}

/* #ifdef H5 */
.sc-status-pad {
  height: 16px;
}
/* #endif */

/* ========== 底部安全区 ==========
 * 先给常量兜底，再叠加安全区；constant() 兼容 iOS 11.0-11.2
 */
.sc-safe-bottom {
  padding-bottom: 0;
  padding-bottom: constant(safe-area-inset-bottom);
  padding-bottom: env(safe-area-inset-bottom);
}

/* ========== 页面容器 ========== */
.sc-page {
  min-height: 100vh;
  background: #f5f6f8;
  /* 为底部导航预留空间（env 不被支持时仍保有 120rpx 兜底） */
  padding-bottom: 120rpx;
  padding-bottom: calc(120rpx + constant(safe-area-inset-bottom));
  padding-bottom: calc(120rpx + env(safe-area-inset-bottom));
}

.sc-page-flex {
  display: flex;
  flex-direction: column;
  height: 100vh;
  background: #f5f6f8;
  overflow: hidden;
}

/* #ifdef H5 */
/* H5 地址栏伸缩会裁切 100vh，改用动态视口高度 */
.sc-page-flex {
  height: 100dvh;
}
/* #endif */

/* ========== 卡片 ==========
 * 全站仅三级：标准卡 / 线性卡 / 浮动卡（hero 上浮）
 * 圆角固定 24rpx（浮动卡 32rpx），阴影固定一处，禁止页面自造
 */
.sc-card {
  background: #ffffff;
  border-radius: 24rpx;
  box-shadow: 0 4rpx 20rpx rgba(16, 24, 40, 0.05);
}

.sc-card-line {
  background: #ffffff;
  border-radius: 24rpx;
  border: 1rpx solid #eef0f4;
}

.sc-card-float {
  background: #ffffff;
  border-radius: 32rpx;
  box-shadow: 0 12rpx 32rpx rgba(10, 20, 46, 0.08);
}

/* 卡片内边距规范：上下 28rpx / 左右 24rpx */
.sc-card-pad {
  padding: 28rpx 24rpx;
}

/* ========== 文本 ========== */
.sc-title {
  font-size: 34rpx;
  font-weight: 600;
  color: #111827;
}

.sc-subtitle {
  font-size: 24rpx;
  color: #8a94a6;
}

.sc-label {
  font-size: 24rpx;
  color: #8a94a6;
}

.sc-value {
  font-size: 28rpx;
  color: #1b2233;
  font-weight: 500;
}

.sc-num {
  font-weight: 700;
  color: #111827;
  font-variant-numeric: tabular-nums;
}

/* ========== 状态标签（浅底深字胶囊） ========== */
.sc-tag {
  display: inline-flex;
  align-items: center;
  padding: 4rpx 16rpx;
  border-radius: 10rpx;
  font-size: 22rpx;
  line-height: 1.5;
  font-weight: 500;
  flex-shrink: 0;
}

.sc-tag-blue { background: #eef3ff; color: #3b5bdb; }
.sc-tag-green { background: #e9f9f1; color: #0e9f6e; }
.sc-tag-orange { background: #fff4e5; color: #d97706; }
.sc-tag-red { background: #feecec; color: #dc2626; }
.sc-tag-gray { background: #f3f4f6; color: #6b7280; }
.sc-tag-purple { background: #f3efff; color: #7c4dff; }
.sc-tag-cyan { background: #e6f7fb; color: #0e7490; }
.sc-tag-yellow { background: #fdf6e3; color: #b45309; }

/* ========== 按钮 ========== */
.sc-btn {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8rpx;
  height: 76rpx;
  padding: 0 32rpx;
  border-radius: 16rpx;
  font-size: 28rpx;
  font-weight: 600;
  line-height: 1;
  transition: opacity 0.15s ease;
}

.sc-btn:active { opacity: 0.8; }

.sc-btn-primary {
  background: linear-gradient(135deg, #4f6ef7, #3b5bdb);
  color: #ffffff;
  box-shadow: 0 6rpx 16rpx rgba(59, 91, 219, 0.24);
}

.sc-btn-ghost {
  background: #eef3ff;
  color: #3b5bdb;
}

.sc-btn-line {
  background: #ffffff;
  border: 1rpx solid #dde1e8;
  color: #4b5563;
  font-weight: 500;
}

.sc-btn-sm {
  height: 60rpx;
  padding: 0 26rpx;
  border-radius: 12rpx;
  font-size: 24rpx;
}

/* 大按钮：底部主操作（提交/确认） */
.sc-btn-lg {
  height: 88rpx;
  border-radius: 20rpx;
  font-size: 30rpx;
}

.sc-btn-block {
  width: 100%;
}

.sc-btn-danger {
  background: linear-gradient(135deg, #f05252, #dc2626);
  color: #ffffff;
  box-shadow: 0 6rpx 16rpx rgba(220, 38, 38, 0.22);
}

/* 弱按钮：取消/重置等低频操作 */
.sc-btn-weak {
  background: #f3f5f9;
  color: #5c6679;
  font-weight: 500;
}

.sc-btn[disabled],
.sc-btn-disabled {
  opacity: 0.5;
  pointer-events: none;
}

/* ========== 列表单元格 ========== */
.sc-cell {
  display: flex;
  align-items: center;
  gap: 20rpx;
  padding: 28rpx 24rpx;
  background: #ffffff;
  transition: background 0.15s ease;
}

.sc-cell:active {
  background: #fafbfc;
}

.sc-cell-line {
  border-bottom: 1rpx solid #f2f4f7;
}

.sc-arrow {
  width: 14rpx;
  height: 14rpx;
  border-left: 3rpx solid #c4cbd6;
  border-bottom: 3rpx solid #c4cbd6;
  transform: rotate(-135deg);
  flex-shrink: 0;
}

/* ========== 区块标题 ========== */
.sc-section-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 8rpx 8rpx 20rpx;
}

.sc-section-title {
  position: relative;
  padding-left: 18rpx;
  font-size: 30rpx;
  font-weight: 600;
  color: #111827;
  line-height: 1.35;
}

/* 左侧品牌渐变竖条：全站区块标题统一锚点 */
.sc-section-title::before {
  content: '';
  position: absolute;
  left: 0;
  top: 50%;
  width: 6rpx;
  height: 26rpx;
  margin-top: -13rpx;
  border-radius: 3rpx;
  background: linear-gradient(180deg, #4f76f6, #3b5bdb);
}

/* ========== 通用空态 ========== */
.sc-empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  padding: 120rpx 0;
}

.sc-empty-img {
  width: 150rpx;
  height: 150rpx;
  opacity: 0.85;
}

.sc-empty-text {
  margin-top: 28rpx;
  font-size: 26rpx;
  color: #98a2b3;
}

.sc-empty-desc {
  margin-top: 10rpx;
  font-size: 22rpx;
  color: #c0c7d2;
}

.sc-divider {
  height: 1rpx;
  background: #f2f4f7;
}

/* ========== 数据指标（三列/四列统计行） ========== */
.sc-kpi-row {
  display: flex;
  align-items: flex-start;
}

.sc-kpi {
  flex: 1;
  min-width: 0;
}

.sc-kpi + .sc-kpi {
  border-left: 1rpx solid #eef0f4;
  padding-left: 24rpx;
}

.sc-kpi-label {
  display: block;
  font-size: 22rpx;
  color: #8a94a6;
}

.sc-kpi-value {
  display: flex;
  align-items: baseline;
  gap: 6rpx;
  margin-top: 10rpx;
}

.sc-kpi-num {
  font-size: 44rpx;
  font-weight: 800;
  color: #111827;
  line-height: 1.1;
  font-variant-numeric: tabular-nums;
}

.sc-kpi-unit {
  font-size: 22rpx;
  color: #8a94a6;
}

/* 深色 hero 内的统计行 */
.sc-kpi-row-light .sc-kpi + .sc-kpi {
  border-left-color: rgba(255, 255, 255, 0.16);
}

.sc-kpi-row-light .sc-kpi-num {
  color: #ffffff;
}

.sc-kpi-row-light .sc-kpi-label {
  color: rgba(255, 255, 255, 0.62);
}

.sc-kpi-row-light .sc-kpi-unit {
  color: rgba(255, 255, 255, 0.45);
}

/* ========== 筛选胶囊（横向滚动筛选栏） ========== */
.sc-chip {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  height: 56rpx;
  padding: 0 24rpx;
  border-radius: 28rpx;
  background: #ffffff;
  border: 1rpx solid #e8ebf0;
  font-size: 24rpx;
  color: #5c6679;
  transition: all 0.15s ease;
}

.sc-chip:active {
  opacity: 0.72;
}

.sc-chip-on {
  background: #eef3ff;
  border-color: #c7d5ff;
  color: #3b5bdb;
  font-weight: 600;
}

/* ========== 通用点击反馈 ========== */
/* 可点卡片/自定义块加 .sc-press 即可获得统一按压态 */
.sc-press {
  transition: opacity 0.15s ease;
}

.sc-press:active {
  opacity: 0.72;
}

/* ========== 数字与金额：等宽对齐 ========== */
.sc-amount {
  font-variant-numeric: tabular-nums;
  font-weight: 700;
  color: #111827;
}

/* ========== 骨架屏 ========== */
.sc-skeleton {
  background: linear-gradient(90deg, #f0f2f6 25%, #f7f8fb 37%, #f0f2f6 63%);
  background-size: 400% 100%;
  animation: sc-shimmer 1.4s ease infinite;
  border-radius: 12rpx;
}

@keyframes sc-shimmer {
  0% {
    background-position: 100% 50%;
  }
  100% {
    background-position: 0 50%;
  }
}
</style>
