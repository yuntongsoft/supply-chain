<template>
  <!-- 已选商品汇总：父组件预组装行数据，这里只负责展示与移除操作 -->
  <el-dialog
    :model-value="modelValue"
    title="已选商品汇总"
    width="800px"
    @update:model-value="$emit('update:modelValue', $event)"
  >
    <table class="summary-table">
      <thead>
        <tr>
          <th>商品名称</th>
          <th>供应商</th>
          <th>采购价</th>
          <th>采购数量</th>
          <th>小计</th>
          <th>操作</th>
        </tr>
      </thead>
      <tbody>
        <tr v-for="row in rows" :key="row.key">
          <td>{{ row.productName }}</td>
          <td>{{ row.supplierName }}</td>
          <td>{{ formatUnitPrice(row.unitPrice) }}</td>
          <td>{{ row.quantityText }}</td>
          <td>{{ formatMoney(row.subtotal) }}</td>
          <td>
            <el-button v-if="!readOnly" link type="primary" @click="$emit('remove', row.quoteId, row.productId)">
              移除
            </el-button>
          </td>
        </tr>
        <tr class="total-row">
          <td colspan="3" align="right">合计</td>
          <td>{{ totalQuantity }} 件</td>
          <td class="total-amount">{{ formatMoney(totalAmount) }}</td>
          <td></td>
        </tr>
      </tbody>
    </table>
    <el-empty v-if="!rows.length" :image-size="80" description="尚未选择商品" />
  </el-dialog>
</template>

<script setup lang="ts">
import type { SummaryRow } from '../types'
import { formatMoney, formatUnitPrice } from '@/utils/format'

defineProps<{
  modelValue: boolean
  rows: SummaryRow[]
  readOnly: boolean
  totalQuantity: number
  totalAmount: number
}>()

defineEmits<{
  'update:modelValue': [value: boolean]
  /** 移除某个已选商品（quoteId + productId 定位） */
  remove: [quoteId: number, productId: number]
}>()
</script>

<style scoped lang="scss">
.summary-table {
  width: 100%;
  border-collapse: collapse;
}

.summary-table th,
.summary-table td {
  padding: 10px;
  border-bottom: 1px solid #eef0f5;
}

.total-row {
  font-weight: 600;
}

.total-amount {
  color: #006be6;
  font-size: 16px;
}
</style>
