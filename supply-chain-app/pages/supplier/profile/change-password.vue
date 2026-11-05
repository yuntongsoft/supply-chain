<template>
  <view class="page">
    <view class="card">
      <view class="field">
        <text class="field-label">旧密码</text>
        <input class="field-input" type="password" v-model="formData.oldPassword" placeholder="请输入旧密码" maxlength="20" />
      </view>
      <view class="field">
        <text class="field-label">新密码</text>
        <input class="field-input" type="password" v-model="formData.newPassword" placeholder="请输入新密码（8-32 位，含字母和数字）" maxlength="32" />
      </view>
      <view class="field">
        <text class="field-label">确认新密码</text>
        <input class="field-input" type="password" v-model="formData.confirmPassword" placeholder="请再次输入新密码" maxlength="20" />
      </view>
    </view>

    <view class="tips">
      <view class="tips-dot"></view>
      <text class="tips-text">密码需为 8-32 位，且同时包含字母与数字</text>
    </view>

    <button class="btn-primary" :loading="submitting" @tap="handleSubmit">
      <text class="btn-text">确认修改</text>
    </button>
  </view>
</template>

<script setup>
import { ref } from 'vue'
import { changeSupplierPassword } from '../../../utils/supplier-api'

const submitting = ref(false)

const formData = ref({
  oldPassword: '',
  newPassword: '',
  confirmPassword: ''
})

function validateForm() {
  if (!formData.value.oldPassword) {
    uni.showToast({ title: '请输入旧密码', icon: 'none' })
    return false
  }
  if (!formData.value.newPassword) {
    uni.showToast({ title: '请输入新密码', icon: 'none' })
    return false
  }
  if (formData.value.newPassword.length < 8 || formData.value.newPassword.length > 32) {
    uni.showToast({ title: '新密码长度须为 8-32 位', icon: 'none' })
    return false
  }
  if (!/[A-Za-z]/.test(formData.value.newPassword) || !/\d/.test(formData.value.newPassword)) {
    uni.showToast({ title: '新密码须同时包含字母和数字', icon: 'none' })
    return false
  }
  if (!formData.value.confirmPassword) {
    uni.showToast({ title: '请确认新密码', icon: 'none' })
    return false
  }
  if (formData.value.newPassword !== formData.value.confirmPassword) {
    uni.showToast({ title: '两次输入的密码不一致', icon: 'none' })
    return false
  }
  return true
}

async function handleSubmit() {
  if (submitting.value || !validateForm()) return
  try {
    submitting.value = true
    // 明文密码依赖 HTTPS 传输，由后端使用 BCrypt 加盐校验
    const res = await changeSupplierPassword({
      oldPassword: formData.value.oldPassword,
      newPassword: formData.value.newPassword,
      confirmPassword: formData.value.confirmPassword
    })
    if (res.code === 200) {
      uni.showToast({ title: '密码修改成功', icon: 'success', duration: 1500 })
      setTimeout(() => {
        // 首次登录是 reLaunch 进来的，没有上一页可退，直接进首页
        if (getCurrentPages().length > 1) {
          uni.navigateBack()
        } else {
          uni.reLaunch({ url: '/pages/supplier/inquiry/index' })
        }
      }, 1500)
    } else {
      uni.showToast({ title: res.msg || '修改失败', icon: 'none' })
    }
  } catch (e) {
    console.error('修改密码失败', e)
    // request 层已弹后端 msg，这里只兜本地异常
    if (!e || !e.code) uni.showToast({ title: '修改失败，请重试', icon: 'none' })
  } finally {
    submitting.value = false
  }
}
</script>

<style scoped>
.page {
  min-height: 100vh;
  background: #f5f6f8;
  padding: 24rpx 24rpx calc(40rpx + env(safe-area-inset-bottom));
  box-sizing: border-box;
}

.card {
  background: #ffffff;
  border-radius: 20rpx;
  padding: 0 28rpx;
  box-shadow: 0 2rpx 12rpx rgba(17, 24, 39, 0.04);
}

.field {
  padding: 28rpx 0;
}

.field + .field {
  border-top: 1rpx solid #f2f4f7;
}

.field-label {
  display: block;
  font-size: 24rpx;
  color: #98a2b3;
  margin-bottom: 14rpx;
}

.field-input {
  height: 60rpx;
  font-size: 30rpx;
  color: #1f2937;
}

.tips {
  display: flex;
  align-items: flex-start;
  gap: 12rpx;
  margin-top: 24rpx;
  padding: 0 8rpx;
}

.tips-dot {
  width: 8rpx;
  height: 8rpx;
  border-radius: 50%;
  background: #3b5bdb;
  margin-top: 14rpx;
  flex-shrink: 0;
}

.tips-text {
  flex: 1;
  font-size: 23rpx;
  color: #98a2b3;
  line-height: 1.7;
}

.btn-primary {
  margin: 48rpx 0 0;
  width: 100%;
  height: 96rpx;
  display: flex;
  align-items: center;
  justify-content: center;
  background: #3b5bdb;
  border-radius: 20rpx;
  border: none;
}

.btn-primary::after {
  border: none;
}

.btn-primary:active {
  background: #3450c4;
}

.btn-text {
  font-size: 30rpx;
  font-weight: 500;
  color: #ffffff;
}
</style>
