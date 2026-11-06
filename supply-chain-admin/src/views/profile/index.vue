<template>
  <div class="profile-container">
    <PageHeader title="个人中心" />

    <el-row :gutter="20">
      <!-- 左侧：个人信息卡片 -->
      <el-col :span="8">
        <el-card class="profile-card">
          <template #header>
            <div class="card-header">
              <span>个人信息</span>
            </div>
          </template>
          <div class="profile-content">
            <el-skeleton v-if="infoLoading" :rows="6" animated />
            <template v-else>
            <div class="avatar-wrapper">
              <el-avatar :size="100" icon="UserFilled" style="background: #006be6" />
              <h3 class="username">{{ userStore.username || '管理员' }}</h3>
              <el-tag :type="getRoleType()" size="small">
                {{ getRoleName(userStore.userInfo?.role) }}
              </el-tag>
            </div>
            <el-divider />
            <div class="info-list">
              <div class="info-item">
                <span class="label">账号：</span>
                <span class="value">{{ userStore.userInfo?.username || '-' }}</span>
              </div>
              <div class="info-item">
                <span class="label">姓名：</span>
                <span class="value">{{ userStore.userInfo?.realName || '-' }}</span>
              </div>
              <div class="info-item">
                <span class="label">手机号：</span>
                <span class="value">{{ userStore.userInfo?.phone || '-' }}</span>
              </div>
              <div class="info-item">
                <span class="label">邮箱：</span>
                <span class="value">{{ userStore.userInfo?.email || '-' }}</span>
              </div>
              <div class="info-item">
                <span class="label">角色：</span>
                <span class="value">{{ getRoleName(userStore.userInfo?.role) }}</span>
              </div>
            </div>
            </template>
          </div>
        </el-card>
      </el-col>

      <!-- 右侧：修改密码 -->
      <el-col :span="16">
        <el-card class="password-card">
          <template #header>
            <div class="card-header">
              <span>修改密码</span>
            </div>
          </template>
          <el-form
            ref="passwordFormRef"
            :model="passwordForm"
            :rules="passwordRules"
            label-width="100px"
            class="password-form"
          >
            <el-form-item label="原密码" prop="oldPassword">
              <el-input
                v-model="passwordForm.oldPassword"
                type="password"
                placeholder="请输入原密码"
                show-password
              />
            </el-form-item>
            <el-form-item label="新密码" prop="newPassword">
              <el-input
                v-model="passwordForm.newPassword"
                type="password"
                placeholder="请输入新密码（8-32位，含字母和数字）"
                show-password
              />
            </el-form-item>
            <el-form-item label="确认密码" prop="confirmPassword">
              <el-input
                v-model="passwordForm.confirmPassword"
                type="password"
                placeholder="请再次输入新密码"
                show-password
              />
            </el-form-item>
            <el-form-item>
              <el-button type="primary" :loading="loading" @click="handleChangePassword">
                确认修改
              </el-button>
              <el-button @click="resetPasswordForm">重置</el-button>
            </el-form-item>

            <!-- 账户安全提示 -->
            <el-alert
              title="安全提示"
              type="info"
              :closable="false"
              show-icon
              style="margin-top: 20px"
            >
              <template #default>
                <ul class="tips-list">
                  <li>建议定期修改密码，提高账户安全性</li>
                  <li>密码长度为8-32位，且需同时包含字母和数字</li>
                  <li>请勿使用过于简单的密码（如123456、password等）</li>
                </ul>
              </template>
            </el-alert>
          </el-form>
        </el-card>
      </el-col>
    </el-row>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, onMounted } from 'vue'
import { ElMessage } from 'element-plus'
import type { FormInstance, FormItemRule, FormRules } from 'element-plus'
import PageHeader from '@/components/PageHeader.vue'
import { useUserStore } from '@/store/user'
import type { UserInfo } from '@/store/user'
import { authApi } from '@/api'

