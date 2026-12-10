<!--
  确认生成采购单弹窗：直配模式说明 + 直接询价模式下的门店要货数量补充 + 采购汇总。
  纯展示组件：确认动作经 confirm 事件上抛，由父组件执行下单。
-->
<template>
  <el-dialog
      :model-value="modelValue"
      title="确认生成采购单"
      width="700px"
      @update:model-value="emit('update:modelValue', $event)"
  >
    <el-alert
        title="当前仅支持直配模式"
        description="供应商直接发货到门店，无需经过总部仓；集采集配与越库暂未开放"
        type="info"
        :closable="false"
        style="margin-bottom: 16px"
    />

    <el-form label-width="120px">
      <el-form-item label="配送模式">
        <span class="mode-value">直配模式（供应商直接发货到门店）</span>
      </el-form-item>
    </el-form>

    <el-divider content-position="left">采购汇总</el-divider>

    <!-- 直接询价模式：无门店分配的商品需在此填写门店要货数量 -->
    <div v-if="isDirectInquiry && groups.length > 0" style="margin-bottom: 20px;">
      <el-alert
          title="以下商品尚未填写门店要货数量"
          description="请在下方为每个商品添加门店并填写要货数量"
          type="warning"
          :closable="false"
          style="margin-bottom: 12px"
      />
      <div v-for="group in groups" :key="`no-alloc-${group.itemId}`" style="margin-bottom: 16px;">
        <div class="group-header">
          {{ group.productName }}
          <span class="group-meta">
            供应商: {{ group.supplierName }} | 采购价: {{ formatUnitPrice(group.price) }} | 实际供货量: {{ group.maxSupply }}{{ group.unit }}
          </span>
        </div>
        <el-table :data="group.rows" border size="small" style="width: 100%;">
          <el-table-column label="门店" min-width="200">
            <template #default="{ row }">
              <el-select v-model="row.storeId" placeholder="请选择门店" size="small" style="width: 100%" filterable>
                <el-option v-for="store in storeList" :key="store.id" :label="store.storeName" :value="store.id" />
              </el-select>
            </template>
          </el-table-column>
          <el-table-column label="要货数量" width="180">
            <template #default="{ row }">
              <el-input-number v-model="row.quantity" :min="0" :precision="2" size="small" style="width: 100%" />
            </template>
          </el-table-column>
          <el-table-column label="小计" width="100" align="right">
            <template #default="{ row }">
              {{ formatMoney(row.quantity * group.price) }}
            </template>
          </el-table-column>
          <el-table-column label="操作" width="80" align="center">
            <template #default="{ $index }">
              <el-button type="danger" size="small" link @click="emit('remove-store', group.itemId, $index)">删除</el-button>
            </template>
          </el-table-column>
        </el-table>
        <div class="group-footer">
          <el-button size="small" type="primary" plain @click="emit('add-store', group.itemId)">
            + 添加门店
          </el-button>
          <span class="group-hint">
            已填: {{ filledTotal(group).toFixed(2) }}{{ group.unit }} / 实际供货量: {{ group.maxSupply }}{{ group.unit }}
          </span>
        </div>
      </div>
    </div>

    <div class="confirm-summary">
      <div class="summary-row">
        <span class="summary-label">商品数量：</span>
        <span class="summary-value">{{ selectedItemCount }} 个</span>
      </div>
      <div class="summary-row">
        <span class="summary-label">采购总量：</span>
        <span class="summary-value">{{ totalPurchasedQuantity }} 件</span>
      </div>
      <div class="summary-row">
        <span class="summary-label">涉及门店：</span>
        <span class="summary-value">{{ storeCount }} 家</span>
      </div>
      <div class="summary-row highlight">
        <span class="summary-label">采购总金额：</span>
        <span class="summary-value amount">{{ formatMoney(totalAmount) }}</span>
      </div>
    </div>

    <template #footer>
      <el-button @click="emit('update:modelValue', false)">取消</el-button>
      <el-button type="primary" :loading="confirming" @click="handleConfirm">
        确认生成采购单
      </el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import type { NoAllocationGroup, StoreOption } from '../types'
import { formatMoney, formatUnitPrice } from '@/utils/format'

const props = defineProps<{
  modelValue: boolean
  isDirectInquiry: boolean
  selectedItemCount: number
  totalPurchasedQuantity: number
  storeCount: number
  totalAmount: number
  confirming: boolean
  groups: NoAllocationGroup[]
  storeList: StoreOption[]
}>()

const emit = defineEmits<{
  'update:modelValue': [value: boolean]
  confirm: [payload: { deliveryMode: number; crossDock: boolean }]
  'add-store': [itemId: number]
  'remove-store': [itemId: number, index: number]
}>()

/** 某商品分组已填写的门店要货总数 */
const filledTotal = (group: NoAllocationGroup) =>
    group.rows.reduce((sum, row) => sum + (row.quantity || 0), 0)

/** 确认下单：固定直配模式，不启用越库 */
const handleConfirm = () => {
  emit('confirm', { deliveryMode: 0, crossDock: false })
}
</script>

<style scoped>
.mode-value {
  font-weight: 500;
  color: #1b2233;
}

.group-header {
  font-weight: bold;
  margin-bottom: 8px;
  padding: 6px 12px;
  background: #f4f5f7;
  border-radius: 4px;
}

.group-meta {
  color: #8a94a6;
  font-weight: normal;
  font-size: 12px;
  margin-left: 8px;
}

.group-footer {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-top: 6px;
}

.group-hint {
  font-size: 12px;
  color: #8a94a6;
}

.confirm-summary {
  padding: 16px;
  background: #f4f5f7;
  border-radius: 8px;
}

.summary-row {
  display: flex;
  justify-content: space-between;
  margin-bottom: 8px;
  font-size: 13px;
}

.summary-row.highlight {
  margin-top: 12px;
  padding-top: 12px;
  border-top: 1px solid #e4e7ed;
  font-weight: bold;
}

.summary-row.highlight .summary-value.amount {
  color: #f04438;
  font-size: 16px;
}

.summary-label {
  color: #5c6679;
}

.summary-value {
  color: #1b2233;
  font-weight: 500;
}
</style>
