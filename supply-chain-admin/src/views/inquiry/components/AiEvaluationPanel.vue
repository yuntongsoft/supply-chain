<template>
  <div v-if="shown" class="ai-evaluation">
    <div class="ai-head">
      <el-icon class="ai-icon"><MagicStick /></el-icon>
      <span class="ai-title">{{ taskLabel }}</span>
      <AiDraftBadge :code="AI_BID_EVALUATION_TASK" :has-draft="!!recommended" :confidence="confidence" />
      <span v-if="stateLine" class="ai-state">{{ stateLine }}</span>
      <div class="ai-actions">
        <el-button
            v-if="rationale"
            size="small"
            text
            bg
            @click="drawerVisible = true"
        >
          查看依据
        </el-button>
        <el-button
            v-if="editable && evaluation?.aiTaskId"
            v-permission="'inquiry:award'"
            size="small"
            text
            bg
            @click="emit('dismiss')"
        >
          不再提示
        </el-button>
        <el-button
            v-if="editable"
            v-permission="'inquiry:award'"
            size="small"
            :loading="generating"
            :disabled="generating || !hasQuotes"
            @click="emit('generate')"
        >
          {{ evaluation ? '重新生成' : '生成建议' }}
        </el-button>
      </div>
    </div>

    <p v-if="!item" class="ai-hint">{{ emptyText }}</p>

    <div v-else class="ai-body">
      <!-- 规则基准排在推荐之前：AI 没开、没模型、超时都只影响下面这一行，本行结论照样能用 -->
      <div v-if="ruleTop" class="ai-rule">
        <span class="rule-label">规则基准</span>
        <span class="rule-name">{{ ruleTop.supplierName }}</span>
        <span v-if="ruleTop.score != null" class="rule-score">{{ formatScore(ruleTop.score) }} 分</span>
        <span v-if="ruleTop.missing?.length" class="rule-missing">
          缺{{ missingLabels }}，权重已归一
        </span>
      </div>

      <template v-if="recommended">
        <div class="ai-recommend">
          <span class="rec-label">AI 推荐</span>
          <span class="rec-name">{{ recommended.supplierName }}</span>
          <span class="rec-rank">{{ rankText }}</span>
          <span v-if="allocationText" class="rec-alloc">{{ allocationText }}</span>
        </div>
        <p v-if="item.allocationNote" class="ai-note">{{ item.allocationNote }}</p>
        <div v-if="editable || awarded" class="ai-foot">
          <el-tag v-if="awarded" type="success" size="small" effect="plain">该供应商已中标</el-tag>
          <el-button
              v-else-if="editable"
              v-permission="'inquiry:award'"
              type="primary"
              size="small"
              @click="item && emit('apply', item)"
          >
            按建议定标
          </el-button>
          <span v-if="editable && strict" class="ai-strict">
            定标按高风险环节处理：逐行确认后才写入，不提供一次采纳全部商品
          </span>
        </div>
      </template>
      <p v-else class="ai-hint">{{ noRecommendText }}</p>
    </div>

    <AiRationaleDrawer
        v-model="drawerVisible"
        :task-label="taskLabel"
        :rationale="rationale"
        :rows="drawerRows"
        :generated-at="generatedAt"
        :model-name="evaluation?.model"
    />
  </div>
</template>

<script setup lang="ts">
/**
 * 评标建议面板：只呈现「规则基准 + 模型推荐位次 + 推荐行的分店分配」，
 * 写库动作全部交回对比弹窗沿用的 quote/select 与门店分配接口，这里不产生第二个提交入口。
 */
import { computed, ref } from 'vue'
import { MagicStick } from '@element-plus/icons-vue'
import AiDraftBadge from '@/components/AiDraftBadge.vue'
import AiRationaleDrawer from '@/components/AiRationaleDrawer.vue'
import { useAiEntrances } from '@/utils/useAiEntrances'
import { formatDateTimeMinute } from '@/utils/date'
import { formatQty } from '@/utils/format'
import { AI_BID_EVALUATION_TASK } from './quoteCompareHelpers'
import type { AiBidEvaluation, AiCandidateScore, AiEvaluationItem } from '../types'

