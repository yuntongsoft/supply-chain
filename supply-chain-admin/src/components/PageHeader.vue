<template>
  <div class="page-header">
    <div class="header-main">
      <h1 class="header-title">{{ title }}</h1>
      <p v-if="description" class="header-desc">{{ description }}</p>
    </div>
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
  align-items: flex-start;
  justify-content: space-between;
  gap: 20px;
  margin-bottom: 20px;
}

.header-main {
  min-width: 0;
}

.header-title {
  font-size: 20px;
  font-weight: 700;
  line-height: 1.3;
  color: #1b2233;
  margin: 0;
  letter-spacing: -0.2px;
}

.header-desc {
  margin: 6px 0 0;
  color: #8a94a6;
  font-size: 13px;
  line-height: 1.5;
}

.header-extra {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-shrink: 0;
  padding-top: 2px;
}
</style>
