<template>
  <div class="action-bar">
    <slot />
    <div v-if="$slots.extra" class="action-extra">
      <slot name="extra" />
    </div>
  </div>
</template>

<style scoped>
.action-bar {
  display: flex;
  gap: 12px;
  margin-bottom: 16px;
  align-items: center;
  flex-wrap: wrap;
}
.action-extra {
  margin-left: auto;
  display: flex;
  gap: 8px;
}
</style>
