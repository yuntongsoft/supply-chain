/**
 * 采购异常类型统一映射
 *
 * 背景：提交页使用后端枚举（QUALITY_ISSUE / QUANTITY_SHORTAGE ...），但
 * 1. 字典表 abnormal_type 缺少 OVERDUE_PICKING / OVERDUE_SHIPPING 两项；
 * 2. 历史数据中存在旧枚举（QUALITY / SHORTAGE ...），字典查不到会直接显示原始值。
 * 这里集中提供「字典 → 内置枚举 → 旧值兜底」的翻译，供列表与详情共用。
 */
import { getDictLabel } from './dict'

/** 与后端 StatusEnum.AbnormalType 对齐的中文映射 */
export const ABNORMAL_TYPE_LABELS = {
  QUALITY_ISSUE: '质量问题',
  QUANTITY_SHORTAGE: '数量短缺',
  WRONG_PRODUCT: '错发商品',
  DELAY_DELIVERY: '延迟配送',
  OVERDUE_PICKING: '逾期未配货',
  OVERDUE_SHIPPING: '逾期未发货',
  PRICE_DISPUTE: '价格争议',
  OTHER: '其他异常',
  // 历史脏数据中的旧枚举
  QUALITY: '质量问题',
  SHORTAGE: '数量短缺',
  QUANTITY: '数量短缺',
  WRONG: '错发商品',
  DELAY: '延迟配送',
  OVERDUE: '逾期未发货',
  PRICE: '价格争议'
}

/**
 * 获取异常类型显示文案
 * @param {string} value 后端返回的 abnormalType
 * @returns {string} 中文文案，空值显示 —
 */
export function getAbnormalTypeLabel(value) {
  if (value === null || value === undefined || value === '') return '—'
  const dictLabel = getDictLabel('abnormal_type', value, '')
  if (dictLabel) return dictLabel
  return ABNORMAL_TYPE_LABELS[value] || String(value)
}
