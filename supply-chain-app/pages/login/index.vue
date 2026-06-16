<template>
  <view class="login-page">
    <!-- 背景装饰 -->
    <view class="bg-decoration">
      <view class="circle circle-1"></view>
      <view class="circle circle-2"></view>
      <view class="circle circle-3"></view>
    </view>

    <!-- Logo 区域 -->
    <view class="logo-section">
      <view class="logo-wrapper">
        <image class="logo" src="/static/logo.png" mode="aspectFit" />
      </view>
      <text class="app-title">供应链协同采购平台</text>
      <text class="app-subtitle">统一入口</text>
    </view>

    <!-- 登录表单 -->
    <view class="login-form">
      <view class="form-card">
        <!-- 用户类型切换 -->
        <view class="user-type-switch">
          <view
            class="type-btn"
            :class="{ active: loginForm.userType === 'supplier' }"
            @click="switchUserType('supplier')"
          >供应商</view>
          <view
            class="type-btn"
            :class="{ active: loginForm.userType === 'store' }"
            @click="switchUserType('store')"
          >门店</view>
        </view>

        <view class="input-group">
          <view class="input-icon">
            <image src="/static/icon/user.png" mode="aspectFit" class="input-img" />
          </view>
          <input
            class="form-input"
            v-model="loginForm.username"
            :placeholder="loginForm.userType === 'supplier' ? '请输入供应商账号' : '请输入门店账号'"
            placeholder-class="input-placeholder"
          />
        </view>

        <view class="input-group">
          <view class="input-icon">
            <image src="/static/icon/pwd.png" mode="aspectFit" class="input-img" />
          </view>
          <input
            class="form-input"
            v-model="loginForm.password"
            type="password"
            placeholder="请输入密码"
            placeholder-class="input-placeholder"
          />
        </view>

        <view class="protocol-check">
          <checkbox-group @change="onProtocolChange">
            <label class="protocol-label">
              <checkbox :checked="agreeProtocol" color="#1a365d" style="transform:scale(0.8)" />
              <text class="protocol-text">我已阅读并同意</text>
              <text class="protocol-link" @click.stop="goToAgreement">《用户服务协议》</text>
            </label>
          </checkbox-group>
        </view>

        <button class="btn-login" @click="handleLogin">
          <text class="btn-text">登 录</text>
        </button>


      </view>
    </view>

    <!-- 底部提示 -->
    <view class="footer-tips">
      <text class="tip-text">© 2024 Supply Chain Management System. All Rights Reserved.</text>
    </view>
  </view>
</template>

<script setup>
import { ref } from 'vue'
import authApi from '@/utils/auth.js'
import { loadAllDict } from '@/utils/dict.js'
import { md5 } from '@/utils/crypto.js'

const loginForm = ref({
  username: '',
  password: '',
  userType: 'supplier'
})

const agreeProtocol = ref(false)

function onProtocolChange(e) {
  agreeProtocol.value = e.detail.value.length > 0
}

function handleLogin() {
  if (!loginForm.value.username) {
    uni.showToast({ title: '请输入用户名', icon: 'none' })
    return
  }
  if (!loginForm.value.password) {
    uni.showToast({ title: '请输入密码', icon: 'none' })
    return
  }
  if (!agreeProtocol.value) {
    uni.showToast({ title: '请先阅读并同意用户服务协议', icon: 'none' })
    return
  }

  uni.showLoading({ title: '登录中...' })

  // 对密码进行MD5加密后传输，避免明文传输
  const encryptedPassword = md5(loginForm.value.password)
  
  const data = {
    username: loginForm.value.username,
    password: encryptedPassword
  }

  const loginPromise = loginForm.value.userType === 'supplier'
    ? authApi.supplierLogin(data)
    : authApi.storeLogin(data)

  loginPromise.then(async (res) => {
    uni.hideLoading()
    uni.setStorageSync('token', res.token)
    uni.setStorageSync('userInfo', {
      username: loginForm.value.username,
      role: loginForm.value.userType,
      supplierId: res.supplier?.id || null,
      supplierName: res.supplierName || res.supplier?.supplierName || '',
      storeId: res.store?.id || null,
      storeName: res.store?.storeName || ''
    })

    // 加载字典数据
    try {
      uni.showLoading({ title: '初始化...' })
      await loadAllDict()
      uni.hideLoading()
    } catch (error) {
      uni.hideLoading()
      console.error('[登录] 字典加载失败，但不影响登录', error)
    }

    uni.showToast({
      title: '登录成功',
      icon: 'success',
      duration: 1500
    })

    setTimeout(() => {
      if (loginForm.value.userType === 'supplier') {
        uni.reLaunch({ url: '/pages/supplier/inquiry/index' })
      } else {
        uni.reLaunch({ url: '/pages/store/index/index' })
      }
    }, 1500)
  }).catch((err) => {
    uni.hideLoading()
    console.error('登录失败', err)
  })
}



function switchUserType(type) {
  loginForm.value.userType = type
}

function goToAgreement() {
  uni.navigateTo({ url: '/pages/login/agreement' })
}
</script>

