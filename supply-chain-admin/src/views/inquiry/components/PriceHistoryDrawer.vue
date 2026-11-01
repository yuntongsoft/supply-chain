<template>
  <!-- 商品历史价格参考：关键价格指标 + 成交记录分页 -->
  <el-drawer
    :model-value="modelValue"
    title="商品历史价格参考"
    size="560px"
    :destroy-on-close="false"
    @update:model-value="$emit('update:modelValue', $event)"
  >
    <div v-loading="loading" class="price-history-panel">
      <template v-if="priceHistory">
        <div class="ph-product-name">{{ productName }}</div>
        <el-row :gutter="12" class="ph-row">
          <el-col :span="8">
            <div class="ph-stat-card">
              <div class="ph-stat-label">上次采购价</div>
              <div class="ph-stat-value">{{ formatMoney(priceHistory.lastPurchasePrice) }}</div>
              <div class="ph-stat-sub">{{ priceHistory.lastSupplierName || '' }}</div>
            </div>
          </el-col>
          <el-col :span="8">
            <div class="ph-stat-card highlight-green">
              <div class="ph-stat-label">历史最低价</div>
              <div class="ph-stat-value lowest">{{ formatMoney(priceHistory.historicalLowestPrice) }}</div>
            </div>
          </el-col>
          <el-col :span="8">
            <div class="ph-stat-card highlight-red">
              <div class="ph-stat-label">历史最高价</div>
              <div class="ph-stat-value highest">{{ formatMoney(priceHistory.historicalHighestPrice) }}</div>
            </div>
          </el-col>
        </el-row>
        <el-row :gutter="12" class="ph-row ph-row-lg">
          <el-col :span="8">
            <div class="ph-stat-card">
              <div class="ph-stat-label">近6月均价</div>
              <div class="ph-stat-value">{{ formatMoney(priceHistory.avgPriceLastSixMonths) }}</div>
              <div class="ph-stat-sub">{{ priceHistory.purchaseCountLastSixMonths || 0 }}次成交</div>
            </div>
          </el-col>
          <el-col :span="8">
            <div class="ph-stat-card">
              <div class="ph-stat-label">近6月最低价</div>
              <div class="ph-stat-value">{{ formatMoney(priceHistory.minPriceLastSixMonths) }}</div>
            </div>
          </el-col>
          <el-col :span="8">
            <div class="ph-stat-card">
              <div class="ph-stat-label">成交总次数</div>
              <div class="ph-stat-value">{{ priceHistory.totalHistoryCount || 0 }}</div>
              <div class="ph-stat-sub">全历史</div>
            </div>
          </el-col>
        </el-row>
        <!-- 价格波动区间提示 -->
        <div v-if="priceHistory.historicalLowestPrice && priceHistory.historicalHighestPrice" class="ph-range-bar">
          <span>
            历史价格区间：¥{{ formatPrice(priceHistory.historicalLowestPrice) }} ~ ¥{{ formatPrice(priceHistory.historicalHighestPrice) }}，
            波幅 {{ priceRangePercent }}%
          </span>
        </div>
        <div class="ph-history-title">成交记录</div>
        <el-table :data="priceHistory.history || []" border size="small" max-height="360">
          <el-table-column prop="orderNo" label="采购单号" min-width="140" show-overflow-tooltip />
          <el-table-column prop="supplierName" label="供应商" width="110" show-overflow-tooltip />
          <el-table-column label="单价" width="90" align="right">
            <template #default="{ row }">¥{{ formatPrice(row.unitPrice) }}</template>
          </el-table-column>
          <el-table-column label="数量" width="70" align="right">
            <template #default="{ row }">{{ row.quantity || '-' }}</template>
          </el-table-column>
          <el-table-column label="小计" width="90" align="right">
            <template #default="{ row }">{{ row.subtotal ? '¥' + formatPrice(row.subtotal) : '-' }}</template>
          </el-table-column>
          <el-table-column label="采购时间" width="105">
            <template #default="{ row }">{{ row.purchaseTime ? row.purchaseTime.slice(0, 10) : '-' }}</template>
          </el-table-column>
        </el-table>
        <div v-if="historyTotal > historyPageSize" class="ph-pagination">
          <el-pagination
            :current-page="historyPage"
            :page-size="historyPageSize"
            :total="historyTotal"
            layout="total, prev, pager, next"
            small
            @current-change="fetchHistory"
          />
        </div>
      </template>
      <el-empty v-else description="暂无历史采购记录" />
    </div>
  </el-drawer>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { inquiryApi } from '@/api'
