<template>
  <div v-if="docId" class="risk-panel">
    <div class="risk-head">
      <el-icon class="risk-icon"><Warning /></el-icon>
      <span class="risk-title">审批风险核对</span>
      <AiDraftBadge v-if="hasSummary" :code="RISK_TASK" />
      <span v-if="metaLine" class="risk-state">{{ metaLine }}</span>
      <el-button v-if="canSummarize" class="risk-action" size="small" :loading="summarizing" @click="summarize">
        {{ risk?.aiSummary ? '重新生成摘要' : '补充模型摘要' }}
      </el-button>
      <el-button class="risk-action" size="small" text bg :loading="checking" @click="reload">重新核对</el-button>
    </div>

    <p v-if="checking" class="risk-hint">正在按同店同商品的历史与库存核对</p>
    <p v-else-if="!risk" class="risk-hint">这次没核对上，点「重新核对」再试一次</p>

    <template v-else>
      <ul class="signal-list">
        <li v-for="signal in signals" :key="signal.code" class="signal" :class="`is-${stateOf(signal).toLowerCase()}`">
          <el-icon class="signal-mark">
            <WarningFilled v-if="stateOf(signal) === 'HIT'" />
            <CircleCheck v-else-if="stateOf(signal) === 'INFO'" />
            <Minus v-else />
          </el-icon>
          <span class="signal-label">{{ signal.label || signal.code }}</span>
          <span class="signal-detail">{{ signal.detail }}</span>
        </li>
      </ul>

      <div v-if="hasSummary" class="summary-block">
        <span class="summary-label">模型摘要</span>
        <p class="summary-body">{{ risk.aiSummary }}</p>
      </div>
      <p v-else-if="summarizing" class="risk-hint">正在起草摘要，通常需要十几秒，这期间可以先看上面的核对结果</p>
      <p v-else-if="summaryFailed" class="risk-hint">摘要这次没拿到，上面的核对结果不受影响</p>
      <p v-else-if="risk.aiReason && risk.aiReason !== 'NONE'" class="risk-hint">{{ risk.aiMessage || '这一轮没有产出摘要' }}</p>

      <el-table v-if="showFocus" :data="risk.focusItems" size="small" class="focus-table">
        <el-table-column label="商品" min-width="150">
          <template #default="{ row }">
            <span class="focus-name">{{ row.productName || row.productCode }}</span>
            <span v-if="row.productName && row.productCode" class="focus-code">{{ row.productCode }}</span>
          </template>
        </el-table-column>
        <el-table-column label="本次" width="80" align="right">
          <template #default="{ row }">{{ formatQty(row.quantity) }}</template>
        </el-table-column>
        <el-table-column label="历史单次均值" width="120" align="right">
          <template #default="{ row }">{{ formatQty(row.historyQty) }}</template>
        </el-table-column>
        <el-table-column label="倍数" width="80" align="right">
          <template #default="{ row }">{{ row.multiple == null ? '-' : `${formatQty(row.multiple)}×` }}</template>
        </el-table-column>
        <el-table-column label="可撑" width="80" align="right">
          <template #default="{ row }">{{ row.coverageDays == null ? '-' : `${row.coverageDays} 天` }}</template>
        </el-table-column>
        <el-table-column label="说明" min-width="160" prop="note" />
      </el-table>

      <p class="risk-foot">以上是数量、在途与库存的核对结果，是否通过仍由审核人判断</p>
    </template>
  </div>
</template>

<script setup lang="ts">
/**
 * 审批风险面板：规则信号是主体，AI 只多给一句摘要。
 * 关闸、没有可用模型、摘要没通过复核，都只影响那一句，四条核对结论照样摊在审核人面前。
 */
import { computed, watch } from 'vue'
import { CircleCheck, Minus, Warning, WarningFilled } from '@element-plus/icons-vue'
import AiDraftBadge from '@/components/AiDraftBadge.vue'
import { useAiEntrances } from '@/utils/useAiEntrances'
import { useAiApprovalRisk } from '@/utils/useAiApprovalRisk'
import { useUserStore } from '@/store/user'
import { formatQty } from '@/utils/format'
import type { ApprovalRiskSignal } from '@/types'

/** 与后端 AiTaskType.APPROVAL_RISK 的 code 一致 */
const RISK_TASK = 'approval_risk'

