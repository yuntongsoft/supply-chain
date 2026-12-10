/**
 * 金额/数值展示工具
 * 价格表、调价单、客户管理等价格语境统一口径：`¥` + 两位小数，空值统一破折号，
 * 避免同一模块内出现 `2.5`、`¥2.50`、`-99.99` 三种写法。
 */

/** 金额格式化：null/undefined/空串/非数字统一返回破折号，其余保留两位小数、千分位并加 ¥ */
export const formatMoney = (value?: number | string | null): string => {
  if (value === null || value === undefined || value === '') return '—'
  const num = Number(value)
  if (!Number.isFinite(num)) return '—'
  return `¥${num.toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`
}

/**
 * 大额金额的卡片写法：≥1 万元折算为「x.x 万元」，万元以下仍走 formatMoney，
 * 保证卡片与列表的金额口径一致。
 */
export const formatMoneyWan = (value?: number | string | null): string => {
  if (value === null || value === undefined || value === '') return '—'
  const num = Number(value)
  if (!Number.isFinite(num)) return '—'
  if (Math.abs(num) < 10000) return formatMoney(num)
  return `¥${(num / 10000).toLocaleString('zh-CN', { minimumFractionDigits: 1, maximumFractionDigits: 2 })}万`
}

/** 单价（进价、售价、成本价）落库精度 4 位，展示保留 2~4 位，避免 9.1234 被截成 9.12 */
export const formatUnitPrice = (value?: number | string | null): string => {
  if (value === null || value === undefined || value === '') return '—'
  const num = Number(value)
  if (!Number.isFinite(num)) return '—'
  return `¥${num.toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 4 })}`
}

/** 是否可解析为有限数字（调用方需要基于数值做异常判断时复用） */
export const isFiniteNumber = (value?: number | string | null): boolean => {
  if (value === null || value === undefined || value === '') return false
  return Number.isFinite(Number(value))
}

/**
 * 数量展示：整数量不带小数，称重数量保留两位并去尾零（10.50 → 10.5）。
 * 商品单位不统一（斤/箱/罐），只能逐行使用，不同商品的数量不可相加后再展示。
 */
export const formatQty = (value?: number | string | null): string => {
  if (value === null || value === undefined || value === '') return '-'
  const num = Number(value)
  if (!Number.isFinite(num)) return '-'
  return num.toFixed(2).replace(/\.?0+$/, '')
}
