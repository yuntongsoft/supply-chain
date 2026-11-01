<template>
  <BaseDialog
    :model-value="visible"
    @update:model-value="$emit('update:visible', $event)"
    title="门店收货进度"
    width="1000px"
  >
    <div class="receiving-progress" v-loading="loading">
      <el-descriptions :column="3" border size="small">
        <el-descriptions-item label="采购单号">{{ order?.orderNo || '-' }}</el-descriptions-item>
        <el-descriptions-item label="供应商">{{ order?.supplierName || '-' }}</el-descriptions-item>
        <el-descriptions-item label="配送模式">
          <el-tag :type="order?.deliveryMode === 1 ? 'primary' : 'warning'" size="small" effect="plain">
            {{ order?.deliveryMode === 1 ? '集采集配' : '直配' }}
          </el-tag>
        </el-descriptions-item>
      </el-descriptions>

      <!-- 汇总：总部最关心的是「应收/实发/实收/破损」四个数能不能对上 -->
      <div class="summary-row">
        <div class="summary-item">
          <span class="summary-label">收货门店</span>
          <span class="summary-value">{{ storeCount }} 家</span>
        </div>
        <div class="summary-item">
          <span class="summary-label">应收</span>
          <span class="summary-value">{{ formatQty(totals.ordered) }}</span>
        </div>
        <div class="summary-item">
          <span class="summary-label">供应商实发</span>
          <span class="summary-value">{{ formatQty(totals.shipped) }}</span>
        </div>
        <div class="summary-item">
          <span class="summary-label">门店实收</span>
          <span class="summary-value">{{ formatQty(totals.actual) }}</span>
        </div>
        <div class="summary-item">
          <span class="summary-label">破损</span>
          <span class="summary-value danger">{{ formatQty(totals.damaged) }}</span>
        </div>
      </div>

      <!-- 集采单总部收货走 WMS 入库单/越库单，与门店签收是两条记录来源，
           不说明会让总部把「本表为空」误读成整单未收货 -->
      <el-alert
        v-if="order?.deliveryMode === 1"
        class="mode-tip"
        type="warning"
        :closable="false"
        show-icon
        title="集采单的总部收货登记在 WMS 入库单/越库单"
        description="本表只统计门店签收结果（门店在 App 确认收货后生成）。总部实收数量与损耗请到 WMS 入库单或越库单查看。"
      />

      <el-alert
        v-if="!loading && records.length === 0"
        type="info"
        :closable="false"
        show-icon
        :title="order?.deliveryMode === 1 ? '门店尚未签收' : '门店尚未确认收货'"
        :description="order?.deliveryMode === 1
          ? '门店在 App 确认签收后，这里会显示各门店实收数量、破损数量与差异原因；总部收货进度见 WMS 入库单/越库单。'
          : '门店在 App 提交收货后，这里会显示各门店实收数量、破损数量与差异原因。'"
      />

      <template v-else>
        <el-divider content-position="left">收货记录</el-divider>
        <el-table :data="rows" border stripe size="small" max-height="420">
          <el-table-column prop="storeName" label="门店" min-width="130" show-overflow-tooltip />
          <el-table-column prop="receivingTime" label="收货时间" width="150" align="center">
            <template #default="{ row }">{{ formatDateTimeMinute(row.receivingTime) || '-' }}</template>
          </el-table-column>
          <el-table-column prop="productName" label="商品" min-width="150" show-overflow-tooltip />
          <el-table-column label="应收" width="80" align="right">
            <template #default="{ row }">{{ formatQty(row.orderedQuantity) }}</template>
          </el-table-column>
          <el-table-column label="实发" width="80" align="right">
            <template #default="{ row }">
              {{ row.shippedQuantity == null ? '-' : formatQty(row.shippedQuantity) }}
            </template>
          </el-table-column>
          <el-table-column label="实收" width="80" align="right">
            <template #default="{ row }">{{ formatQty(row.actualQuantity) }}</template>
          </el-table-column>
          <el-table-column label="破损" width="80" align="right">
            <template #default="{ row }">
              <span :class="{ danger: Number(row.damagedQuantity || 0) > 0 }">
                {{ formatQty(row.damagedQuantity) }}
              </span>
            </template>
          </el-table-column>
          <el-table-column label="差异原因" min-width="120" show-overflow-tooltip>
            <template #default="{ row }">{{ row.remark || '-' }}</template>
          </el-table-column>
          <el-table-column label="结果" width="90" align="center">
            <template #default="{ row }">
              <el-tag :type="row.result === '1' ? 'danger' : 'success'" size="small">
                {{ row.result === '1' ? '异常' : '正常' }}
              </el-tag>
            </template>
          </el-table-column>
        </el-table>

        <el-divider content-position="left">门店备注</el-divider>
        <el-table :data="recordRemarks" border size="small">
          <el-table-column prop="storeName" label="门店" width="160" />
          <el-table-column prop="receivingTime" label="收货时间" width="170" align="center">
            <template #default="{ row }">{{ formatDateTimeMinute(row.receivingTime) || '-' }}</template>
          </el-table-column>
          <el-table-column prop="operatorName" label="收货人" width="120" />
          <el-table-column prop="remark" label="整单备注" min-width="240" show-overflow-tooltip>
            <template #default="{ row }">{{ row.remark || '-' }}</template>
          </el-table-column>
        </el-table>
      </template>
    </div>
  </BaseDialog>
