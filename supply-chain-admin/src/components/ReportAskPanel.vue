<template>
  <div v-if="enabled" class="qa-panel">
    <div class="qa-head">
      <el-icon class="qa-icon"><DataAnalysis /></el-icon>
      <span class="qa-title">报表问答</span>
      <span class="qa-scope">按下面三张报表的口径取数，模型不参与算数</span>
    </div>

    <div class="qa-ask">
      <el-input
        v-model="question"
        :maxlength="200"
        :disabled="asking"
        placeholder="例如：这个月采购金额最高的三家门店"
        clearable
        @keyup.enter="submit"
      />
      <el-button type="primary" :loading="asking" @click="submit">提问</el-button>
    </div>

    <p v-if="asking" class="qa-hint">正在按报表口径取数，通常需要几秒</p>

    <template v-else-if="result">
      <p v-if="result.answer" class="qa-answer">{{ result.answer }}</p>
      <p v-else class="qa-hint">{{ result.aiMessage || '这次没取到数，上面的报表不受影响' }}</p>

      <div v-if="receipt.length" class="qa-receipt">
        <span v-for="bit in receipt" :key="bit" class="receipt-item">{{ bit }}</span>
      </div>

      <el-table v-if="rows.length" :data="rows" size="small" class="qa-table">
        <el-table-column :label="result.dimension || '名称'" min-width="140" prop="label" />
        <el-table-column
          v-for="(column, index) in columns"
          :key="column.code"
          :label="column.name"
          min-width="110"
          align="right"
        >
          <template #default="{ row }">{{ row.cells?.[index]?.text || '—' }}</template>
        </el-table-column>
      </el-table>

      <ul v-if="result.notes?.length" class="qa-notes">
        <li v-for="note in result.notes" :key="note">{{ note }}</li>
      </ul>

      <p v-if="footLine" class="qa-foot">{{ footLine }}</p>
    </template>

    <div v-else class="qa-examples">
      <span class="qa-hint">可以问：</span>
      <button v-for="item in EXAMPLES" :key="item" type="button" class="qa-example" @click="question = item">
        {{ item }}
      </button>
    </div>
  </div>
</template>

<script setup lang="ts">
/**
 * 报表问答面板：答案里的数字来自服务端重新调的那次统计接口，与上方报表同一口径，
 * 所以这里只负责把问题递上去、把结论摊开，不做任何换算，也不给「按答案改数」的入口。
 */
import { computed, ref } from 'vue'
import { DataAnalysis } from '@element-plus/icons-vue'
import { reportApi } from '@/api'
import { useAiEntrances } from '@/utils/useAiEntrances'
import type { ReportQa, ReportQaRow, ReportQaValue } from '@/types'

const TASK = 'report_qa'

const EXAMPLES = [
  '这个月采购金额最高的三家门店',
  '各品类的采购金额占比',
  '中标率最低的供应商',
]

const props = defineProps<{
  /** 页面当前筛选区间：提问没点明时间时按它取数，保证屏幕上的数与答案是同一个区间 */
  startDate?: string
  endDate?: string
}>()

const { visible } = useAiEntrances()

const enabled = computed(() => visible(TASK))
const question = ref('')
const asking = ref(false)
const result = ref<ReportQa | null>(null)
// 改完区间再问会连着发两次，回包只认最后一次
let seq = 0

const rows = computed<ReportQaRow[]>(() => result.value?.rows || [])
const columns = computed<ReportQaValue[]>(() => rows.value[0]?.cells || [])

const receipt = computed(() => {
  const data = result.value
  if (!data?.datasetLabel) return []
  const bits = [data.datasetLabel, data.dimension ? `按${data.dimension}` : '']
  if (data.startDate && data.endDate) bits.push(`${data.startDate} 至 ${data.endDate}`)
  if (data.sortMetricLabel) bits.push(`${data.sortMetricLabel}${data.sortOrderLabel || ''}`)
  if (data.keyword) bits.push(`只看「${data.keyword}」`)
  return bits.filter(Boolean)
})

const footLine = computed(() => {
  const data = result.value
  if (!data?.answer) return ''
  return [data.model, data.rationale].filter(Boolean).join(' · ')
})

async function submit() {
  const text = question.value.trim()
  if (!text || asking.value) return
  const token = ++seq
  asking.value = true
  try {
    const data = (await reportApi.ask({
      question: text,
      startDate: props.startDate || undefined,
      endDate: props.endDate || undefined,
    })) as ReportQa
    if (token === seq) result.value = data
  } catch {
    if (token === seq) result.value = null
  } finally {
    if (token === seq) asking.value = false
  }
}
</script>

<style scoped>
.qa-panel {
  border: 1px solid #e0e4ef;
  border-radius: 8px;
  background: #fbfcff;
  padding: 12px 14px;
  margin-bottom: 18px;
}

.qa-head {
  display: flex;
  align-items: baseline;
  gap: 8px;
  flex-wrap: wrap;
}

.qa-icon {
  color: #6172f3;
  transform: translateY(2px);
}

.qa-title {
  font-size: 13px;
  font-weight: 600;
  color: #1b2233;
}

.qa-scope {
  font-size: 12px;
  color: #8a94a6;
}

.qa-ask {
  display: flex;
  gap: 8px;
  margin-top: 10px;
}

.qa-hint {
  margin: 8px 0 0;
  font-size: 12px;
  color: #5c6679;
}

.qa-answer {
  margin: 12px 0 0;
  font-size: 14px;
  line-height: 1.7;
  color: #1b2233;
  background: #ffffff;
  border-left: 3px solid #6172f3;
  padding: 6px 10px;
}

.qa-receipt {
  display: flex;
  gap: 6px;
  flex-wrap: wrap;
  margin-top: 8px;
}

.receipt-item {
  font-size: 12px;
  color: #5c6679;
  background: #eef1fb;
  border-radius: 4px;
  padding: 1px 7px;
}

.qa-table {
  margin-top: 10px;
}

.qa-notes {
  margin: 8px 0 0;
  padding-left: 18px;
  font-size: 12px;
  line-height: 1.7;
  color: #b54708;
}

.qa-foot {
  margin: 8px 0 0;
  font-size: 12px;
  color: #8a94a6;
}

.qa-examples {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
  margin-top: 8px;
}

.qa-example {
  font: inherit;
  font-size: 12px;
  color: #3d5acb;
  background: #ffffff;
  border: 1px solid #d9defa;
  border-radius: 999px;
  padding: 2px 10px;
  cursor: pointer;
}

.qa-example:hover,
.qa-example:focus-visible {
  border-color: #6172f3;
  outline: none;
}
</style>
