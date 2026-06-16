<template>
  <view class="change-password-page">
    <!-- 表单区域 -->
    <view class="form-container">
      <view class="form-item">
        <text class="form-label">旧密码</text>
        <input 
          class="form-input" 
          type="password"
          v-model="formData.oldPassword"
          placeholder="请输入旧密码"
          maxlength="20"
        />
      </view>

      <view class="form-item">
        <text class="form-label">新密码</text>
        <input 
          class="form-input" 
          type="password"
          v-model="formData.newPassword"
          placeholder="请输入新密码（至少6位）"
          maxlength="20"
        />
      </view>

      <view class="form-item">
        <text class="form-label">确认密码</text>
        <input 
          class="form-input" 
          type="password"
          v-model="formData.confirmPassword"
          placeholder="请再次输入新密码"
          maxlength="20"
        />
      </view>

      <!-- 提示信息 -->
      <view class="tips">
        <text class="tips-icon">💡</text>
        <text class="tips-text">密码长度不能少于6位，建议包含字母和数字</text>
      </view>

      <!-- 提交按钮 -->
      <button class="submit-btn" @tap="handleSubmit" :loading="submitting">
        确认修改
      </button>
    </view>
  </view>
</template>

<script setup>
import { ref } from 'vue'
import { changeSupplierPassword } from '../../../utils/supplier-api'
import { md5 } from '../../../utils/crypto'

const submitting = ref(false)

const formData = ref({
  oldPassword: '',
  newPassword: '',
  confirmPassword: ''
})

/**
 * 表单验证
 */
function validateForm() {
  if (!formData.value.oldPassword) {
    uni.showToast({ title: '请输入旧密码', icon: 'none' })
    return false
  }
  
  if (!formData.value.newPassword) {
    uni.showToast({ title: '请输入新密码', icon: 'none' })
    return false
  }
  
  if (formData.value.newPassword.length < 6) {
    uni.showToast({ title: '新密码长度不能少于6位', icon: 'none' })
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

/**
 * 提交修改
 */
async function handleSubmit() {
  if (!validateForm()) {
    return
  }
  
  try {
    submitting.value = true
    
    const res = await changeSupplierPassword({
      oldPassword: md5(formData.value.oldPassword),
      newPassword: md5(formData.value.newPassword),
      confirmPassword: md5(formData.value.confirmPassword)
    })
    
    if (res.code === 200) {
      uni.showToast({ 
        title: '密码修改成功', 
        icon: 'success',
        duration: 1500
      })
      
      // 延迟返回上一页
      setTimeout(() => {
        uni.navigateBack()
      }, 1500)
    } else {
      uni.showToast({ title: res.msg || '修改失败', icon: 'none' })
    }
    
  } catch (e) {
    console.error('修改密码失败', e)
    uni.showToast({ 
      title: '修改失败，请重试', 
      icon: 'none' 
    })
  } finally {
    submitting.value = false
  }
}
</script>

<style scoped>
.change-password-page {
  min-height: 100vh;
  background-color: #f9fafb;
  padding: 24rpx;
  box-sizing: border-box;
  width: 100%;
}

.form-container {
  background-color: #ffffff;
  border-radius: 24rpx;
  padding: 32rpx 24rpx;
  box-shadow: 0 2rpx 8rpx rgba(0, 0, 0, 0.04);
  box-sizing: border-box;
  width: 100%;
}

.form-item {
  margin-bottom: 32rpx;
  box-sizing: border-box;
  width: 100%;
}

.form-item:last-of-type {
  margin-bottom: 24rpx;
}

.form-label {
  display: block;
  font-size: 28rpx;
  color: #374151;
  margin-bottom: 12rpx;
  font-weight: bold;
}

.form-input {
  width: 100%;
  height: 88rpx;
  background-color: #f9fafb;
  border: 2rpx solid #e5e7eb;
  border-radius: 16rpx;
  padding: 0 24rpx;
  font-size: 28rpx;
  color: #1f2937;
  box-sizing: border-box;
}

.form-input:focus {
  border-color: #3b82f6;
  background-color: #ffffff;
}

.tips {
  display: flex;
  align-items: flex-start;
  gap: 12rpx;
  padding: 20rpx;
  background-color: #eff6ff;
  border-radius: 12rpx;
  margin-bottom: 32rpx;
  box-sizing: border-box;
  width: 100%;
}

.tips-icon {
  font-size: 28rpx;
  flex-shrink: 0;
}

.tips-text {
  font-size: 24rpx;
  color: #1e40af;
  line-height: 1.6;
  flex: 1;
}

.submit-btn {
  width: 100%;
  height: 88rpx;
  line-height: 88rpx;
  background: linear-gradient(135deg, #3b82f6 0%, #1d4ed8 100%);
  color: #ffffff;
  font-size: 32rpx;
  font-weight: bold;
  border-radius: 16rpx;
  border: none;
  padding: 0;
  margin: 0;
  box-shadow: 0 4rpx 12rpx rgba(59, 130, 246, 0.3);
  box-sizing: border-box;
}

.submit-btn:active {
  opacity: 0.9;
}
</style>
