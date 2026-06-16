<template>
  <div class="page-header">
    <div class="header-decoration">
      <span class="decoration-bar"></span>
      <h2>{{ title }}</h2>
    </div>
    <p v-if="description" class="header-desc">{{ description }}</p>
    <!-- 右侧插槽，用于操作按钮 -->
    <div v-if="$slots.extra" class="header-extra">
      <slot name="extra" />
    </div>
  </div>
</template>

<script setup lang="ts">
defineProps<{
  title: string
  description?: string
}>()
</script>

<style scoped>
.page-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 20px;
}
.header-decoration {
  display: flex;
  align-items: center;
  gap: 12px;
}
.decoration-bar {
  width: 4px;
  height: 24px;
  background: linear-gradient(180deg, #1a365d, #2b6cb0);
  border-radius: 2px;
  flex-shrink: 0;
}
h2 {
  font-size: 18px;
  font-weight: 600;
  color: #1f2937;
  margin: 0;
}
.header-desc {
  color: #6b7280;
  font-size: 13px;
  margin: 0 0 0 16px;
}
.header-extra {
  display: flex;
  align-items: center;
  gap: 8px;
}
</style>
