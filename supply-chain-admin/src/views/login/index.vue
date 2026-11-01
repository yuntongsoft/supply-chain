<template>
  <div class="login-page">
    <!-- 实景背景蒙层 -->
    <div class="page-veil"></div>

    <!-- 内容壳层：超宽屏下居中，避免左右分栏被拉散 -->
    <div class="login-shell">
    <!-- 左侧品牌区 -->
    <aside class="brand-panel">
      <header class="brand-top">
        <div class="brand-mark">
          <img src="@/assets/logo.svg" alt="Logo" class="brand-mark-img" />
        </div>
        <div class="brand-name">
          <span class="brand-name-main">供应链协同</span>
          <span class="brand-name-sub">采购平台</span>
        </div>
      </header>

      <div class="brand-inner">
      <div class="brand-body">
        <p class="brand-eyebrow">SUPPLY CHAIN OPERATING SYSTEM</p>
        <h1 class="brand-title">采购协同一体<br />让全链路的流转清晰可控</h1>
        <p class="brand-desc">
          要货、询价、采购、配送到收货结算运行在同一条数据链路上，<br />
          门店与总部用一套系统完成从要货到收货的全程协同。
        </p>

        <ul class="brand-points">
          <li>
            <span class="point-icon"><el-icon><DocumentChecked /></el-icon></span>
            <div class="point-text">
              <strong>要货与审核</strong>
              <span>门店在线要货，总部汇总审核</span>
            </div>
          </li>
          <li>
            <span class="point-icon"><el-icon><Search /></el-icon></span>
            <div class="point-text">
              <strong>询价比价</strong>
              <span>多供应商报价，透明比价择优</span>
            </div>
          </li>
          <li>
            <span class="point-icon"><el-icon><Van /></el-icon></span>
            <div class="point-text">
              <strong>采购与直送</strong>
              <span>采购履约跟踪，供应商直送门店</span>
            </div>
          </li>
          <li>
            <span class="point-icon"><el-icon><Box /></el-icon></span>
            <div class="point-text">
              <strong>收货与异常</strong>
              <span>门店确认收货，异常在线处理</span>
            </div>
          </li>
        </ul>
      </div>
      </div>
    </aside>

    <!-- 右侧登录表单 -->
    <main class="form-panel">
      <div class="form-card">
        <div class="form-wrap">
          <div class="form-head">
            <p class="form-eyebrow">WELCOME BACK</p>
            <h2 class="form-title">登录你的工作台</h2>
            <p class="form-sub">使用企业分配的账号继续</p>
          </div>

          <el-form
            ref="formRef"
            :model="loginForm"
            :rules="loginRules"
            class="login-form"
            @keyup.enter="handleLogin"
          >
            <el-form-item prop="username">
              <el-input
                ref="usernameRef"
                v-model="loginForm.username"
                placeholder="请输入用户名"
                size="large"
                autocomplete="username"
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
                autocomplete="current-password"
                :prefix-icon="Lock"
              />
            </el-form-item>

            <div class="login-options">
              <el-checkbox v-model="rememberMe">记住账号</el-checkbox>
            </div>

            <el-button
              type="primary"
              size="large"
              class="login-btn"
              :loading="loading"
              @click="handleLogin"
            >
              {{ loading ? '正在登录' : '登 录' }}
            </el-button>
          </el-form>

          <p class="form-hint">账号由管理员统一分配，如需帮助请联系系统管理员</p>
        </div>
      </div>
    </main>
    </div>

    <footer class="page-foot">© 2026 供应链协同采购平台 · 全链路采购协同系统</footer>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, onMounted, nextTick } from 'vue'
import { useRouter } from 'vue-router'
import { User, Lock, DocumentChecked, Search, Van, Box } from '@element-plus/icons-vue'
import { useUserStore } from '@/store/user'
import { useDictStore } from '@/store/dict'
import { ElMessage } from 'element-plus'
import type { FormInstance, FormRules, InputInstance } from 'element-plus'

