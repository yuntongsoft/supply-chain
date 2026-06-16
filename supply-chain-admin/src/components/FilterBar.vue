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
  padding: 16px;
  background: #f9fafb;
  border-radius: 8px;
  border: 1px solid #f3f4f6;
}
.filter-extra {
  margin-left: auto;
  display: flex;
  gap: 8px;
}
</style>