<style scoped>
.login-page {
  min-height: 100vh;
  background: linear-gradient(135deg, #1a365d 0%, #2c5282 50%, #1e40af 100%);
  position: relative;
  overflow: hidden;
  box-sizing: border-box;
  width: 100%;
}

/* 背景装饰 */
.bg-decoration {
  position: absolute;
  inset: 0;
  overflow: hidden;
  pointer-events: none;
}

.circle {
  position: absolute;
  border-radius: 50%;
  background: rgba(255, 255, 255, 0.1);
}

.circle-1 {
  width: 600rpx;
  height: 600rpx;
  top: -300rpx;
  right: -200rpx;
}

.circle-2 {
  width: 400rpx;
  height: 400rpx;
  bottom: -150rpx;
  left: -100rpx;
}

.circle-3 {
  width: 300rpx;
  height: 300rpx;
  top: 50%;
  left: 50%;
  transform: translate(-50%, -50%);
  background: rgba(255, 255, 255, 0.05);
}

/* Logo 区域 */
.logo-section {
	padding: 180rpx 24rpx 80rpx;
	/* #ifdef H5 */
		padding: 80rpx 24rpx 80rpx;
	/* #endif */
  display: flex;
  flex-direction: column;
  align-items: center;
  position: relative;
  z-index: 1;
}

.logo-wrapper {
  width: 180rpx;
  height: 180rpx;
  border-radius: 90rpx;
  background: rgba(255, 255, 255, 0.15);
  backdrop-filter: blur(10rpx);
  display: flex;
  align-items: center;
  justify-content: center;
  margin-bottom: 32rpx;
  box-shadow: 0 8rpx 24rpx rgba(0, 0, 0, 0.2);
  border: 4rpx solid rgba(255, 255, 255, 0.2);
}

.logo {
  width: 120rpx;
  height: 120rpx;
}

.app-title {
  font-size: 44rpx;
  font-weight: bold;
  color: #ffffff;
  margin-bottom: 12rpx;
  text-align: center;
}

.app-subtitle {
  font-size: 28rpx;
  color: rgba(255, 255, 255, 0.8);
  text-align: center;
}

/* 登录表单 */
.login-form {
  padding: 0 24rpx;
  position: relative;
  z-index: 1;
}

.form-card {
  background-color: #ffffff;
  border-radius: 32rpx;
  padding: 48rpx 32rpx;
  box-shadow: 0 8rpx 24rpx rgba(0, 0, 0, 0.15);
}

.user-type-switch {
  display: flex;
  background-color: #f3f4f6;
  border-radius: 16rpx;
  padding: 6rpx;
  margin-bottom: 32rpx;
}

.type-btn {
  flex: 1;
  height: 72rpx;
  line-height: 72rpx;
  text-align: center;
  font-size: 28rpx;
  color: #6b7280;
  border-radius: 12rpx;
  transition: all 0.3s ease;
}

.type-btn.active {
  background-color: #ffffff;
  color: #1a365d;
  font-weight: 600;
  box-shadow: 0 2rpx 8rpx rgba(0, 0, 0, 0.1);
}

.input-group {
  display: flex;
  align-items: center;
  background-color: #f9fafb;
  border-radius: 16rpx;
  padding: 0 24rpx;
  margin-bottom: 24rpx;
  border: 2rpx solid #e5e7eb;
  transition: all 0.3s ease;
}

.input-group:focus-within {
  border-color: #3b82f6;
  background-color: #ffffff;
  box-shadow: 0 0 0 4rpx rgba(59, 130, 246, 0.1);
}

.protocol-check {
  margin-bottom: 24rpx;
}

.protocol-label {
  display: flex;
  align-items: center;
}

.protocol-text {
  font-size: 24rpx;
  color: #6b7280;
}

.protocol-link {
  font-size: 24rpx;
  color: #3b82f6;
}

.input-icon {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 80rpx;
  height: 100%;
}

.input-img {
  width: 40rpx;
  height: 40rpx;
}

.form-input {
  flex: 1;
  height: 88rpx;
  font-size: 28rpx;
  color: #1f2937;
}

.input-placeholder {
  color: #9ca3af;
}

.btn-login {
  width: 100%;
  height: 88rpx;
  line-height: 88rpx;
  background: linear-gradient(135deg, #1a365d 0%, #2c5282 100%);
  border-radius: 16rpx;
  border: none;
  margin-top: 16rpx;
  box-shadow: 0 4rpx 12rpx rgba(26, 54, 93, 0.3);
  transition: all 0.3s ease;
}

.btn-login:active {
  transform: scale(0.98);
  box-shadow: 0 2rpx 8rpx rgba(26, 54, 93, 0.4);
}

.btn-text {
  color: #ffffff;
  font-size: 32rpx;
  font-weight: 600;
}

.form-footer {
  text-align: center;
  margin-top: 24rpx;
}

.forgot-link {
  font-size: 26rpx;
  color: #3b82f6;
}

/* 底部提示 */
.footer-tips {
  position: absolute;
  bottom: 40rpx;
  left: 0;
  right: 0;
  text-align: center;
  padding: 0 24rpx;
}

.tip-text {
  font-size: 24rpx;
  color: rgba(255, 255, 255, 0.7);
}
</style>
