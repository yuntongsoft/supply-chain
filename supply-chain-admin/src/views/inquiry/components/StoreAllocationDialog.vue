<!--
  集采模式-门店分配弹窗：按目标分配量（最大供货量/可用配额/门店总需求三者最小值）
  自动分配各门店数量，支持手动微调后保存到报价明细。
  由父组件通过 ref.open(quoteId, productId) 打开。
-->
<template>
  <el-dialog
      v-model="visible"
      :title="`门店分配 - ${currentAllocationProductName}`"
      width="700px"
      @close="resetStoreAllocation"
  >
    <div class="store-allocation-dialog">
      <div class="allocation-info">
        <p><strong>供应商：</strong>{{ currentAllocationSupplierName }}</p>
        <p><strong>实际供货量：</strong>{{ maxSupplyQuantity }}{{ currentAllocationUnit }}</p>
        <p><strong>门店总需求：</strong>{{ totalDemand }}{{ currentAllocationUnit }}</p>
        <p v-if="currentSupplierQuota > 0" class="quota-info">
          <strong>其他供应商已分配：</strong>{{ (productTotalDemand - currentSupplierQuota).toFixed(2) }}{{ currentAllocationUnit }}
        </p>
        <p class="quota-highlight">
          <strong>当前可用配额：</strong>{{ currentSupplierQuota.toFixed(2) }}{{ currentAllocationUnit }}（剩余可分配量）
        </p>
        <p><strong>目标分配量：</strong>{{ targetAllocationQuantity }}{{ currentAllocationUnit }}（取三者最小值）</p>
        <p class="allocation-tip">系统已按目标分配量比例自动分配，您可以手动调整各门店的数量</p>
      </div>

      <el-table :data="currentStoreAllocations" border style="width: 100%; margin-top: 16px;">
        <el-table-column prop="storeName" label="门店名称" width="150" />
        <el-table-column prop="demandQuantity" label="门店要货数量" width="150">
          <template #default="{ row }">
            {{ (row.demandQuantity || 0).toFixed(2) }}{{ currentAllocationUnit }}
          </template>
        </el-table-column>
        <el-table-column label="分配数量" min-width="200">
          <template #default="{ row }">
            <el-input-number
                v-model="row.quantity"
                :min="0"
                :precision="2"
                size="small"
                style="width: 100%"
                @change="validateStoreAllocationTotal"
            />
          </template>
        </el-table-column>
        <el-table-column label="占比" width="100">
          <template #default="{ row }">
            {{ targetAllocationQuantity > 0 ? ((row.quantity / targetAllocationQuantity) * 100).toFixed(1) + '%' : '-' }}
          </template>
        </el-table-column>
      </el-table>

      <div class="allocation-validation" :class="{ error: allocationValidationError, success: !allocationValidationError }">
        <p><strong>已分配总量：</strong>{{ currentAllocatedTotal }}{{ currentAllocationUnit }}</p>
        <p><strong>目标分配量：</strong>{{ targetAllocationQuantity }}{{ currentAllocationUnit }}（实际供货量: {{ maxSupplyQuantity }}, 可用配额: {{ currentSupplierQuota.toFixed(2) }}, 门店总需求: {{ totalDemand }}）</p>
        <p v-if="allocationValidationError" class="error-message">{{ allocationValidationError }}</p>
        <p v-else class="success-message">分配数量正确</p>
      </div>
    </div>

    <template #footer>
      <el-button @click="visible = false">取消</el-button>
      <el-button v-permission="'inquiry:award'" type="primary" @click="autoAllocateStores" :loading="autoAllocateLoading">自动分配</el-button>
      <el-button v-permission="'inquiry:award'" type="success" @click="saveStoreAllocation" :disabled="!!allocationValidationError">保存分配</el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { ref, computed } from 'vue'
import { ElMessage } from 'element-plus'
import { inquiryApi } from '@/api'
import { useDict } from '@/utils/dict'
import type { ProductInfo, Quote, QuoteItem, StoreAllocation } from '../types'
import {
  getMaxSupplyQuantity,
  getProductTotalDemand,
  getRemainingAllocatableQuantity,
  getProductUnitText,
  mergeStoreAllocationsByStore
} from './quoteCompareHelpers'

const props = defineProps<{
  quoteList: Quote[]
  productList: ProductInfo[]
  selectedItems: QuoteItem[]
  savePendingChanges: () => Promise<boolean>
}>()

