<template>
  <div class="login-container">
    <div class="login-left">
      <div class="brand-content animate-in">
        <div class="brand-logo">
          <span class="brand-icon">SCM</span>
        </div>
        <h1 class="brand-title">供应链协同采购平台</h1>
        <p class="brand-subtitle">一站式供应链数字化管理解决方案</p>
        <div class="features">
          <div class="feature-item">
            <el-icon size="28" color="#63b3ed"><List /></el-icon>
            <div class="feature-text">
              <span class="feature-highlight">智能要货管理</span>
              <span class="feature-desc">高效协同，精准把控</span>
            </div>
          </div>
          <div class="feature-item">
            <el-icon size="28" color="#63b3ed"><Search /></el-icon>
            <div class="feature-text">
              <span class="feature-highlight">在线询价比价</span>
              <span class="feature-desc">透明采购，智能择优</span>
            </div>
          </div>
          <div class="feature-item">
            <el-icon size="28" color="#63b3ed"><DataLine /></el-icon>
            <div class="feature-text">
              <span class="feature-highlight">数据驱动决策</span>
              <span class="feature-desc">降本增效，全程可溯</span>
            </div>
          </div>
        </div>
      </div>
    </div>
    <div class="login-right">
      <div class="login-form-wrapper animate-slide-up">
        <h2 class="login-title">账号登录</h2>
        <p class="login-desc">欢迎使用供应链协同采购平台</p>
        
        <el-form
          ref="formRef"
          :model="loginForm"
          :rules="loginRules"
          class="login-form"
          @keyup.enter="handleLogin"
        >
          <el-form-item prop="username">
            <el-input
              v-model="loginForm.username"
              placeholder="请输入用户名"
              size="large"
              :prefix-icon="User"
            />
          </el-form-item>
          <el-form-item prop="password">
            <el-input
              v-model="loginForm.password"
              type="password"
              placeholder="请输入密码"
              size="large"
              show-password
              :prefix-icon="Lock"
            />
          </el-form-item>
          <div class="login-options">
            <el-checkbox v-model="rememberMe">记住我</el-checkbox>
          </div>
          <el-form-item>
            <el-button
              type="primary"
              size="large"
              class="login-btn"
              :loading="loading"
              @click="handleLogin"
            >
              登 录
            </el-button>
          </el-form-item>
        </el-form>
<!--        <div class="login-tips">-->
<!--          <span>演示账号: admin / admin123</span>-->
<!--        </div>-->
      </div>
      
      <div class="login-footer">
        © 2024 Supply Chain Management System. All Rights Reserved.
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { User, Lock, List, Search, DataLine } from '@element-plus/icons-vue'
import { useUserStore } from '@/store/user'
import { useDictStore } from '@/store/dict'
import { ElMessage } from 'element-plus'
import type { FormInstance, FormRules } from 'element-plus'
import { md5 } from '@/utils/crypto'

const router = useRouter()
const userStore = useUserStore()
const dictStore = useDictStore()
const formRef = ref<FormInstance>()
const loading = ref(false)
const rememberMe = ref(false)

const loginForm = reactive({
  username: '',
  password: '',
})

const loginRules: FormRules = {
  username: [{ required: true, message: '请输入用户名', trigger: 'blur' }],
  password: [{ required: true, message: '请输入密码', trigger: 'blur' }],
}

const STORAGE_KEY = 'scm_login_info'

// 从localStorage加载保存的登录信息
const loadRememberedInfo = () => {
  try {
    const stored = localStorage.getItem(STORAGE_KEY)
    if (stored) {
      const info = JSON.parse(stored)
      if (info.remember && info.username) {
        loginForm.username = info.username
        loginForm.password = info.password || ''
        rememberMe.value = true
      }
    }
  } catch (e) {
    console.error('加载保存的登录信息失败', e)
  }
}

// 保存登录信息到localStorage
const saveRememberedInfo = () => {
  try {
    if (rememberMe.value) {
      localStorage.setItem(STORAGE_KEY, JSON.stringify({
        remember: true,
        username: loginForm.username,
        password: loginForm.password,
        savedAt: new Date().toISOString()
      }))
    } else {
      localStorage.removeItem(STORAGE_KEY)
    }
  } catch (e) {
    console.error('保存登录信息失败', e)
  }
}