</template>

<script setup lang="ts">
/**
 * 门店收货进度弹窗（直配单视角）：总部查看各门店对同一张采购单的签收结果，
 * 包括供应商实发、门店实收、破损数量与差异原因，用于对账与损耗确认。
 * 数据来源：purchaseOrderApi.getReceivings（GET /purchase-order/{id}/receivings）。
 */
import { computed, ref, watch } from 'vue'
import BaseDialog from '@/components/BaseDialog.vue'
import { purchaseOrderApi } from '@/api'
import { formatDateTimeMinute } from '@/utils/date'

interface ReceivingItem {
  id?: number
  orderItemId?: number
  productName?: string
  productCode?: string
  specification?: string
  unit?: string
  orderedQuantity?: number
  shippedQuantity?: number
  actualQuantity?: number
  damagedQuantity?: number
  shortageQuantity?: number
  result?: string
  remark?: string
}

interface ReceivingRecord {
  id?: number
  storeId?: number
  storeName?: string
  receivingTime?: string
  remark?: string
  operatorName?: string
  status?: number
  items?: ReceivingItem[]
}

interface OrderLite {
  id: number
  orderNo?: string
  supplierName?: string
  deliveryMode?: number
}

/** 明细行带上所属记录的门店与时间，便于一张表铺平展示 */
interface ReceivingRow extends ReceivingItem {
  storeName?: string
  receivingTime?: string
}

const props = defineProps<{ visible: boolean; order: OrderLite | null }>()

const loading = ref(false)
const records = ref<ReceivingRecord[]>([])

const rows = computed<ReceivingRow[]>(() =>
  records.value.flatMap((record) =>
    (record.items || []).map((item) => ({
      ...item,
      storeName: record.storeName,
      receivingTime: record.receivingTime
    }))
  )
)

const recordRemarks = computed(() =>
  records.value.map((record) => ({
    storeName: record.storeName,
    receivingTime: record.receivingTime,
    operatorName: record.operatorName,
    remark: record.remark
  }))
)

const storeCount = computed(() => new Set(records.value.map((r) => r.storeId)).size)

/**
 * 汇总口径：
 * - 应收/实发 是采购明细级数字，同一明细在分次收货时会出现在多条收货记录里，
 * 逐行累加会把「应收 10 件、分两次收 4+6」算成应收 20、实发 20，必须按明细去重取一次；
 * - 实收/破损 是按收货事件累加的结果，分次收货要相加才是累计值。
 */
const totals = computed(() => {
  const orderedByItem = new Map<string, number>()
  const shippedByItem = new Map<string, number>()
  const sum = (key: keyof ReceivingItem) =>
    rows.value.reduce((acc, row) => acc + (Number(row[key]) || 0), 0)

  rows.value.forEach((row, index) => {
    // orderItemId 缺失时按行号兜底，避免把不同商品误合并成一条
    const key = row.orderItemId != null ? `item-${row.orderItemId}` : `row-${index}`
    if (!orderedByItem.has(key)) orderedByItem.set(key, Number(row.orderedQuantity) || 0)
    if (!shippedByItem.has(key) && row.shippedQuantity != null) {
      shippedByItem.set(key, Number(row.shippedQuantity) || 0)
    }
  })

  const sumValues = (map: Map<string, number>) =>
    Array.from(map.values()).reduce((acc, value) => acc + value, 0)

  return {
    ordered: sumValues(orderedByItem),
    shipped: sumValues(shippedByItem),
    actual: sum('actualQuantity'),
    damaged: sum('damagedQuantity')
  }
})

const formatQty = (value?: number | null) => {
  if (value === null || value === undefined) return '-'
  return Number(value).toFixed(2).replace(/\.00$/, '')
}

const fetchReceivings = async () => {
  if (!props.order?.id) return
  loading.value = true
  try {
    const res = await purchaseOrderApi.getReceivings(props.order.id)
    records.value = Array.isArray(res) ? (res as ReceivingRecord[]) : []
  } catch {
    // 错误提示由 request 拦截器统一弹出
  } finally {
    loading.value = false
  }
}

watch(
  () => props.visible,
  (newVal) => {
    if (newVal && props.order) {
      fetchReceivings()
    } else {
      records.value = []
    }
  }
)
</script>

<style scoped lang="scss">
.receiving-progress {
  .summary-row {
    display: flex;
    gap: 32px;
    margin: 16px 0;
    padding: 16px 20px;
    background: #f9fafb;
    border-radius: 8px;
  }

  .summary-item {
    display: flex;
    flex-direction: column;
    gap: 6px;
  }

  .summary-label {
    font-size: 12px;
    color: #8a94a6;
  }

  .summary-value {
    font-size: 16px;
    font-weight: 600;
    color: #1b2233;
  }

  .mode-tip {
    margin-top: 12px;
  }

  .danger {
    color: #f04438;
  }
}
</style>