const { getDictLabel } = useDict()

const visible = ref(false)
const currentAllocationQuoteId = ref<number | null>(null)
const currentAllocationProductId = ref<number | null>(null)
const currentStoreAllocations = ref<StoreAllocation[]>([])
const autoAllocateLoading = ref(false)
const allocationValidationError = ref<string>('')

const maxSupplyQuantity = computed(() => {
  if (!currentAllocationQuoteId.value || !currentAllocationProductId.value) return 0
  return getMaxSupplyQuantity(props.quoteList, currentAllocationQuoteId.value, currentAllocationProductId.value)
})

/** 当前供应商可用配额：商品总需求扣除其他供应商已占用量 */
const currentSupplierQuota = computed(() => {
  if (!currentAllocationQuoteId.value || !currentAllocationProductId.value) return 0
  return getRemainingAllocatableQuantity(
      props.selectedItems,
      props.productList,
      currentAllocationProductId.value,
      currentAllocationQuoteId.value
  )
})

const productTotalDemand = computed(() =>
    getProductTotalDemand(props.productList, currentAllocationProductId.value))

/** 目标分配量 = min(最大供货量, 可用配额, 门店总需求) */
const targetAllocationQuantity = computed(() =>
    Math.min(maxSupplyQuantity.value, currentSupplierQuota.value, totalDemand.value))

const currentAllocatedTotal = computed(() =>
    currentStoreAllocations.value.reduce((sum, alloc) => sum + (alloc.quantity || 0), 0))

const totalDemand = computed(() =>
    currentStoreAllocations.value.reduce((sum, alloc) => sum + (alloc.demandQuantity || 0), 0))

const currentAllocationProductName = computed(() => {
  if (!currentAllocationProductId.value) return ''
  return props.productList.find(p => p.id === currentAllocationProductId.value)?.name || ''
})

const currentAllocationSupplierName = computed(() => {
  if (!currentAllocationQuoteId.value) return ''
  return props.quoteList.find(q => q.id === currentAllocationQuoteId.value)?.supplierName || ''
})

const currentAllocationUnit = computed(() => {
  if (!currentAllocationProductId.value) return ''
  return getProductUnitText(getDictLabel, props.productList, currentAllocationProductId.value)
})

/** 打开弹窗：优先回显已保存的分配，没有则自动分配 */
const open = async (quoteId: number, productId: number) => {
  if (!await props.savePendingChanges()) {
    return
  }

  currentAllocationQuoteId.value = quoteId
  currentAllocationProductId.value = productId

  const quote = props.quoteList.find(q => q.id === quoteId)
  const item = quote?.items?.find(i => i.productId === productId)

  let storeAllocations: unknown = item?.storeAllocations
  if (typeof storeAllocations === 'string' && storeAllocations) {
    try {
      storeAllocations = JSON.parse(storeAllocations)
    } catch {
      storeAllocations = []
    }
  }

  if (Array.isArray(storeAllocations) && storeAllocations.length > 0) {
    currentStoreAllocations.value = mergeStoreAllocationsByStore(storeAllocations as StoreAllocation[])
  } else {
    await autoAllocateStores()
  }

  visible.value = true
  validateStoreAllocationTotal()
}

const resetStoreAllocation = () => {
  currentAllocationQuoteId.value = null
  currentAllocationProductId.value = null
  currentStoreAllocations.value = []
  allocationValidationError.value = ''
}

/** 调后端按目标分配量比例自动分配各门店数量 */
const autoAllocateStores = async () => {
  if (!currentAllocationQuoteId.value || !currentAllocationProductId.value) return

  autoAllocateLoading.value = true
  try {
    const quote = props.quoteList.find(q => q.id === currentAllocationQuoteId.value)
    const item = quote?.items?.find(i => i.productId === currentAllocationProductId.value)
    if (!item) {
      ElMessage.error('未找到报价明细')
      return
    }

    const res = (await inquiryApi.autoAllocateStores(item.id)) as unknown as StoreAllocation[]
    currentStoreAllocations.value = (res || []).map(alloc => ({
      storeId: alloc.storeId,
      storeName: alloc.storeName,
      demandQuantity: alloc.demandQuantity || 0,
      quantity: alloc.quantity
    }))

    // 无需求汇总可追溯时后端返回空列表，这里给出可操作提示而不是假装分配成功
    if (currentStoreAllocations.value.length === 0) {
      ElMessage.warning('该商品暂无可追溯的门店要货汇总，请先补录门店要货，或在确认下单时手工填写门店数量')
    } else {
      ElMessage.success('自动分配成功')
    }
    validateStoreAllocationTotal()
  } catch {
    // 错误提示由 request 拦截器统一弹出，页面不再重复 toast
  } finally {
    autoAllocateLoading.value = false
  }
}

