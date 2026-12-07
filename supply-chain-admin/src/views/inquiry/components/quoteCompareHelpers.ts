/**
 * 询价环节的共享查询函数。
 * 对比弹窗的壳（QuoteCompareDialog）、门店分配弹窗与两个建单弹窗共用同一套实现，入参为数据源，避免各自复制。
 */
import type { ProductInfo, Quote, QuoteItem, StoreAllocation } from '../types'

/** 评标环节的 task_type，与后端 AiTaskType.BID_EVALUATION 的 code 一致；建议面板与比价报告共用 */
export const AI_BID_EVALUATION_TASK = 'bid_evaluation'

/**
 * 按名单勾选供应商表：名单里的家可能压根不在当前列表（绑定还在但供应商已禁用，或被关键词过滤掉），
 * 这类勾不上也不假装勾上，只把家数还给调用方去提示。
 */
export function tickShortlistSuppliers<T extends { id: number }>(
  table: { toggleRowSelection: (row: T, selected: boolean) => void } | null | undefined,
  rows: T[],
  picked: T[],
  supplierIds: number[]
): number {
  let missing = 0
  supplierIds.forEach((id) => {
    const row = rows.find((item) => item.id === id)
    if (!row) {
      missing += 1
    } else if (!picked.some((item) => item.id === id)) {
      table?.toggleRowSelection(row, true)
    }
  })
  return missing
}

/** 实际供货量（优先）→ 最大供货量 → 0 */
export function getMaxSupplyQuantity(quoteList: Quote[], quoteId: number, productId: number): number {
  const quote = quoteList.find(q => q.id === quoteId)
  const item = quote?.items?.find(i => i.productId === productId)
  return item?.actualSupplyQuantity ?? item?.maxSupplyQuantity ?? 0
}

/** 商品需求总量（询价单原始需求，聚合于商品标签数据） */
export function getProductTotalDemand(productList: ProductInfo[], productId: number | null): number {
  if (!productId) return 0
  return productList.find(p => p.id === productId)?.totalQuantity || 0
}

/** 同商品已被其他供应商占用的分配量 */
export function getAllocatedByOtherSuppliers(
  selectedItems: QuoteItem[],
  productId: number | null,
  excludeQuoteId?: number
): number {
  if (!productId) return 0
  return selectedItems
      .filter(item => item.productId === productId && (!excludeQuoteId || item.quoteId !== excludeQuoteId))
      .reduce((sum, item) => sum + (item.purchaseQuantity || item.quantity || 0), 0)
}

/** 剩余可分配量 = 商品总需求 − 其他供应商已占用 */
export function getRemainingAllocatableQuantity(
  selectedItems: QuoteItem[],
  productList: ProductInfo[],
  productId: number | null,
  excludeQuoteId?: number
): number {
  const totalDemand = getProductTotalDemand(productList, productId)
  const allocatedByOthers = getAllocatedByOtherSuppliers(selectedItems, productId, excludeQuoteId)
  return Math.max(0, totalDemand - allocatedByOthers)
}

/** 商品单位（字典翻译后） */
export function getProductUnitText(
  getDictLabel: (type: string, value: string, fallback?: string) => string,
  productList: ProductInfo[],
  productId: number
): string {
  const label = getDictLabel('product_unit', productList.find(p => p.id === productId)?.unit || '')
  // 单位缺失时返回空串，避免数量拼接成「20-」
  return label === '-' ? '' : label
}

/** 按门店合并门店分配行（同门店的数量与要货量累加） */
export function mergeStoreAllocationsByStore(allocations: StoreAllocation[]): StoreAllocation[] {
  const storeMap = new Map<number, StoreAllocation>()
  allocations.forEach(alloc => {
    const existing = storeMap.get(alloc.storeId)
    if (existing) {
      existing.quantity += alloc.quantity
      if (alloc.demandQuantity) {
        existing.demandQuantity = (existing.demandQuantity || 0) + alloc.demandQuantity
      }
    } else {
      storeMap.set(alloc.storeId, {
        storeId: alloc.storeId,
        storeName: alloc.storeName,
        demandQuantity: alloc.demandQuantity || 0,
        quantity: alloc.quantity
      })
    }
  })
  return Array.from(storeMap.values())
}

/** 日期格式化为 YYYY-MM-DD（用于要货查询参数） */
export function formatDateParam(d: Date): string {
  const y = d.getFullYear()
  const m = String(d.getMonth() + 1).padStart(2, '0')
  const day = String(d.getDate()).padStart(2, '0')
  return `${y}-${m}-${day}`
}
