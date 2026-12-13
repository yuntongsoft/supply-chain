/**
 * 门店库存选择面板的商品合并工具
 *
 * 库存接口按批次返回，一行一个批次；出库、销售、调拨、抽盘都按商品登记，
 * 直接拿批次行的可用量会把用户卡在单个批次的量上，需要先按商品合并。
 */

/** 同一页里的批次行按商品合并，可用量相加 */
export function mergeInventoryByProduct(records) {
  const merged = new Map()
  for (const row of records) {
    const existing = merged.get(row.productId)
    if (existing) {
      existing.availableQty = Number(existing.availableQty || 0) + Number(row.availableQty || 0)
    } else {
      merged.set(row.productId, { ...row })
    }
  }
  return Array.from(merged.values())
}

/** 跨页追加时，已在列表里的商品继续累加可用量 */
export function appendInventoryRows(rows, records) {
  for (const row of records) {
    const existing = rows.find(item => item.productId === row.productId)
    if (existing) {
      existing.availableQty = Number(existing.availableQty || 0) + Number(row.availableQty || 0)
    } else {
      rows.push(row)
    }
  }
  return rows
}