/** 校验分配总量是否超过目标分配量 */
const validateStoreAllocationTotal = () => {
  const total = currentAllocatedTotal.value
  const target = targetAllocationQuantity.value
  if (total <= target + 0.01) {
    allocationValidationError.value = ''
  } else {
    allocationValidationError.value = `分配总量 ${total.toFixed(2)} 超过目标分配量 ${target.toFixed(2)}（实际供货量: ${maxSupplyQuantity.value.toFixed(2)}, 可用配额: ${currentSupplierQuota.value.toFixed(2)}, 门店总需求: ${totalDemand.value.toFixed(2)}）`
  }
}

/** 保存分配结果到后端并同步到报价明细 */
const saveStoreAllocation = async () => {
  if (allocationValidationError.value) {
    ElMessage.warning('分配数量不正确，无法保存')
    return
  }

  try {
    const quote = props.quoteList.find(q => q.id === currentAllocationQuoteId.value)
    const item = quote?.items?.find(i => i.productId === currentAllocationProductId.value)
    if (!item) {
      ElMessage.error('未找到报价明细')
      return
    }

    const allocatedTotal = currentStoreAllocations.value.reduce((sum, alloc) => sum + alloc.quantity, 0)
    const targetQuantity = targetAllocationQuantity.value
    if (allocatedTotal > targetQuantity + 0.01) {
      ElMessage.error(`分配总量 ${allocatedTotal.toFixed(2)} 超过目标分配量 ${targetQuantity.toFixed(2)}（实际供货量: ${maxSupplyQuantity.value.toFixed(2)}, 可用配额: ${currentSupplierQuota.value.toFixed(2)}, 门店总需求: ${totalDemand.value.toFixed(2)}）`)
      return
    }

    await inquiryApi.updateQuoteItemStoreAllocation({
      quoteItemId: item.id,
      storeAllocations: currentStoreAllocations.value
    })

    // 报价明细与已选快照是两份对象，都要同步，否则后续配额和下单校验会读到旧数据
    const savedAllocations = JSON.parse(JSON.stringify(currentStoreAllocations.value))
    item.storeAllocations = savedAllocations
    props.selectedItems
        .filter(selected => selected.quoteId === currentAllocationQuoteId.value
            && selected.productId === currentAllocationProductId.value)
        .forEach(selected => {
          selected.storeAllocations = JSON.parse(JSON.stringify(savedAllocations))
          selected.purchaseQuantity = allocatedTotal
        })

    ElMessage.success('门店分配保存成功')
    visible.value = false
  } catch {
    // 错误提示由 request 拦截器统一弹出，页面不再重复 toast
  }
}

defineExpose({ open })
</script>

<style scoped>
.store-allocation-dialog {
  padding: 16px 0;
}

.allocation-info {
  background: #f4f5f7;
  padding: 16px;
  border-radius: 8px;
  margin-bottom: 16px;
}

.allocation-info p {
  margin: 8px 0;
  font-size: 13px;
}

.quota-info {
  color: #f79009;
  background: #fffaeb;
  padding: 8px 12px;
  border-radius: 4px;
  border-left: 3px solid #f79009;
}

.quota-highlight {
  color: #12b76a;
  font-weight: 600;
  font-size: 16px;
  background: #ecfdf3;
  padding: 8px 12px;
  border-radius: 4px;
  border-left: 3px solid #12b76a;
}

.allocation-tip {
  color: #006be6;
  font-size: 13px;
  margin-top: 12px;
  padding-top: 12px;
  border-top: 1px dashed #e4e7ee;
}

.allocation-validation {
  margin-top: 16px;
  padding: 16px;
  border-radius: 8px;
  background: #fafafa;
}

.allocation-validation.error {
  background: #fef3f2;
  border: 1px solid #fecdca;
}

.allocation-validation.success {
  background: #ecfdf3;
  border: 1px solid #abefc6;
}

.error-message {
  color: #f04438;
  margin-top: 8px;
  font-weight: 600;
}

.success-message {
  color: #12b76a;
  margin-top: 8px;
  font-weight: 600;
}
</style>
