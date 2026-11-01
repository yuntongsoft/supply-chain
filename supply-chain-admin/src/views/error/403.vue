<template>
  <div class="error-page">
    <div class="error-content">
      <div class="error-icon">
        <el-icon :size="120" color="#f04438"><CircleClose /></el-icon>
      </div>
      <h1 class="error-code">403</h1>
      <p class="error-message">抱歉，您没有权限访问此页面</p>
      <p class="error-description">
        如果您认为这是一个错误，请联系系统管理员获取相应权限
      </p>
      <div class="error-actions">
        <el-button type="primary" @click="goHome">
          <el-icon><HomeFilled /></el-icon>
          返回首页
        </el-button>
        <el-button @click="goBack">
          <el-icon><Back /></el-icon>
          返回上一页
        </el-button>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { useRouter } from 'vue-router'
import { CircleClose, HomeFilled, Back } from '@element-plus/icons-vue'

const router = useRouter()

const goHome = () => {
  router.push('/dashboard')
}

const goBack = () => {
  router.back()
}
</script>

<style scoped lang="scss">
.error-page {
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 40px;
  min-height: calc(100vh - 120px); // 减去导航栏和标签页的高度
}

.error-content {
  text-align: center;
  background: white;
  padding: 60px 80px;
  border-radius: 16px;
  box-shadow: 0 20px 60px rgba(0, 0, 0, 0.3);
  animation: slideIn 0.5s ease-out;
}

@keyframes slideIn {
  from {
    opacity: 0;
    transform: translateY(-30px);
  }
  to {
    opacity: 1;
    transform: translateY(0);
  }
}

.error-icon {
  margin-bottom: 20px;
  animation: shake 0.5s ease-in-out infinite alternate;
}

@keyframes shake {
  from {
    transform: rotate(-5deg);
  }
  to {
    transform: rotate(5deg);
  }
}

.error-code {
  font-size: 72px;
  font-weight: bold;
  color: #f04438;
  margin: 20px 0;
  line-height: 1;
}

.error-message {
  font-size: 24px;
  color: #1b2233;
  margin: 20px 0;
  font-weight: 500;
}

.error-description {
  font-size: 13px;
  color: #8a94a6;
  margin: 20px 0 40px;
  line-height: 1.6;
}

.error-actions {
  display: flex;
  gap: 16px;
  justify-content: center;
  
  .el-button {
    min-width: 120px;
    
    .el-icon {
      margin-right: 6px;
    }
  }
}
</style>