/** 后端 aiReason 在 abstain 时给的是 AiErrorCode 名，界面按「没开」与「挂了」分两类说法 */
const REASON_TEXT: Record<string, string> = {
  NONE: '本轮还没有调用模型',
  AI_DISABLED: 'AI 总开关未开启，仅显示规则得分',
  TASK_DISABLED: '本环节已关闭模型调用，仅显示规则得分',
  NO_MODEL: '没有满足分级与 JSON 输出的模型，仅显示规则得分',
  CREDENTIAL: '模型密钥口令缺失，仅显示规则得分',
  MISSING_INPUT: '本次报价缺少可比对的输入，未调用模型',
  SENSITIVE_BLOCKED: '本次输入含不允许出境的内容，未调用模型',
  BAD_JSON: '模型返回的结构不完整，本轮推荐未采纳',
  TOKEN_LIMIT: '模型返回超长，本轮推荐未采纳',
  NO_RATIONALE: '模型未给出依据，本轮推荐未采纳',
  INBOUND_BLOCKED: '模型回复含敏感内容，本轮推荐未采纳',
  UPSTREAM_TIMEOUT: '模型响应超时，本轮推荐未采纳',
  UPSTREAM_4XX: '模型拒绝本次请求，本轮推荐未采纳',
  UPSTREAM_5XX: '模型服务异常，本轮推荐未采纳'
}

const props = withDefaults(
    defineProps<{
      /** 最近一次建议：打开弹窗时回查，点生成后替换 */
      evaluation: AiBidEvaluation | null
      productId: number | null
      generating: boolean
      /** 当前商品已中标的报价单 ID，用来判断「是否已按建议定标」 */
      awardedQuoteId?: number | null
      /** 询价单已完成或作废时对比页只读，面板随之只读 */
      editable?: boolean
      /** 本次是否已有供应商报出单价：一家都没报时没有可比口径，生成按钮直接禁用 */
      hasQuotes?: boolean
      /** 当前商品的计量单位，只用于分配摘要的文案 */
      unit?: string
    }>(),
    { awardedQuoteId: null, editable: true, hasQuotes: true, unit: '' }
)

const emit = defineEmits<{ generate: []; dismiss: []; apply: [item: AiEvaluationItem] }>()

const { visible, stateOf } = useAiEntrances()
const drawerVisible = ref(false)

/** 只读的询价单没有可生成的动作，也没有上次建议可回看时整块不出现 */
const shown = computed(() => visible(AI_BID_EVALUATION_TASK) && (props.editable || !!props.evaluation))
const taskLabel = computed(() => stateOf(AI_BID_EVALUATION_TASK)?.label || 'AI 评标建议')

/** 风险位取 entrances，与后端登记表同源；拿不到时按高风险处理，宁可多确认一次 */
const strict = computed(() => (stateOf(AI_BID_EVALUATION_TASK)?.riskLevel || props.evaluation?.riskLevel || 'HIGH') === 'HIGH')

const item = computed<AiEvaluationItem | null>(() => {
  const items = props.evaluation?.items || []
  return items.find((row) => row.productId === props.productId) || null
})

const ruleTop = computed<AiCandidateScore | null>(() => item.value?.candidates?.[0] || null)

const recommended = computed<AiCandidateScore | null>(() => {
  const current = item.value
  if (!current?.aiSupplierIndex) {
    return null
  }
  return current.candidates.find((c) => c.supplierIndex === current.aiSupplierIndex) || null
})

const awarded = computed(() =>
    !!recommended.value && props.awardedQuoteId != null && props.awardedQuoteId === recommended.value.quoteId
)

const confidence = computed(() =>
    props.evaluation?.aiReason === 'READY' ? props.evaluation?.confidence ?? null : null
)

const rationale = computed(() =>
    props.evaluation?.aiReason === 'READY' ? props.evaluation?.rationale || '' : ''
)

const generatedAt = computed(() =>
    props.evaluation?.generatedTime ? formatDateTimeMinute(props.evaluation.generatedTime) : ''
)