/** 追加摘要会消耗模型额度并落一条调用记录，与后端 riskSummary 里的条件校验用同一个动作码 */
const SUMMARIZE_CODE: Record<string, string> = {
  purchase_request: 'purchaseRequest:audit',
  purchase_order: 'purchaseOrder:edit',
}

const props = defineProps<{
  /** purchase_request / purchase_order，与后端 biz_type 同一取值 */
  docType: string
  docId?: number | null
}>()

const { visible } = useAiEntrances()
const userStore = useUserStore()
const { risk, checking, summarizing, summaryFailed, load, summarize, reset } = useAiApprovalRisk()

watch(
  () => [props.docType, props.docId] as const,
  ([docType, docId]) => {
    if (!docId) {
      reset()
      return
    }
    load(docType, docId)
  },
  { immediate: true }
)

const signals = computed(() => risk.value?.signals || [])
const hasSummary = computed(() => !!risk.value?.aiSummary && visible(RISK_TASK))
/** 摘要要一次真实模型调用：环节可用、已拿到规则结论、且角色有那次校验要求的动作码，才给这个按钮 */
const canSummarize = computed(() => visible(RISK_TASK) && !!risk.value && !checking.value
  && userStore.hasPermission(SUMMARIZE_CODE[props.docType] ?? ''))
const showFocus = computed(() => {
  const items = risk.value?.focusItems || []
  return items.some((item) => item.historyQty != null || item.coverageDays != null)
})

const metaLine = computed(() => {
  if (!risk.value) return ''
  const bits = [
    risk.value.itemCount ? `${risk.value.itemCount} 项` : '',
    risk.value.historyDays ? `历史窗口 ${risk.value.historyDays} 天` : '',
    hasSummary.value ? risk.value.model : '',
  ]
  return bits.filter(Boolean).join(' · ')
})

/** 后端没给 state 时按 hit 兜底，不让一行因为缺字段变成无色 */
function stateOf(signal: ApprovalRiskSignal): string {
  return signal.state || (signal.hit ? 'HIT' : 'INFO')
}

function reload() {
  if (props.docId) load(props.docType, props.docId)
}
</script>

<style scoped>
.risk-panel {
  border: 1px solid #e0e4ef;
  border-radius: 8px;
  background: #fbfcff;
  padding: 10px 14px;
  margin-bottom: 16px;
}

.risk-head {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.risk-icon {
  color: #b54708;
}

.risk-title {
  font-size: 13px;
  font-weight: 600;
  color: #1b2233;
}

.risk-state {
  font-size: 12px;
  color: #5c6679;
}

.risk-action {
  margin-left: auto;
}

.risk-action + .risk-action {
  margin-left: 0;
}

.risk-hint {
  margin: 8px 0 0;
  font-size: 12px;
  color: #5c6679;
}

.signal-list {
  margin: 8px 0 0;
  padding: 0;
  list-style: none;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.signal {
  display: flex;
  align-items: baseline;
  gap: 6px;
  font-size: 13px;
  line-height: 1.6;
}

.signal-mark {
  transform: translateY(1px);
}

.signal-label {
  flex: none;
  font-weight: 600;
  color: #1b2233;
}

.signal-detail {
  color: #5c6679;
}

.is-hit .signal-mark,
.is-hit .signal-label {
  color: #b54708;
}

.is-na .signal-mark,
.is-na .signal-label {
  color: #8a94a6;
}

.is-na .signal-label {
  font-weight: 500;
}

.summary-block {
  margin-top: 10px;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.summary-label {
  font-size: 12px;
  color: #8a94a6;
}

.summary-body {
  margin: 0;
  font-size: 13px;
  line-height: 1.7;
  color: #1b2233;
  white-space: pre-wrap;
  background: #ffffff;
  border: 1px solid #d9defa;
  border-radius: 6px;
  padding: 8px 10px;
}

.focus-table {
  margin-top: 10px;
}

.focus-name {
  font-size: 13px;
  color: #1b2233;
}

.focus-code {
  margin-left: 6px;
  font-size: 12px;
  color: #8a94a6;
}

.risk-foot {
  margin: 10px 0 0;
  font-size: 12px;
  color: #8a94a6;
}
</style>
