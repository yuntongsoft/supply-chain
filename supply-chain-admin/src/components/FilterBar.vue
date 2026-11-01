<template>
  <div class="filter-bar">
    <slot />
    <div v-if="$slots.extra" class="filter-extra">
      <slot name="extra" />
    </div>
  </div>
</template>

<style scoped>
.filter-bar {
  display: flex;
  gap: 12px;
  margin-bottom: 16px;
  align-items: center;
  flex-wrap: wrap;
  padding: 14px 16px;
  background: #fff;
  border-radius: 12px;
  border: 1px solid #e4e7ee;
  box-shadow: 0 1px 2px rgba(16, 24, 40, 0.03);
}

.filter-extra {
  margin-left: auto;
  display: flex;
  gap: 8px;
}
</style>
