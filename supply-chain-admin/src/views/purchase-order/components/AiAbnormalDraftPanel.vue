<template>
  <div v-if="shown" class="ai-draft">
    <div class="ai-head">
      <el-icon class="ai-icon"><MagicStick /></el-icon>
      <span class="ai-title">{{ taskLabel }}</span>
      <AiDraftBadge :code="ABNORMAL_TASK" :has-draft="ready" />
      <span v-if="stateLine" class="ai-state">{{ stateLine }}</span>
      <el-button
        v-permission="'purchaseOrder:abnormal:handle'"
        class="ai-generate"
        size="small"
        :loading="generating"
        @click="emit('generate')"
      >
        {{ draft ? '重新生成' : '生成草稿' }}
      </el-button>
    </div>

    <p v-if="generating" class="ai-hint">正在起草，通常需要十几秒，这期间可以先填下面的表单</p>
    <p v-else-if="!ready" class="ai-hint">{{ idleText }}</p>

    <div v-else class="ai-body">
      <div v-if="categoryLine" class="ai-row">
        <span class="row-label">建议归类</span>
        <span class="row-text">{{ categoryLine }}</span>
        <span v-if="categoryDiffers" class="row-note">处理接口不改异常类型，这一行只供核对</span>
      </div>

      <div v-if="advice" class="ai-row ai-row-block">
        <span class="row-label">处理建议</span>
        <p class="row-body">{{ advice }}</p>
        <div v-if="mode === 'handle'" class="row-actions">
          <el-button v-if="methodValue" size="small" text bg @click="emit('apply-method', methodValue)">
            选为该处理方式
          </el-button>
          <el-button size="small" text bg @click="emit('apply-advice', advice)">填入备注</el-button>
        </div>
      </div>

      <div v-if="replyDraft" class="ai-row ai-row-block">
        <span class="row-label">回复草稿</span>
        <p class="row-body">{{ replyDraft }}</p>
        <div v-if="mode === 'respond'" class="row-actions">
          <el-button size="small" text bg @click="emit('apply-reply', replyDraft)">填入回复</el-button>
        </div>
      </div>

      <p v-if="!advice && !replyDraft && !categoryLine" class="ai-hint">
        这一轮没有给出可用正文，可以再生成一次
      </p>

      <p class="ai-foot">草稿不会自动发出：填入后仍可改，提交表单时才会把这一版记为已采纳</p>
    </div>
  </div>
</template>

<script setup lang="ts">
/**
 * 异常处理草稿面板：把一段模型正文摊成「归类核对 + 处理建议 + 回复草稿」三行，
 * 每行只在自己那一份表单上有按钮——发送仍然走既有的处理与响应接口，这里不产生第二个提交入口。
 */
import { computed } from 'vue'
import { MagicStick } from '@element-plus/icons-vue'
import AiDraftBadge from '@/components/AiDraftBadge.vue'
import { useAiEntrances } from '@/utils/useAiEntrances'
import { useDict } from '@/utils/dict'
import { formatDateTimeMinute } from '@/utils/date'
import type { AiAbnormalDraft } from '../types'

/** 与后端 AiTaskType.ABNORMAL_REPLY 的 code 一致 */
const ABNORMAL_TASK = 'abnormal_reply'

const props = withDefaults(
  defineProps<{
    draft: AiAbnormalDraft | null
    generating: boolean
    ready: boolean
    /** handle=管理员处理弹窗，respond=代供应商响应弹窗；决定哪一行给出填入按钮 */
    mode?: 'handle' | 'respond'
  }>(),
  { mode: 'handle' }
)

const emit = defineEmits<{
  generate: []
  'apply-method': [value: string]
  'apply-advice': [value: string]
  'apply-reply': [value: string]
}>()

const { visible, stateOf } = useAiEntrances()
const { getDictItems } = useDict()

const shown = computed(() => visible(ABNORMAL_TASK))
const taskLabel = computed(() => stateOf(ABNORMAL_TASK)?.label || 'AI 异常处理草稿')

const advice = computed(() => (props.ready ? props.draft?.advice || '' : ''))
const replyDraft = computed(() => (props.ready ? props.draft?.replyDraft || '' : ''))

const categoryDiffers = computed(
  () => !!props.draft?.suggestedCategoryLabel && props.draft.suggestedCategoryLabel !== props.draft.currentCategoryLabel
)

const categoryLine = computed(() => {
  const label = props.ready ? props.draft?.suggestedCategoryLabel : ''
  if (!label) return ''
  return categoryDiffers.value ? `${label}（当前：${props.draft?.currentCategoryLabel || '未标注'}）` : label
})

/** 处理方式下拉来自字典：管理员改名或删项后不能预选一个下拉里不存在的值 */
const methodValue = computed(() => {
  const code = props.draft?.suggestedHandleMethod
  if (code == null) return ''
  const value = String(code)
  return getDictItems('handle_method').some((item) => item.itemValue === value) ? value : ''
})

const stateLine = computed(() => {
  if (!props.ready) return ''
  return [props.draft?.model, props.draft?.generatedTime ? formatDateTimeMinute(props.draft.generatedTime) : '']
    .filter(Boolean)
    .join(' · ')
})

/** 失败原因直接沿用网关给的中文串，界面上不另立一套错误码文案 */
const idleText = computed(() => {
  if (!props.draft) {
    return props.mode === 'handle'
      ? '点「生成草稿」出一份归类核对与处理建议，填好的字段照样可以改'
      : '点「生成草稿」出一段供应商回复，填入后照样可以改'
  }
  return props.draft.aiMessage || '这一轮没有产出草稿，可以再生成一次'
})
</script>

<style scoped>
.ai-draft {
  border: 1px solid #e0e4ef;
  border-radius: 8px;
  background: #f8f9ff;
  padding: 10px 14px;
  margin-bottom: 16px;
}

.ai-head {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.ai-icon {
  color: #6172f3;
}

.ai-title {
  font-size: 13px;
  font-weight: 600;
  color: #1b2233;
}

.ai-state {
  font-size: 12px;
  color: #5c6679;
}

.ai-generate {
  margin-left: auto;
}

.ai-body {
  margin-top: 8px;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.ai-row {
  display: flex;
  align-items: baseline;
  gap: 8px;
  flex-wrap: wrap;
}

.ai-row-block {
  flex-direction: column;
  align-items: flex-start;
  gap: 4px;
}

.row-label {
  font-size: 12px;
  color: #8a94a6;
}

.row-text {
  font-size: 13px;
  font-weight: 600;
  color: #1b2233;
}

.row-note {
  font-size: 12px;
  color: #b54708;
}

.row-body {
  margin: 0;
  font-size: 13px;
  line-height: 1.7;
  color: #1b2233;
  white-space: pre-wrap;
  background: #ffffff;
  border: 1px solid #d9defa;
  border-radius: 6px;
  padding: 8px 10px;
  width: 100%;
  box-sizing: border-box;
}

.row-actions {
  display: flex;
  gap: 6px;
}

.ai-hint {
  margin: 8px 0 0;
  font-size: 12px;
  color: #5c6679;
}

.ai-foot {
  margin: 0;
  font-size: 12px;
  color: #8a94a6;
}
</style>
