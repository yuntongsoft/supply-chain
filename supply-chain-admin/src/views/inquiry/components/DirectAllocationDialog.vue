<!--
  直接询价-门店要货分配弹窗：按要货汇总（未询价的门店需求）勾选门店并填写采购数量，
  保存时同步后端门店分配并标记该供应商中标。由父组件通过 ref.open(quoteId, productId) 打开。
-->
<template>
  <el-dialog
      v-model="visible"
      :title="`门店要货分配 - ${directAllocationProductName}`"
      width="800px"
      @close="resetDirectAllocation"
  >
    <div class="store-allocation-dialog">
      <div class="allocation-info">
        <p><strong>供应商：</strong>{{ directAllocationSupplierName }}</p>
        <p><strong>实际供货量：</strong>{{ directAllocationMaxSupply }}{{ directAllocationUnit }}</p>
        <p v-if="directAllocationOtherAllocated > 0" class="quota-info">
          <strong>其他供应商已分配：</strong>{{ directAllocationOtherAllocated.toFixed(2) }}{{ directAllocationUnit }}
        </p>
        <p class="quota-highlight">
          <strong>已分配总量：</strong>{{ directAllocationAllocatedTotal.toFixed(2) }}{{ directAllocationUnit }}
          <span v-if="directAllocationMaxSupply > 0" style="margin-left: 12px;" :style="{ color: directAllocationAllocatedTotal > directAllocationMaxSupply ? '#f04438' : '#12b76a' }">
            / 实际供货量: {{ directAllocationMaxSupply }}{{ directAllocationUnit }}
          </span>
        </p>
        <p class="allocation-tip">勾选门店并填写要货数量，总计不能超过实际供货量</p>

        <!-- 要货日期快捷选择 -->
        <div style="margin-top: 10px; display: flex; align-items: center; gap: 8px;">
          <span style="font-weight: 600; font-size: 13px;">要货日期：</span>
          <el-date-picker
              v-model="directAllocationDateRange"
              type="daterange"
              range-separator="至"
              start-placeholder="开始日期"
              end-placeholder="结束日期"
              :shortcuts="directAllocationDateShortcuts"
              size="small"
              style="width: 280px;"
              format="YYYY-MM-DD"
              value-format="YYYY-MM-DD"
          />
          <el-button type="primary" size="small" @click="reloadDirectAllocationDemand">查询</el-button>
        </div>

        <!-- 总需求超过最大供货量提示 -->
        <el-alert v-if="directAllocationDemandExceedsMaxSupply"
                  :title="`总要货需求 ${directAllocationTotalDemand.toFixed(2)} 超过实际供货量 ${directAllocationMaxSupply}`"
                  description="请调整各门店的要货数量，确保分配总量不超过实际供货量"
                  type="warning"
                  :closable="false"
                  style="margin-top: 8px"
        />
      </div>

      <el-table ref="directAllocationTableRef" :data="directAllocationStores" border style="width: 100%; margin-top: 16px;" max-height="400" @selection-change="handleDirectAllocationSelect">
        <el-table-column type="selection" width="50" align="center" :selectable="(row: StoreAllocationDraft) => !!row.storeId" />
        <el-table-column prop="storeName" label="门店名称" min-width="150" />
        <el-table-column label="要货数量" width="120" align="center">
          <template #default="{ row }">
            <span v-if="directAllocationDemandItems.find((d: DemandItem) => d.storeId === row.storeId)">
              {{ directAllocationDemandItems.find((d: DemandItem) => d.storeId === row.storeId)?.totalQuantity }}{{ directAllocationUnit }}
            </span>
            <span v-else style="color: #8a94a6;">-</span>
          </template>
        </el-table-column>
        <el-table-column label="采购数量" width="180">
          <template #default="{ row }">
            <el-input-number
                v-model="row.quantity"
                :min="0"
                :precision="2"
                size="small"
                style="width: 100%"
                :disabled="!row.checked"
            />
          </template>
        </el-table-column>
        <el-table-column label="小计" width="100" align="right">
          <template #default="{ row }">
            ¥{{ (row.quantity * (directAllocationUnitPrice || 0)).toFixed(2) }}
          </template>
        </el-table-column>
      </el-table>

      <!-- 无要货汇总提示 -->
      <el-alert v-if="directAllocationNoDemand"
                title="该商品暂无未询价的要货汇总数据"
                description="您可以在上方列表中手动勾选门店并填写要货数量"
                type="warning"
                :closable="false"
                style="margin-top: 12px"
      />

      <div class="allocation-validation" :class="{ error: directAllocationValidationError, success: !directAllocationValidationError }">
        <p v-if="directAllocationValidationError" class="error-message">{{ directAllocationValidationError }}</p>
        <p v-else-if="directAllocationAllocatedTotal > 0" class="success-message">分配数量正确</p>
      </div>
    </div>

    <template #footer>
      <el-button @click="visible = false">取消</el-button>
      <el-button v-permission="'inquiry:award'" type="success" @click="saveDirectAllocation" :disabled="!!directAllocationValidationError">保存并选中</el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { ref, computed, nextTick } from 'vue'