const handleLogin = async () => {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return

  loading.value = true
  try {
    // 对密码进行MD5加密后传输，避免明文传输
    const encryptedPassword = md5(loginForm.password)
    await userStore.login({
      username: loginForm.username,
      password: encryptedPassword,
    })
    ElMessage.success('登录成功')
    
    // 保存记住我信息
    saveRememberedInfo()
    
    // 加载字典数据
    try {
      await dictStore.loadAllDict()
    } catch (error) {
      console.error('[登录] 字典加载失败，但不影响登录', error)
      // 字典加载失败不影响登录流程
    }
    
    router.push('/dashboard')
  } catch (error: any) {
    ElMessage.error(error?.message || '登录失败，请检查用户名和密码')
  } finally {
    loading.value = false
  }
}

// 页面初始化时，恢复登录状态
onMounted(() => {
  loadRememberedInfo()
  userStore.restoreLogin()
})
</script>

<style scoped lang="scss">
.login-container {
  display: flex;
  height: 100vh;
  width: 100vw;
  overflow: hidden;
  background: #f0f2f5;
}

.login-left {
  width: 45%;
  background: linear-gradient(135deg, #1a365d 0%, #2c5282 100%);
  display: flex;
  align-items: center;
  justify-content: center;
  color: #fff;
  padding: 40px;
  position: relative;
  
  &::before {
    content: '';
    position: absolute;
    top: 0;
    left: 0;
    right: 0;
    bottom: 0;
    background: url('/agent-py/static/source/images/placeholder.svg?text=Supply%20Chain%20Background') no-repeat center center;
    background-size: cover;
    opacity: 0.1;
  }
}

.brand-content {
  max-width: 500px;
  position: relative;
  z-index: 1;
}

.brand-logo {
  width: 80px;
  height: 80px;
  background: #fff;
  border-radius: 20px;
  display: flex;
  align-items: center;
  justify-content: center;
  margin-bottom: 24px;
  box-shadow: 0 10px 25px rgba(0,0,0,0.2);
}

.brand-icon {
  font-size: 28px;
  font-weight: 800;
  color: #1a365d;
}

.brand-title {
  font-size: 36px;
  font-weight: 700;
  margin-bottom: 16px;
  letter-spacing: 1px;
}

.brand-subtitle {
  font-size: 18px;
  color: #a0aec0;
  margin-bottom: 48px;
}

.features {
  .feature-item {
    display: flex;
    align-items: center;
    gap: 16px;
    margin-bottom: 28px;
  }
  .feature-text {
    display: flex;
    flex-direction: column;
    gap: 4px;
  }
  .feature-highlight {
    font-size: 16px;
    font-weight: 600;
    color: #e2e8f0;
  }
  .feature-desc {
    font-size: 13px;
    color: #a0aec0;
  }
}

.login-right {
  width: 55%;
  background: #fff;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 40px;
  position: relative;
}

.login-form-wrapper {
  width: 100%;
  max-width: 420px;
}

.login-title {
  font-size: 28px;
  font-weight: 700;
  color: #1a365d;
  margin-bottom: 8px;
}

.login-desc {
  font-size: 14px;
  color: #718096;
  margin-bottom: 40px;
}

.login-form {
  :deep(.el-input__wrapper) {
    background-color: #f7fafc;
    box-shadow: none;
    border: 1px solid #e2e8f0;
    padding: 8px 16px;
    
    &.is-focus {
      border-color: #1a365d;
      background-color: #fff;
    }
  }
}

.login-options {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 24px;
}

.login-btn {
  width: 100%;
  height: 48px;
  font-size: 16px;
  font-weight: 600;
  background: #1a365d;
  border: none;
  border-radius: 8px;
  
  &:hover {
    background: #2c5282;
  }
}

.login-tips {
  margin-top: 24px;
  padding: 12px;
  background: #ebf8ff;
  border-radius: 6px;
  color: #2b6cb0;
  font-size: 13px;
  text-align: center;
}

.login-footer {
  position: absolute;
  bottom: 24px;
  font-size: 12px;
  color: #a0aec0;
}

// 动画
.animate-in {
  animation: fadeIn 0.8s ease-out;
}

.animate-slide-up {
  animation: slideUp 0.6s ease-out;
}

@keyframes fadeIn {
  from { opacity: 0; }
  to { opacity: 1; }
}

@keyframes slideUp {
  from { opacity: 0; transform: translateY(20px); }
  to { opacity: 1; transform: translateY(0); }
}

@media (max-width: 900px) {
  .login-left {
    display: none;
  }
  .login-right {
    width: 100%;
  }
}
</style>