const router = useRouter()
const userStore = useUserStore()
const dictStore = useDictStore()
const formRef = ref<FormInstance>()
const usernameRef = ref<InputInstance>()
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
      // 仅记住用户名，禁止在本地存储中保存密码
      localStorage.setItem(STORAGE_KEY, JSON.stringify({
        remember: true,
        username: loginForm.username,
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
    // 明文密码依赖 HTTPS 传输，由后端使用 BCrypt 加盐校验
    await userStore.login({
      username: loginForm.username,
      password: loginForm.password,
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
    // 错误提示由 request 拦截器统一弹出，页面不再重复 toast
  } finally {
    loading.value = false
  }
}

// 页面初始化时，恢复登录状态并聚焦用户名
onMounted(() => {
  loadRememberedInfo()
  userStore.restoreLogin()
  nextTick(() => usernameRef.value?.focus())
})
</script>

<style scoped lang="scss">
// ===== 页面骨架：实景仓储背景 =====
.login-page {
  position: relative;
  display: flex;
  height: 100vh;
  width: 100vw;
  overflow: hidden;
  background: #0b1120 url('/login-bg.jpg') center / cover no-repeat;
}

// 品牌蒙层：左侧压暗保证文字可读，中右侧渐透让全链路沙盘与门店暖光透出
.page-veil {
  position: absolute;
  inset: 0;
  background:
    linear-gradient(100deg, rgba(6, 11, 24, 0.96) 0%, rgba(6, 11, 24, 0.84) 32%, rgba(6, 11, 24, 0.42) 56%, rgba(6, 11, 24, 0.2) 78%),
    linear-gradient(0deg, rgba(6, 11, 24, 0.5) 0%, transparent 44%);
  pointer-events: none;
}

// 内容壳层：主体内容最大宽度，超宽屏下整体居中
.login-shell {
  position: relative;
  z-index: 1;
  display: flex;
  width: 100%;
  max-width: 1560px;
  height: 100%;
  margin: 0 auto;
}

// ===== 左侧品牌区 =====
.brand-panel {
  position: relative;
  width: 50%;
  max-width: 700px;
  min-width: 420px;
  padding: 44px 0 34px;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  color: #fff;
}

// 品牌内容块：左栏内水平居中，与右侧登录卡形成对称留白
.brand-inner {
  flex: 1;
  min-height: 0;
  width: min(440px, 100% - 48px);
  margin: 0 auto;
  display: flex;
  flex-direction: column;
}

.brand-top {
  position: relative;
  z-index: 1;
  align-self: flex-start;
  margin-left: 56px;
  display: flex;
  align-items: center;
  gap: 12px;
}

.brand-mark {
  width: 40px;
  height: 40px;
  display: flex;
  align-items: center;
  justify-content: center;
  filter: drop-shadow(0 6px 18px rgba(45, 70, 200, 0.55));
}

.brand-mark-img {
  width: 40px;
  height: 40px;
  object-fit: contain;
  display: block;
}

.brand-name {
  display: flex;
  align-items: baseline;
  gap: 7px;
}

.brand-name-main {
  font-size: 16px;
  font-weight: 650;
  letter-spacing: 0.4px;
}

.brand-name-sub {
  font-size: 12px;
  color: rgba(255, 255, 255, 0.42);
  letter-spacing: 1px;
}

.brand-body {
  position: relative;
  z-index: 1;
  max-width: 440px;
  margin: auto 0;
  animation: brand-in 0.6s cubic-bezier(0.16, 1, 0.3, 1) 0.1s both;
}

.brand-eyebrow {
  margin: 0 0 18px;
  font-size: 12px;
  font-weight: 600;
  letter-spacing: 2.4px;
  color: rgba(140, 164, 255, 0.9);
}

.brand-title {
  margin: 0;
  font-size: 38px;
  font-weight: 700;
  line-height: 1.32;
  letter-spacing: -0.5px;
  color: #f5f7ff;
  text-shadow: 0 2px 24px rgba(3, 8, 24, 0.45);
}

.brand-desc {
  margin: 18px 0 0;
  font-size: 13px;
  line-height: 1.85;
  color: rgba(226, 232, 245, 0.62);
  text-shadow: 0 1px 12px rgba(3, 8, 24, 0.4);
}

.brand-points {
  list-style: none;
  margin: 36px 0 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 12px;

  li {
    display: flex;
    align-items: center;
    gap: 14px;
  }

  .point-icon {
    width: 40px;
    height: 40px;
    border-radius: 10px;
    display: flex;
    align-items: center;
    justify-content: center;
    background: rgba(255, 255, 255, 0.07);
    border: 1px solid rgba(255, 255, 255, 0.12);
    backdrop-filter: blur(6px);
    color: #66aef0;
    flex-shrink: 0;
    font-size: 16px;
  }

  .point-text {
    display: flex;
    flex-direction: column;
    gap: 2px;

    strong {
      font-size: 13px;
      font-weight: 600;
      color: rgba(240, 244, 255, 0.92);
    }

    span {
      font-size: 12px;
      color: rgba(226, 232, 245, 0.42);
    }
  }
}

// 底部版权：全页居中
.page-foot {
  position: absolute;
  left: 50%;
  bottom: 20px;
  transform: translateX(-50%);
  z-index: 1;
  font-size: 12px;
  color: rgba(255, 255, 255, 0.34);
  letter-spacing: 0.3px;
  white-space: nowrap;
}

// ===== 右侧表单区：场景之上悬浮登录卡 =====
.form-panel {
  flex: 1;
  position: relative;
  z-index: 1;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 40px;
}

.form-card {
  position: relative;
  width: 100%;
  max-width: 420px;
  padding: 44px 40px 38px;
  background: rgba(255, 255, 255, 0.94);
  backdrop-filter: blur(24px) saturate(150%);
  border: 1px solid rgba(255, 255, 255, 0.7);
  border-radius: 24px;
  box-shadow:
    0 32px 80px -24px rgba(2, 6, 18, 0.6),
    0 8px 24px -12px rgba(2, 6, 18, 0.35);
  animation: form-in 0.5s cubic-bezier(0.16, 1, 0.3, 1) both;

  // 顶部品牌渐变线
  &::before {
    content: '';
    position: absolute;
    top: 0;
    left: 50%;
    transform: translateX(-50%);
    width: 56px;
    height: 3px;
    border-radius: 0 0 4px 4px;
    background: linear-gradient(90deg, #1a7fe8 0%, #006be6 100%);
  }
}

.form-wrap {
  width: 100%;
}

@keyframes form-in {
  from {
    opacity: 0;
    transform: translateY(12px);
  }
  to {
    opacity: 1;
    transform: translateY(0);
  }
}

@keyframes brand-in {
  from {
    opacity: 0;
    transform: translateY(10px);
  }
  to {
    opacity: 1;
    transform: translateY(0);
  }
}

// 尊重系统"减少动态效果"设置
@media (prefers-reduced-motion: reduce) {
  .brand-body,
  .form-card {
    animation: none;
  }
}

.form-head {
  margin-bottom: 32px;
}

.form-eyebrow {
  margin: 0 0 12px;
  font-size: 12px;
  font-weight: 700;
  letter-spacing: 2.2px;
  color: #006be6;
}

.form-title {
  margin: 0;
  font-size: 24px;
  font-weight: 700;
  letter-spacing: -0.4px;
  color: #1b2233;
  line-height: 1.25;
}

.form-sub {
  margin: 10px 0 0;
  font-size: 13px;
  color: #5c6679;
}

.login-form {
  :deep(.el-form-item) {
    margin-bottom: 18px;
  }

  :deep(.el-input__wrapper) {
    height: 46px;
    padding: 0 14px;
    border-radius: 10px;
    background: #fff;
    box-shadow: 0 0 0 1px #e4e7ec inset;
    transition: box-shadow 0.16s ease;

    &:hover {
      box-shadow: 0 0 0 1px #c3ccf6 inset;
    }

    &.is-focus {
      box-shadow: 0 0 0 1.5px #006be6 inset, 0 0 0 4px rgba(0, 107, 230, 0.1);
    }
  }

  :deep(.el-input__inner) {
    font-size: 13px;
  }

  :deep(.el-input__prefix) {
    color: #8a94a6;
    transition: color 0.16s ease;
  }

  // 聚焦时前缀图标联动品牌色
  :deep(.el-input__wrapper.is-focus .el-input__prefix) {
    color: #006be6;
  }

  // 浏览器自动填充时保持白底与正常文字色
  :deep(input:-webkit-autofill) {
    -webkit-text-fill-color: #1b2233;
    transition: background-color 9999s ease-out;
  }
}

.login-options {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin: 2px 0 22px;

  :deep(.el-checkbox__label) {
    font-size: 13px;
    color: #5c6679;
    transition: color 0.16s ease;
  }

  :deep(.el-checkbox__inner) {
    border-radius: 4px;
  }

  :deep(.el-checkbox:hover .el-checkbox__label) {
    color: #006be6;
  }
}

.login-btn {
  width: 100%;
  height: 46px;
  border: none;
  border-radius: 10px;
  font-size: 16px;
  font-weight: 600;
  letter-spacing: 3px;
  background: linear-gradient(135deg, #1a7fe8 0%, #006be6 100%);
  box-shadow: 0 8px 20px -6px rgba(0, 107, 230, 0.5);
  transition: all 0.2s cubic-bezier(0.4, 0, 0.2, 1);

  &:hover {
    transform: translateY(-1px);
    box-shadow: 0 12px 26px -8px rgba(0, 107, 230, 0.55);
  }

  &:active {
    transform: translateY(0);
  }

  // 键盘导航时的焦点环
  &:focus-visible {
    outline: 2px solid rgba(0, 107, 230, 0.45);
    outline-offset: 2px;
  }
}

.form-hint {
  margin: 24px 0 0;
  font-size: 12px;
  line-height: 1.7;
  color: #8a94a6;
  text-align: center;
}

// ===== 响应式 =====
@media (max-width: 1200px) {
  .brand-panel {
    padding: 36px 0 30px;
  }

  .brand-top {
    margin-left: 40px;
  }

  .brand-title {
    font-size: 32px;
  }
}

@media (max-width: 960px) {
  .brand-panel {
    display: none;
  }

  .page-veil {
    background:
      linear-gradient(160deg, rgba(6, 11, 24, 0.82) 0%, rgba(6, 11, 24, 0.58) 100%),
      linear-gradient(0deg, rgba(6, 11, 24, 0.5) 0%, transparent 44%);
  }

  .form-panel {
    padding: 24px;
  }

  .form-card {
    padding: 36px 28px 32px;
    border-radius: 20px;
  }
}
</style>