import type { ProductPriceHistory } from '../types'

const props = defineProps<{
  modelValue: boolean
  /** 当前查看的商品 ID，切换商品后重新取数 */
  productId: number | null
  productName: string
}>()

const emit = defineEmits<{ 'update:modelValue': [value: boolean] }>()

const loading = ref(false)
const priceHistory = ref<ProductPriceHistory | null>(null)
const historyPage = ref(1)
const historyPageSize = 10
const historyTotal = ref(0)

const formatPrice = (value?: number | null) => Number(value ?? 0).toFixed(2)
const formatMoney = (value?: number | null) => (value != null ? `¥${formatPrice(value)}` : '-')

/** 最高最低价波幅百分比，保留一位小数 */
const priceRangePercent = computed(() => {
  const low = Number(priceHistory.value?.historicalLowestPrice ?? 0)
  const high = Number(priceHistory.value?.historicalHighestPrice ?? 0)
  if (!low) return '0.0'
  return (((high - low) / low) * 100).toFixed(1)
})

/** 按页拉取商品历史价格（同时拿到成交次数作为分页总数） */
const fetchHistory = async (page = 1) => {
  if (!props.productId) return
  loading.value = true
  try {
    const res = (await inquiryApi.getProductPriceHistory(
      props.productId,
      page,
      historyPageSize
    )) as unknown as ProductPriceHistory
    priceHistory.value = res
    historyTotal.value = res?.totalHistoryCount || 0
    historyPage.value = page
  } catch {
    // 错误提示由 request 拦截器统一弹出，页面不再重复 toast
  } finally {
    loading.value = false
  }
}

// 每次打开从第一页开始取数
watch(
  () => props.modelValue,
  (val) => {
    if (val) {
      priceHistory.value = null
      fetchHistory(1)
    }
  }
)
</script>

<style scoped lang="scss">
.price-history-panel {
  padding: 8px 4px;
}
.ph-product-name {
  font-size: 16px;
  font-weight: 600;
  color: #1b2233;
  margin-bottom: 16px;
}
.ph-row {
  margin-bottom: 12px;
}
.ph-row-lg {
  margin-bottom: 20px;
}
.ph-stat-card {
  background: #fafafa;
  border: 1px solid #e4e7ee;
  border-radius: 8px;
  padding: 14px 12px;
  text-align: center;
}
.ph-stat-card.highlight-green {
  border-color: #12b76a;
  background: #ecfdf5;
}
.ph-stat-card.highlight-red {
  border-color: #f04438;
  background: #fef2f2;
}
.ph-stat-label {
  font-size: 12px;
  color: #5c6679;
  margin-bottom: 6px;
}
.ph-stat-value {
  font-size: 16px;
  font-weight: 700;
  color: #1b2233;
}
.ph-stat-value.lowest {
  color: #12b76a;
}
.ph-stat-value.highest {
  color: #f04438;
}
.ph-stat-sub {
  font-size: 12px;
  color: #8a94a6;
  margin-top: 4px;
}
.ph-history-title {
  font-size: 13px;
  font-weight: 600;
  color: #5c6679;
  margin-bottom: 10px;
}
.ph-range-bar {
  background: #f0f9ff;
  border: 1px solid #bae6fd;
  border-radius: 6px;
  padding: 8px 12px;
  margin-bottom: 14px;
  font-size: 12px;
  color: #0369a1;
}
.ph-pagination {
  display: flex;
  justify-content: flex-end;
  margin-top: 12px;
}
</style>
