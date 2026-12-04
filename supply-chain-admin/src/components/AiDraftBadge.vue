<template>
  <el-tooltip v-if="shown" :content="tip" placement="top">
    <span class="ai-draft-badge">
      <el-icon :size="12"><MagicStick /></el-icon>
      AI{{ confidenceText }}
    </span>
  </el-tooltip>
</template>

<script setup lang="ts">
/**
 * AI 草稿标记：只说明「这一行的值来自 AI 起草、人可改」，不可点击、不触发任何请求。
 * 显隐判定来自 useAiEntrances，页面传错环节标识时开发构建会告警，而不是安静地不显示。
 */
import { computed } from 'vue'
import { MagicStick } from '@element-plus/icons-vue'
import { useAiEntrances } from '@/utils/useAiEntrances'

const props = withDefaults(
  defineProps<{
    /** 后端登记的 task_type 编码 */
    code: string
    hasDraft?: boolean
    /** 0~1 的置信度 */
    confidence?: number | null
    /** 环节名称，缺省用后端清单里的 label */
    label?: string
  }>(),
  { hasDraft: true, confidence: null, label: '' }
)

const { stateOf, badgeVisible } = useAiEntrances()

const shown = computed(() => badgeVisible(props.code, props.hasDraft))
const taskLabel = computed(() => props.label || stateOf(props.code)?.label || 'AI')
const confidenceText = computed(() =>
  typeof props.confidence === 'number' ? ` ${Math.round(props.confidence * 100)}%` : ''
)
const tip = computed(() => `${taskLabel.value}建议由 AI 起草，最终以人工确认为准`)
</script>

<style scoped>
.ai-draft-badge {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  padding: 1px 7px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 600;
  line-height: 1.6;
  color: #6172f3;
  background: #6172f31f;
  vertical-align: middle;
}
</style>