import { ElMessage } from 'element-plus'
import { inquiryApi } from '@/api'
import { useDict } from '@/utils/dict'
import type { DemandItem, DirectStoreQty, ProductInfo, Quote, QuoteItem, StoreAllocationDraft, StoreOption } from '../types'
import {
  getMaxSupplyQuantity,
  getAllocatedByOtherSuppliers,
  getProductUnitText,
  formatDateParam
} from './quoteCompareHelpers'

const props = defineProps<{
  quoteList: Quote[]
  productList: ProductInfo[]
  selectedItems: QuoteItem[]
  directStoreQuantities: DirectStoreQty[]
  storeList: StoreOption[]
  savePendingChanges: () => Promise<boolean>
  fetchStoreList: () => Promise<void>
}>()

const { getDictLabel } = useDict()

const visible = ref(false)
const directAllocationQuoteId = ref<number | null>(null)
const directAllocationProductId = ref<number | null>(null)
const directAllocationItemId = ref<number | null>(null)
/** 打开时对应的 AI 建议，保存并选中时带回做采纳回写；人工改选别的供应商则为空 */
const directAllocationAiTaskId = ref<number | null>(null)

/** 要货日期范围（默认今天），仅影响弹窗内要货汇总查询 */
const today = formatDateParam(new Date())
const directAllocationDateRange = ref<[string, string]>([today, today])
const directAllocationDateShortcuts = [
  { text: '今天', value: () => { const s = formatDateParam(new Date()); return [s, s] as [string, string] } },
  { text: '昨天', value: () => { const d = new Date(); d.setDate(d.getDate() - 1); const s = formatDateParam(d); return [s, s] as [string, string] } },
  { text: '本周', value: () => { const d = new Date(); const day = d.getDay() || 7; d.setDate(d.getDate() - day + 1); return [formatDateParam(d), formatDateParam(new Date())] as [string, string] } },
  { text: '本月', value: () => { const d = new Date(); return [formatDateParam(new Date(d.getFullYear(), d.getMonth(), 1)), formatDateParam(new Date())] as [string, string] } },
  { text: '本年', value: () => { const d = new Date(); return [formatDateParam(new Date(d.getFullYear(), 0, 1)), formatDateParam(new Date())] as [string, string] } },
]

/** 当前日期范围的 startDate/endDate */
const directAllocationDateParams = computed(() => {
  if (!directAllocationDateRange.value || directAllocationDateRange.value.length !== 2) return {}
  return {
    startDate: directAllocationDateRange.value[0],
    endDate: directAllocationDateRange.value[1],
  }
})

const directAllocationStores = ref<StoreAllocationDraft[]>([])

const directAllocationProductName = computed(() => {
  if (!directAllocationProductId.value) return ''
  return props.productList.find(p => p.id === directAllocationProductId.value)?.name || ''
})

const directAllocationSupplierName = computed(() => {
  if (!directAllocationQuoteId.value) return ''
  return props.quoteList.find(q => q.id === directAllocationQuoteId.value)?.supplierName || ''
})

const directAllocationUnit = computed(() => {
  if (!directAllocationProductId.value) return ''
  return getProductUnitText(getDictLabel, props.productList, directAllocationProductId.value)
})

const directAllocationMaxSupply = computed(() => {
  if (!directAllocationQuoteId.value || !directAllocationProductId.value) return 0
  return getMaxSupplyQuantity(props.quoteList, directAllocationQuoteId.value, directAllocationProductId.value)
})

const directAllocationUnitPrice = computed(() => {
  if (!directAllocationQuoteId.value || !directAllocationProductId.value) return 0
  const quote = props.quoteList.find(q => q.id === directAllocationQuoteId.value)
  const item = quote?.items?.find(i => i.productId === directAllocationProductId.value)
  return item?.unitPrice || 0
})