const userStore = useUserStore()
const passwordFormRef = ref<FormInstance>()
const loading = ref(false)
const infoLoading = ref(false)

// 页面挂载时获取最新用户信息
onMounted(async () => {
  infoLoading.value = true
  try {
    const userInfo = await authApi.getUserInfo() as UserInfo
    userStore.setUserInfo(userInfo)
  } catch {
    // 错误提示由 request 拦截器统一弹出，页面不再重复 toast
  } finally {
    infoLoading.value = false
  }
})

// 密码表单
const passwordForm = reactive({
  oldPassword: '',
  newPassword: '',
  confirmPassword: ''
})

// 密码验证规则
const validateConfirmPassword = (_rule: FormItemRule, value: string, callback: (error?: string | Error) => void) => {
  if (value === '') {
    callback(new Error('请再次输入新密码'))
  } else if (value !== passwordForm.newPassword) {
    callback(new Error('两次输入的密码不一致'))
  } else {
    callback()
  }
}

const passwordRules: FormRules = {
  oldPassword: [
    { required: true, message: '请输入原密码', trigger: 'blur' }
  ],
  newPassword: [
    { required: true, message: '请输入新密码', trigger: 'blur' },
    { min: 8, max: 32, message: '密码长度为8-32位', trigger: 'blur' },
    { pattern: /^(?=.*[A-Za-z])(?=.*\d).{8,32}$/, message: '密码需同时包含字母和数字', trigger: 'blur' }
  ],
  confirmPassword: [
    { required: true, message: '请确认新密码', trigger: 'blur' },
    { validator: validateConfirmPassword, trigger: 'blur' }
  ]
}

// 获取角色标签颜色（统一使用 primary 样式）
const getRoleType = () => {
  return 'primary'
}

// 获取角色显示名称（后端已返回中文名称，直接返回）
const getRoleName = (role?: string) => {
  return role || '未分配角色'
}

// 修改密码
const handleChangePassword = async () => {
  if (!passwordFormRef.value) return
  
  await passwordFormRef.value.validate(async (valid) => {
    if (valid) {
      loading.value = true
      try {
        // 明文密码依赖 HTTPS 传输，由后端使用 BCrypt 加盐校验与存储
        await authApi.changePassword({
          oldPassword: passwordForm.oldPassword,
          newPassword: passwordForm.newPassword
        })
        ElMessage.success('密码修改成功，请重新登录')
        // 清空表单
        resetPasswordForm()
        // 延迟退出登录
        setTimeout(() => {
          userStore.logout()
        }, 1500)
      } catch {
        // 错误提示由 request 拦截器统一弹出，页面不再重复 toast
      } finally {
        loading.value = false
      }
    }
  })
}

// 重置密码表单
const resetPasswordForm = () => {
  passwordFormRef.value?.resetFields()
}
</script>

<style scoped lang="scss">
.profile-container {
  padding: 20px;
}

.profile-card,
.password-card,
.security-card {
  height: 100%;
}

.card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-weight: 600;
}

.profile-content {
  .avatar-wrapper {
    text-align: center;
    padding: 20px 0;
    
    .username {
      margin: 15px 0 10px;
      font-size: 16px;
      color: #1b2233;
    }
  }
  
  .info-list {
    .info-item {
      display: flex;
      padding: 10px 0;
      border-bottom: 1px solid #f3f4f6;
      
      &:last-child {
        border-bottom: none;
      }
      
      .label {
        width: 60px;
        color: #8a94a6;
        font-size: 13px;
      }
      
      .value {
        flex: 1;
        color: #1b2233;
        font-size: 13px;
      }
    }
  }
}

.password-form {
  max-width: 500px;
  padding: 20px 0;

  .tips-list {
    margin: 0;
    padding-left: 36px;
    line-height: 1.8;

    li {
      color: #5c6679;
      font-size: 13px;
      margin-bottom: 4px;
    }
  }
}
</style>
