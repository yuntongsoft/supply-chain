<template>
  <!-- 多维度比价报告：价格异常告警 + 供应商综合评分表 + 商品横向比价矩阵 -->
  <div v-loading="loading" class="comparison-report">
    <div v-if="report?.abnormalWarnings?.length" class="abnormal-warnings">
      <el-alert
        v-for="(warn, i) in report.abnormalWarnings"
        :key="i"
        :title="warn"
        type="warning"
        show-icon
        :closable="false"
        class="warning-item"
      />
    </div>

    <div class="section-title">供应商综合评分排名</div>
    <el-table :data="report?.supplierRows || []" border max-height="400" class="rank-table">
      <el-table-column label="排名" width="70" align="center">
        <template #default="{ row }">
          <el-tag :type="row.rank === 1 ? 'danger' : row.rank === 2 ? 'warning' : 'info'" effect="dark" round size="small">
            {{ row.rank }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="supplierName" label="供应商" min-width="140" />
      <el-table-column prop="supplierLevel" label="等级" width="70" align="center">
        <template #default="{ row }">
          <el-tag size="small" :type="row.supplierLevel === 'A' ? 'success' : row.supplierLevel === 'B' ? 'warning' : 'info'">
            {{ row.supplierLevel || '-' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="履约评分" width="100" align="center">
        <template #default="{ row }">
          <div v-if="row.performanceScore" class="star-mini">
            <el-icon v-for="i in 5" :key="i" :class="['star-s', { filled: i <= Math.floor(row.performanceScore) }]"><StarFilled /></el-icon>
            <span class="star-num">{{ row.performanceScore }}</span>
          </div>
          <span v-else>-</span>
        </template>
      </el-table-column>
      <el-table-column label="中标率" width="90" align="center">
        <template #default="{ row }">
          <span v-if="row.winRate != null">{{ row.winRate }}%</span>
          <span v-else>-</span>
        </template>
      </el-table-column>
      <el-table-column prop="supplyCycle" label="交期" width="90" align="center">
        <template #default="{ row }">{{ row.supplyCycle || '-' }}</template>
      </el-table-column>
      <el-table-column label="报价总额" width="120" align="right">
        <template #default="{ row }">{{ formatMoney(row.totalAmount) }}</template>
      </el-table-column>
      <el-table-column label="偏差均价" width="110" align="center">
        <template #default="{ row }">
          <el-tag size="small" :type="row.priceAbnormal ? 'danger' : row.priceDeviationPct > 0 ? 'warning' : 'success'">
            {{ row.priceDeviationPct > 0 ? '+' : '' }}{{ row.priceDeviationPct?.toFixed(1) }}%
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="综合评分" width="110" align="center">
        <template #default="{ row }">
          <span :class="['score-num', { 'score-top': row.rank === 1 }]">{{ row.comprehensiveScore?.toFixed(1) }}</span>
        </template>
      </el-table-column>
    </el-table>

    <div class="section-title">商品横向比价矩阵</div>
    <div class="matrix-toolbar">
      <el-input v-model="matrixSearchKey" placeholder="搜索商品名称" size="small" clearable style="width: 220px" />
      <span class="matrix-count">
        {{ filteredProductMatrix.length === matrixTotalCount ? `共 ${matrixTotalCount} 个商品` : `${filteredProductMatrix.length}/${matrixTotalCount} 个商品` }}
      </span>
      <el-pagination
        v-if="matrixTotalPages > 1"
        v-model:current-page="matrixPage"
        :page-size="matrixPageSize"
        :total="filteredProductMatrix.length"
        size="small"
        layout="prev, pager, next"
      />
    </div>
    <div v-for="matrix in pagedProductMatrix" :key="matrix.productId" class="matrix-block">
      <div class="matrix-product-name">
        {{ matrix.productName }}
        <span v-if="matrix.specification" class="matrix-spec">（{{ matrix.specification }}）</span>
        <span v-if="matrix.avgPrice" class="matrix-avg">均价 {{ formatUnitPrice(matrix.avgPrice) }}</span>
      </div>
      <div class="history-ref-bar">
        <span v-if="matrix.lastPurchasePrice">上次采购: <b>{{ formatUnitPrice(matrix.lastPurchasePrice) }}</b></span>
        <span v-if="matrix.historicalLowestPrice">历史最低: <b class="lowest-price">{{ formatUnitPrice(matrix.historicalLowestPrice) }}</b></span>
        <span v-if="matrix.avgPriceLastSixMonths">近6月均价: <b>{{ formatUnitPrice(matrix.avgPriceLastSixMonths) }}</b></span>
      </div>
      <div class="supplier-cells">
        <div
          v-for="cell in matrix.supplierPrices"
          :key="cell.supplierId"
          :class="['price-cell', { lowest: cell.isLowestPrice, abnormal: cell.priceAbnormal }]"
        >
          <div class="cell-supplier">{{ cell.supplierName }}</div>
          <div class="cell-price">{{ formatUnitPrice(cell.unitPrice) }}</div>
          <div class="cell-badge">
            <el-tag v-if="cell.isLowestPrice" type="success" size="small" effect="dark">最低</el-tag>
            <el-tag v-if="cell.priceAbnormal" type="danger" size="small" effect="plain">异常</el-tag>
            <el-tag v-if="isAiPick(matrix.productId, cell.supplierId)" type="primary" size="small" effect="plain">AI 推荐</el-tag>
          </div>
        </div>
      </div>
    </div>

    <el-empty v-if="!report" description="暂无比价数据，请先切换至报价对比Tab" />
  </div>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { StarFilled } from '@element-plus/icons-vue'
import { useAiEntrances } from '@/utils/useAiEntrances'
import { formatMoney, formatUnitPrice } from '@/utils/format'
import { AI_BID_EVALUATION_TASK } from './quoteCompareHelpers'
import type { AiBidEvaluation, ComparisonReport } from '../types'

const props = withDefaults(
  defineProps<{
    /** 比价报告数据，null 表示尚未加载 */
    report: ComparisonReport | null
    loading: boolean
    /** 最近一次 AI 评标建议，只用来在矩阵上打标，不参与排序与取值 */
    aiEvaluation?: AiBidEvaluation | null
  }>(),
  { aiEvaluation: null }
)

const { visible } = useAiEntrances()

const aiPickByProduct = computed<Map<number, number>>(() => {
  const picks = new Map<number, number>()
  const evaluation = props.aiEvaluation
  if (evaluation?.aiReason !== 'READY' || !visible(AI_BID_EVALUATION_TASK)) {
    return picks
  }
  evaluation.items?.forEach((item) => {
    const hit = item.candidates?.find((c) => c.supplierIndex === item.aiSupplierIndex)
    if (item.productId != null && hit?.supplierId != null) {
      picks.set(item.productId, hit.supplierId)
    }
  })
  return picks
})

function isAiPick(productId: number, supplierId: number): boolean {
  return aiPickByProduct.value.get(productId) === supplierId
}

const matrixSearchKey = ref('')
const matrixPage = ref(1)
const matrixPageSize = 10

const matrixTotalCount = computed(() => (props.report?.productMatrix || []).length)

/** 按商品名过滤矩阵 */
const filteredProductMatrix = computed(() => {
  const key = matrixSearchKey.value.trim().toLowerCase()
  const list = props.report?.productMatrix || []
  if (!key) return list
  return list.filter((m) => (m.productName || '').toLowerCase().includes(key))
})

/** 前端分页：矩阵按页切片 */
const pagedProductMatrix = computed(() => {
  const start = (matrixPage.value - 1) * matrixPageSize
  return filteredProductMatrix.value.slice(start, start + matrixPageSize)
})

const matrixTotalPages = computed(() => Math.ceil(filteredProductMatrix.value.length / matrixPageSize) || 1)

watch(matrixSearchKey, () => {
  matrixPage.value = 1
})

// 换了一份报表数据（重新打开弹窗）时重置搜索与页码
watch(
  () => props.report,
  () => {
    matrixSearchKey.value = ''
    matrixPage.value = 1
  }
)
</script>

<style scoped lang="scss">
.comparison-report {
  min-height: 200px;
}

.warning-item {
  margin-bottom: 8px;
}

.section-title {
  font-size: 13px;
  font-weight: 600;
  color: #5c6679;
  margin: 16px 0 12px;
  padding-left: 10px;
  border-left: 3px solid #006be6;
}

.rank-table {
  margin-bottom: 24px;
}

.star-mini {
  display: flex;
  align-items: center;
  gap: 1px;
}
.star-s {
  color: #d1d5db;
  font-size: 13px;
}
.star-s.filled {
  color: #f79009;
}
.star-num {
  font-size: 12px;
  color: #5c6679;
}

.score-num {
  font-weight: 600;
  font-size: 16px;
  color: #5c6679;
}
.score-top {
  color: #f04438;
}

.matrix-toolbar {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 12px;
  flex-wrap: wrap;
}
.matrix-count {
  font-size: 13px;
  color: #5c6679;
  white-space: nowrap;
}

.matrix-block {
  border: 1px solid #e4e7ee;
  border-radius: 8px;
  padding: 12px 16px;
  margin-bottom: 16px;
}

.matrix-product-name {
  font-size: 13px;
  font-weight: 600;
  color: #1b2233;
  margin-bottom: 6px;
}
.matrix-spec {
  color: #8a94a6;
  font-size: 12px;
}
.matrix-avg {
  margin-left: 12px;
  color: #8a94a6;
  font-size: 12px;
}

.history-ref-bar {
  display: flex;
  gap: 20px;
  font-size: 12px;
  color: #5c6679;
  margin-bottom: 10px;
}
.lowest-price {
  color: #12b76a;
}

.supplier-cells {
  display: flex;
  gap: 10px;
  flex-wrap: wrap;
}

.price-cell {
  min-width: 110px;
  padding: 10px 12px;
  border: 1px solid #e4e7ee;
  border-radius: 6px;
  text-align: center;
  background: #fafafa;
  transition: border-color 0.2s;
}
.price-cell.lowest {
  border-color: #12b76a;
  background: #ecfdf5;
}
.price-cell.abnormal {
  border-color: #f04438;
  background: #fef2f2;
}
.cell-supplier {
  font-size: 12px;
  color: #5c6679;
  margin-bottom: 4px;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.cell-price {
  font-size: 16px;
  font-weight: 700;
  color: #1b2233;
  margin-bottom: 4px;
}
.cell-badge {
  display: flex;
  justify-content: center;
  gap: 4px;
}
</style>