/** 其他供应商对同一商品已分配的数量 */
const directAllocationOtherAllocated = computed(() => {
  if (!directAllocationProductId.value || !directAllocationQuoteId.value) return 0
  return getAllocatedByOtherSuppliers(props.selectedItems, directAllocationProductId.value, directAllocationQuoteId.value)
})

const directAllocationAllocatedTotal = computed(() =>
    directAllocationStores.value
        .filter(s => s.checked && s.quantity > 0)
        .reduce((sum, s) => sum + (s.quantity || 0), 0))

/** 总要货需求（来自要货汇总） */
const directAllocationTotalDemand = computed(() =>
    directAllocationDemandItems.value.reduce((sum, d) => sum + (Number(d.totalQuantity) || 0), 0))

/** 总需求超过最大供货量时提示 */
const directAllocationDemandExceedsMaxSupply = computed(() => {
  const maxSupply = directAllocationMaxSupply.value
  const totalDemand = directAllocationTotalDemand.value
  return maxSupply > 0 && totalDemand > maxSupply
})

const directAllocationValidationError = computed(() => {
  const total = directAllocationAllocatedTotal.value
  const maxSupply = directAllocationMaxSupply.value
  if (maxSupply > 0 && total > maxSupply) {
    return `分配总量 ${total.toFixed(2)} 超过实际供货量 ${maxSupply}`
  }
  return ''
})

const handleDirectAllocationSelect = (selection: StoreAllocationDraft[]) => {
  const selectedIds = new Set(selection.map(s => s.storeId))
  directAllocationStores.value.forEach(s => {
    s.checked = selectedIds.has(s.storeId)
  })
}

const directAllocationDemandItems = ref<DemandItem[]>([])
const directAllocationNoDemand = ref(false)
const directAllocationTableRef = ref()

/** 按要货汇总组装弹窗门店行（已有分配优先回显） */
const buildAllocationRows = (demandItems: DemandItem[], quoteItemId: number) => {
  const existingAllocations = props.directStoreQuantities.filter(sq => sq.quoteItemId === quoteItemId)
  return demandItems.map(d => {
    const existing = existingAllocations.find(sq => sq.storeId === d.storeId)
    return {
      storeId: d.storeId,
      storeName: d.storeName || props.storeList.find(s => s.id === d.storeId)?.storeName || `门店${d.storeId}`,
      quantity: existing ? existing.quantity : Number(d.totalQuantity) || 0,
      checked: true
    }
  })
}

/** 同步 el-table 复选框选中状态 */
const syncTableSelection = async () => {
  await nextTick()
  if (directAllocationTableRef.value) {
    directAllocationStores.value.forEach(row => {
      if (row.checked) {
        directAllocationTableRef.value.toggleRowSelection(row, true)
      }
    })
  }
}

/** 打开弹窗：先落盘未保存的改动，再查询该商品的要货汇总 */
const open = async (quoteId: number, productId: number, aiTaskId?: number) => {
  if (!await props.savePendingChanges()) {
    return
  }

  directAllocationQuoteId.value = quoteId
  directAllocationProductId.value = productId
  directAllocationAiTaskId.value = aiTaskId ?? null

  const quote = props.quoteList.find(q => q.id === quoteId)
  const item = quote?.items?.find(i => i.productId === productId)
  if (!item) {
    ElMessage.error('未找到报价明细')
    return
  }
  directAllocationItemId.value = item.id

  // 门店列表用于门店名称回显
  await props.fetchStoreList()

  // 查询该商品的要货汇总明细（按门店合并，未询价）
  let demandItems: DemandItem[] = []
  try {
    const { startDate, endDate } = directAllocationDateParams.value
    const res = (await inquiryApi.getDemandItems(item.id, startDate, endDate)) as DemandItem[]
    demandItems = res || []
  } catch {
    demandItems = []
  }
  directAllocationDemandItems.value = demandItems
  directAllocationNoDemand.value = demandItems.length === 0

  directAllocationStores.value = buildAllocationRows(demandItems, item.id)
  visible.value = true
  await syncTableSelection()
}

const resetDirectAllocation = () => {
  directAllocationQuoteId.value = null
  directAllocationProductId.value = null
  directAllocationItemId.value = null
  directAllocationStores.value = []
}

