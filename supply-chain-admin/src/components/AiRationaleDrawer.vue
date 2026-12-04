<template>
  <el-drawer
    :model-value="modelValue"
    :title="`${taskLabel} · AI 依据`"
    size="420px"
    @update:model-value="emit('update:modelValue', $event)"
  >
    <div class="ai-rationale">
      <p v-if="generatedAt" class="meta">生成时间 {{ generatedAt }}{{ modelName ? ` · ${modelName}` : '' }}</p>

      <p v-if="rationale" class="rationale">{{ rationale }}</p>
      <el-empty v-else description="本次没有可读的依据" :image-size="60" />

      <el-descriptions v-if="rows.length" :column="1" border size="small" class="refs">
        <el-descriptions-item v-for="row in rows" :key="row.label" :label="row.label">
          {{ row.value ?? '—' }}
        </el-descriptions-item>
      </el-descriptions>

      <p class="foot">依据仅供核对，采纳请回到业务表单提交</p>
    </div>
  </el-drawer>
</template>

<script setup lang="ts">
/** 抽屉只读：加一个「采纳此建议」就绕开了业务表单的提交接口与采纳回写，等于第二个提交入口 */
withDefaults(
  defineProps<{
    modelValue: boolean
    /** 环节名称，来自后端清单的 label */
    taskLabel?: string
    rationale?: string | null
    /** 结构化引用（建议数量、门店分配等），不是模型自由文本 */
    rows?: Array<{ label: string; value: string | number | null }>
    generatedAt?: string | null
    modelName?: string | null
  }>(),
  { taskLabel: 'AI', rows: () => [] }
)

const emit = defineEmits<{ 'update:modelValue': [boolean] }>()
</script>

<style scoped>
.rationale {
  margin: 0;
  white-space: pre-wrap;
  line-height: 1.7;
  color: #1b2233;
  font-size: 14px;
}

.meta {
  margin: 0 0 10px;
  color: #8a94a6;
  font-size: 12px;
}

.refs {
  margin-top: 16px;
}

.foot {
  margin: 16px 0 0;
  color: #8a94a6;
  font-size: 12px;
}
</style>
