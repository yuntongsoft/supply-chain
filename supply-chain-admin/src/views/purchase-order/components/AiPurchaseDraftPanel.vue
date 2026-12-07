<template>
  <div v-if="shown" class="ai-draft">
    <div class="ai-head">
      <el-icon class="ai-icon"><MagicStick /></el-icon>
      <span class="ai-title">{{ taskLabel }}</span>
      <AiDraftBadge :code="DRAFT_TASK" :has-draft="ready" :confidence="confidence" />
      <span v-if="stateLine" class="ai-state">{{ stateLine }}</span>
    </div>

    <p v-if="!ready" class="ai-hint">{{ emptyText }}</p>
    <div v-else class="ai-body">
      <p v-if="rationale" class="ai-rationale">{{ rationale }}</p>
      <ul v-if="hints.length" class="ai-hints">
        <li v-for="line in hints" :key="line">{{ line }}</li>
      </ul>
      <p v-else class="ai-hint">各行数量与门店分配都和本单一致，无需调整</p>
      <p class="ai-foot">改数量要去门店分配，本弹窗只保存到货日、备注与单价。</p>
    </div>
  </div>
</template>

<script setup lang="ts">
/**
 * 采购单草稿面板：串联想到的建议在这里落地成「哪几行的数量对不上」。
 * 只呈现，不写库——采纳动作在预编辑弹窗的保存按钮上，改门店数量的门在门店分配。
 */
import { computed } from 'vue'
import { MagicStick } from '@element-plus/icons-vue'
import AiDraftBadge from '@/components/AiDraftBadge.vue'
import { useAiEntrances } from '@/utils/useAiEntrances'
import { formatDateTimeMinute } from '@/utils/date'
import { formatQty } from '@/utils/format'
import type { AiPurchaseDraft } from '../types'

/** 与后端 AiTaskType.PURCHASE_ORDER_DRAFT 的 code 一致 */
const DRAFT_TASK = 'purchase_order_draft'

const props = defineProps<{ draft: AiPurchaseDraft | null }>()

const { visible, stateOf } = useAiEntrances()

const ready = computed(() => props.draft?.aiReason === 'READY' && props.draft?.aiTaskId != null)
const shown = computed(() => visible(DRAFT_TASK) && !!props.draft)
const taskLabel = computed(() => stateOf(DRAFT_TASK)?.label || 'AI 采购单草稿')

const rationale = computed(() => (ready.value ? props.draft?.rationale || '' : ''))

const confidence = computed(() => (ready.value ? props.draft?.confidence ?? null : null))

const stateLine = computed(() => {
  if (!ready.value) {
    return ''
  }
  return [
    props.draft?.model,
    typeof props.draft?.confidence === 'number' ? `置信度 ${Math.round(props.draft.confidence * 100)}%` : '',
    props.draft?.generatedTime ? formatDateTimeMinute(props.draft.generatedTime) : ''
  ]
    .filter(Boolean)
    .join(' · ')
})

const emptyText = '没有待确认的草稿：建单后自动生成，或已随上一次保存被采纳'

/** 一行一句：整单差异、被改动的门店、模型的说明，都落在同一个商品上，读的人不必来回跳 */
const hints = computed(() => {
  const lines: string[] = []
  for (const row of props.draft?.rows || []) {
    const parts: string[] = []
    if (row.suggestedQuantity != null) {
      parts.push(`整单 ${formatQty(row.currentQuantity)} → 建议 ${formatQty(row.suggestedQuantity)}`)
    }
    const moved = (row.allocations || []).filter((item) => item.suggestedQuantity != null)
    moved.slice(0, 3).forEach((item) => {
      parts.push(`${item.storeName || '门店'} ${formatQty(item.currentQuantity)} → 建议 ${formatQty(item.suggestedQuantity)}`)
    })
    if (moved.length > 3) {
      parts.push(`另有 ${moved.length - 3} 家门店`)
    }
    if (row.remark) {
      parts.push(row.remark)
    }
    if (parts.length) {
      lines.push(`${row.productName || row.productCode || '明细行'}：${parts.join('，')}`)
    }
  }
  return lines
})
</script>

<style scoped>
.ai-draft {
  border: 1px solid #e0e4ef;
  border-radius: 8px;
  background: #f8f9ff;
  padding: 10px 14px;
  margin-bottom: 20px;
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

.ai-body {
  margin-top: 8px;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.ai-rationale {
  margin: 0;
  font-size: 13px;
  color: #1b2233;
}

.ai-hints {
  margin: 0;
  padding-left: 18px;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.ai-hints li {
  font-size: 12px;
  color: #b54708;
}

.ai-hint,
.ai-foot {
  margin: 0;
  font-size: 12px;
  color: #5c6679;
}

.ai-foot {
  color: #8a94a6;
}
</style>