/** 重新查询要货汇总（点击"查询"按钮时触发） */
const reloadDirectAllocationDemand = async () => {
  if (!directAllocationItemId.value) return
  try {
    const { startDate, endDate } = directAllocationDateParams.value
    const res = (await inquiryApi.getDemandItems(directAllocationItemId.value, startDate, endDate)) as DemandItem[]
    const demandItems = res || []
    directAllocationDemandItems.value = demandItems
    directAllocationNoDemand.value = demandItems.length === 0
    directAllocationStores.value = buildAllocationRows(demandItems, directAllocationItemId.value)
    await syncTableSelection()
  } catch {
    ElMessage.warning('重新查询要货汇总失败')
  }
}

/** 保存分配：同步门店要货数量、后端分配记录并标记中标 */
const saveDirectAllocation = async () => {
  if (directAllocationValidationError.value) {
    ElMessage.warning('分配数量不正确，无法保存')
    return
  }

  const validAllocations = directAllocationStores.value
      .filter(s => s.checked && s.quantity > 0)
      .map(s => ({
        storeId: s.storeId,
        storeName: s.storeName,
        quantity: s.quantity
      }))

  if (validAllocations.length === 0) {
    ElMessage.warning('请至少勾选一个门店并填写要货数量')
    return
  }

  const quoteId = directAllocationQuoteId.value!
  const productId = directAllocationProductId.value!
  const itemId = directAllocationItemId.value!

  //就地更新 directStoreQuantities（替换该报价明细的旧数据，保持数组引用不变）
  const kept = props.directStoreQuantities.filter(sq => sq.quoteItemId !== itemId)
  props.directStoreQuantities.splice(0, props.directStoreQuantities.length, ...kept)
  for (const alloc of validAllocations) {
    props.directStoreQuantities.push({
      quoteItemId: itemId,
      storeId: alloc.storeId,
      quantity: alloc.quantity
    })
  }

  //保存到后端（storeAllocations + 勾选门店对应的要货明细 ID）
  const demandItemIds: number[] = []
  validAllocations.forEach(alloc => {
    const demandItem = directAllocationDemandItems.value.find(d => d.storeId === alloc.storeId)
    if (demandItem && Array.isArray(demandItem.demandItemIds)) {
      demandItemIds.push(...demandItem.demandItemIds)
    }
  })
  try {
    await inquiryApi.updateQuoteItemStoreAllocation({
      quoteItemId: itemId,
      storeAllocations: validAllocations,
      demandItemIds: demandItemIds.length > 0 ? demandItemIds : undefined
    })
  } catch {
    ElMessage.warning('保存后端分配数据失败，前端数据已更新')
  }

  //标记该供应商中标，成功后再同步本地数据，避免前端状态领先于后端
  const quote = props.quoteList.find(q => q.id === quoteId)
  const item = quote?.items?.find(i => i.productId === productId)
  if (item) {
    const purchaseQty = validAllocations.reduce((sum, a) => sum + a.quantity, 0)

    try {
      await inquiryApi.selectQuote({
        quoteId: quoteId,
        productId: productId,
        purchaseQuantity: purchaseQty,
        aiTaskId: directAllocationAiTaskId.value ?? undefined
      })
    } catch {
      // 失败提示由请求拦截器统一弹出，保留弹窗让用户重试
      return
    }

    const existingIndex = props.selectedItems.findIndex(
        i => i.quoteId === quoteId && i.productId === productId
    )
    if (existingIndex >= 0) {
      props.selectedItems.splice(existingIndex, 1)
    }

    const selectedItem: QuoteItem = {
      ...item,
      purchaseQuantity: purchaseQty,
      maxSupplyQuantity: item.maxSupplyQuantity,
      storeAllocations: validAllocations
    }
    selectedItem.subtotal = purchaseQty * (item.unitPrice || 0)
    props.selectedItems.push(selectedItem)

    // 同步 quoteList 中报价明细，使对比表正确显示总价/小计
    item.status = '3'
    item.quantity = purchaseQty
    item.subtotal = purchaseQty * (item.unitPrice || 0)
    item.storeAllocations = validAllocations
    item.purchaseQuantity = purchaseQty

    const unitLabel = getDictLabel('product_unit', item.unit)
    ElMessage.success(`已选择 ${quote?.supplierName} 的报价，采购数量 ${purchaseQty}${unitLabel === '-' ? '' : unitLabel}`)
  }

  visible.value = false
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
