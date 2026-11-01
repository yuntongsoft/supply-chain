<template>
  <section class="content-card" :class="{ 'is-flush': flush }">
    <header v-if="title || description || $slots.extra" class="card-head">
      <div class="card-head-main">
        <h3 v-if="title" class="card-title">{{ title }}</h3>
        <p v-if="description" class="card-desc">{{ description }}</p>
      </div>
      <div v-if="$slots.extra" class="card-head-extra">
        <slot name="extra" />
      </div>
    </header>
    <slot />
  </section>
</template>

<script setup lang="ts">
withDefaults(
  defineProps<{
    /** 卡片标题，可选；不传则保持纯容器形态 */
    title?: string
    /** 标题下方的辅助说明 */
    description?: string
    /** 贴边模式：去掉内边距，用于表格类内容 */
    flush?: boolean
  }>(),
  {
    title: '',
    description: '',
    flush: false
  }
)
</script>

<style scoped>
.content-card {
  background: #fff;
  border: 1px solid #e4e7ee;
  border-radius: 12px;
  padding: 20px;
  /* 对齐 Vben 卡片：1px 描边 + 一层极淡投影，让白卡从灰底上"立"起来 */
  box-shadow: 0 1px 3px rgba(16, 24, 40, 0.06), 0 1px 2px -1px rgba(16, 24, 40, 0.05);
  transition: box-shadow 0.2s ease;
}

.content-card.is-flush {
  padding: 0;
  overflow: hidden;
}

.card-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 16px;
}

.content-card.is-flush .card-head {
  padding: 18px 20px 0;
}

.card-title {
  margin: 0;
  font-size: 16px;
  font-weight: 600;
  color: #1b2233;
  line-height: 1.4;
}

.card-desc {
  margin: 4px 0 0;
  font-size: 12px;
  color: #8a94a6;
  line-height: 1.5;
}

.card-head-extra {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
}
</style>
