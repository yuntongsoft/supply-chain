<template>
  <div class="kanban-card" :style="{ borderLeftColor: color }">
    <div class="kanban-value" :style="{ color }">{{ value }}</div>
    <div class="kanban-label">{{ label }}</div>
    <div class="kanban-sub" v-if="sub">{{ sub }}</div>
  </div>
</template>

<script setup lang="ts">
defineProps<{
  label: string
  value: string | number
  color?: string
  sub?: string
}>()
</script>

<style scoped>
.kanban-card {
  background: #fff;
  border-radius: 8px;
  padding: 18px;
  border-left: 3px solid transparent;
  box-shadow: 0 1px 3px rgba(0,0,0,0.05);
  transition: all 0.3s ease;
  cursor: default;
}
.kanban-card:hover {
  transform: translateY(-2px);
  box-shadow: 0 4px 12px rgba(0,0,0,0.08);
}
.kanban-value {
  font-size: 26px;
  font-weight: 700;
  margin-bottom: 4px;
  line-height: 1.3;
}
.kanban-label {
  font-size: 14px;
  color: #6b7280;
  font-weight: 500;
}
.kanban-sub {
  font-size: 12px;
  color: #9ca3af;
  margin-top: 4px;
}
</style>
