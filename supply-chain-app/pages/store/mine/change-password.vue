<template>
  <view class="page">
    <view class="card">
      <view class="field">
        <text class="field-label">旧密码</text>
        <input class="field-input" :class="{ 'field-invalid': errors.oldPassword }" type="password" v-model="formData.oldPassword" placeholder="请输入旧密码" maxlength="32" />
        <text v-if="errors.oldPassword" class="field-error">{{ errors.oldPassword }}</text>
      </view>
      <view class="field">
        <text class="field-label">新密码</text>
        <input class="field-input" :class="{ 'field-invalid': errors.newPassword }" type="password" v-model="formData.newPassword" placeholder="请输入新密码（8-32 位，含字母和数字）" maxlength="32" />
        <text v-if="errors.newPassword" class="field-error">{{ errors.newPassword }}</text>
      </view>
      <view class="field">
        <text class="field-label">确认新密码</text>
        <input class="field-input" :class="{ 'field-invalid': errors.confirmPassword }" type="password" v-model="formData.confirmPassword" placeholder="请再次输入新密码" maxlength="32" />
        <text v-if="errors.confirmPassword" class="field-error">{{ errors.confirmPassword }}</text>
      </view>
    </view>

    <view class="tips">
      <view class="tips-dot"></view>
      <text class="tips-text">密码须为 8-32 位，且包含字母和数字</text>
    </view>

    <button class="btn-primary" :loading="submitting" @tap="handleSubmit">
      <text class="btn-text">确认修改</text>
    </button>
  </view>
</template>

<script setup>
import { ref, computed } from 'vue'
import { changePassword } from '../../../utils/store-api'

const submitting = ref(false)

const formData = ref({
  oldPassword: '',
  newPassword: '',
  confirmPassword: ''
})

const validationAttempted = ref(false)
const errors = computed(() => validationAttempted.value ? {
  oldPassword: formData.value.oldPassword ? '' : '请输入旧密码',
  newPassword: /^(?=.*[A-Za-z])(?=.*\d).{8,32}$/.test(formData.value.newPassword) ? '' : '新密码需 8-32 位且含字母和数字',
  confirmPassword: !formData.value.confirmPassword ? '请确认新密码'
    : formData.value.newPassword !== formData.value.confirmPassword ? '两次输入的密码不一致' : ''
} : {})

function validateForm() {
  validationAttempted.value = true
  return !Object.values(errors.value).some(Boolean)
}

async function handleSubmit() {
  if (submitting.value || !validateForm()) return
  try {
    submitting.value = true
    // 明文密码依赖 HTTPS 传输，由后端使用 BCrypt 加盐校验
    await changePassword({
      oldPassword: formData.value.oldPassword,
      newPassword: formData.value.newPassword,
      confirmPassword: formData.value.confirmPassword
    })
    uni.showToast({ title: '密码修改成功', icon: 'success', duration: 1500 })
    setTimeout(() => {
      // 没有上一页时（如首次改密）直接进首页，避免退出后停在空白页
      if (getCurrentPages().length > 1) {
        uni.navigateBack()
      } else {
        uni.reLaunch({ url: '/pages/store/index/index' })
      }
    }, 1500)
  } catch (e) {
    console.error('修改密码失败', e)
    // request 层已弹后端 msg，这里只兜本地异常
    if (!e || !e.code) uni.showToast({ title: e.message || '修改失败，请重试', icon: 'none' })
  } finally {
    submitting.value = false
  }
}
</script>

<style scoped>
.field-error { display: block; color: #c0392b; font-size: 24rpx; padding-top: 10rpx; }
.field-invalid { background: #fff1f0; box-shadow: inset 0 -2rpx #c0392b; }
.page {
  min-height: 100vh;
  background: #f5f6f8;
  padding: 24rpx 24rpx calc(40rpx + env(safe-area-inset-bottom));
  box-sizing: border-box;
}

.card {
  background: #ffffff;
  border-radius: 24rpx;
  padding: 0 28rpx;
  box-shadow: 0 4rpx 16rpx rgba(17, 24, 39, 0.05);
}

.field {
  padding: 28rpx 0;
}

.field + .field {
  border-top: 1rpx solid #f3f5f9;
}

.field-label {
  display: block;
  font-size: 24rpx;
  color: #8a94a6;
  margin-bottom: 14rpx;
}

.field-input {
  height: 60rpx;
  font-size: 28rpx;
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
  color: #9aa3b2;
  line-height: 1.7;
}

.btn-primary {
  margin: 48rpx 0 0;
  width: 100%;
  height: 96rpx;
  display: flex;
  align-items: center;
  justify-content: center;
  background: linear-gradient(135deg, #4f6ef7, #3b5bdb);
  border-radius: 999rpx;
  border: none;
  box-shadow: 0 8rpx 20rpx rgba(59, 91, 219, 0.28);
}

.btn-primary::after {
  border: none;
}

.btn-primary:active {
  background: linear-gradient(135deg, #3b5bdb, #3450c4);
}

.btn-text {
  font-size: 30rpx;
  font-weight: 600;
  color: #ffffff;
}
</style>