const allocationText = computed(() => {
  const rows = item.value?.allocations || []
  if (rows.length === 0) {
    return ''
  }
  const total = rows.reduce((sum, row) => sum + (Number(row.quantity) || 0), 0)
  return `分配 ${rows.length} 家门店，共 ${formatQty(total)}${props.unit}`
})

const rankText = computed(() => {
  const hit = recommended.value
  return hit?.rank ? `本地综合得分第 ${hit.rank}` : ''
})

const missingLabels = computed(() =>
  (ruleTop.value?.missing || [])
      .map((code) => dimensionLabel(code))
      .join('、')
)

const stateLine = computed(() => {
  const data = props.evaluation
  if (!data) {
    return ''
  }
  if (data.aiReason && data.aiReason !== 'READY') {
    return data.aiMessage || REASON_TEXT[data.aiReason] || '本次未产出推荐'
  }
  return [data.model, typeof data.confidence === 'number' ? `置信度 ${Math.round(data.confidence * 100)}%` : '']
      .filter(Boolean)
      .join(' · ')
})

const emptyText = computed(() => {
  if (!props.hasQuotes) {
    return '还没有供应商报出单价，没有可比对的报价，等报价提交后再生成'
  }
  if (props.evaluation) {
    return '本商品没有已报价的明细行，未纳入本次建议'
  }
  return props.editable
      ? '点击「生成建议」按本次报价出一份可推翻的推荐位次'
      : '本次询价没有留存的 AI 建议'
})

const noRecommendText = computed(() => props.editable
    ? '本轮没有推荐位次，可直接按规则基准定标，或重新生成一次'
    : '本轮没有推荐位次，按规则基准定标即可')

/** 依据抽屉只给结构化引用：数字来自 draft_values 的引用，文字来自 rationale 列 */
const drawerRows = computed(() => {
  const current = item.value
  if (!current) {
    return []
  }
  return [
    { label: '本商品', value: current.productName || current.productCode || '—' },
    { label: '规则基准', value: ruleTop.value?.supplierName || '—' },
    { label: 'AI 推荐', value: recommended.value?.supplierName || '本轮未推荐' },
    { label: '分店分配', value: allocationText.value || '需手工拆分' }
  ]
})

function dimensionLabel(code: string): string {
  const hit = ruleTop.value?.dimensions?.find((dimension) => dimension.code === code)
  return hit?.label || code
}

function formatScore(score: number): string {
  return score.toFixed(1)
}
</script>

<style scoped>
.ai-evaluation {
  border: 1px solid #e0e4ef;
  border-radius: 8px;
  background: #f8f9ff;
  padding: 10px 14px;
  margin-bottom: 12px;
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

.ai-actions {
  margin-left: auto;
  display: flex;
  align-items: center;
  gap: 6px;
}

.ai-body {
  margin-top: 8px;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.ai-rule,
.ai-recommend {
  display: flex;
  align-items: baseline;
  gap: 10px;
  font-size: 13px;
  flex-wrap: wrap;
}

.rule-label,
.rec-label {
  font-size: 12px;
  color: #8a94a6;
}

.rule-name,
.rec-name {
  font-weight: 600;
  color: #1b2233;
}

.rule-score {
  color: #5c6679;
  font-variant-numeric: tabular-nums;
}

.rule-missing {
  font-size: 12px;
  color: #b54708;
}

.ai-recommend {
  /* 推荐行是这一块唯一需要跳出来的信息，其余保持安静 */
  background: #ffffff;
  border: 1px solid #d9defa;
  border-radius: 6px;
  padding: 8px 10px;
}

.rec-rank,
.rec-alloc {
  font-size: 12px;
  color: #5c6679;
}

.ai-note {
  margin: 0;
  font-size: 12px;
  color: #b54708;
}

.ai-hint {
  margin: 8px 0 0;
  font-size: 12px;
  color: #5c6679;
}

.ai-foot {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.ai-strict {
  font-size: 12px;
  color: #8a94a6;
}
</style>
