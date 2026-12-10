/**
 * 小程序端字典管理工具类
 * 用于从后端获取和管理数据字典
 */
import request from './request'

// 本地存储键名
const DICT_CACHE_KEY = 'scm_dict_cache'
const DICT_TIMESTAMP_KEY = 'scm_dict_timestamp'
const CACHE_EXPIRE_TIME = 24 * 60 * 60 * 1000 // 缓存有效期24小时

// 内存缓存（快速访问）
let dictCache = {}
let dictLoaded = false
let loadingPromise = null

/**
 * 从本地存储加载缓存
 */
function loadFromStorage() {
  try {
    const cachedData = uni.getStorageSync(DICT_CACHE_KEY)
    const timestamp = uni.getStorageSync(DICT_TIMESTAMP_KEY)
    
    if (cachedData && timestamp) {
      const now = Date.now()
      const age = now - timestamp
      
      if (age < CACHE_EXPIRE_TIME) {
        dictCache = cachedData
        dictLoaded = true
        return true
      } else {
        clearStorage()
      }
    }
  } catch (error) {
    console.error('[字典] 读取本地缓存失败:', error)
  }
  return false
}

/**
 * 保存字典到本地存储
 */
function saveToStorage() {
  try {
    uni.setStorageSync(DICT_CACHE_KEY, dictCache)
    uni.setStorageSync(DICT_TIMESTAMP_KEY, Date.now())
  } catch (error) {
    console.error('[字典] 保存到本地存储失败:', error)
  }
}

/**
 * 清除本地存储
 */
function clearStorage() {
  try {
    uni.removeStorageSync(DICT_CACHE_KEY)
    uni.removeStorageSync(DICT_TIMESTAMP_KEY)
  } catch (error) {
    console.error('[字典] 清除本地存储失败:', error)
  }
}

/**
 * 加载所有字典数据
 * @returns {Promise<Object>} 字典数据
 */
export async function loadAllDict() {
  // 如果已经加载过，直接返回缓存
  if (dictLoaded && Object.keys(dictCache).length > 0) {
    return dictCache
  }
  
  // 尝试从本地存储恢复缓存
  if (loadFromStorage()) {
    return dictCache
  }

  // 如果正在加载中，等待之前的请求完成
  if (loadingPromise) {
    return loadingPromise
  }

  // 开始加载
  loadingPromise = new Promise(async (resolve, reject) => {
    try {
      const res = await request({
        url: '/api/admin/dict/all',
        method: 'GET'
      })

      if (res.code === 200 && res.data) {
        dictCache = res.data
        dictLoaded = true
        
        saveToStorage()
        
        resolve(dictCache)
      } else {
        console.error('[字典] 加载失败:', res.msg)
        reject(new Error(res.msg || '字典加载失败'))
      }
    } catch (error) {
      console.error('[字典] 加载异常:', error)
      reject(error)
    } finally {
      loadingPromise = null
    }
  })

  return loadingPromise
}

/**
 * 根据分类编码和值获取标签
 * @param {string} categoryCode - 字典分类编码
 * @param {string|number} value - 字典项值
 * @param {string} defaultLabel - 默认标签（找不到时返回）
 * @returns {string} 字典项标签
 *
 * 注意：未命中时返回 defaultLabel，默认值是「未知」。
 * 调用方除非确实要展示「未知」，否则应显式传原值兜底（getDictLabel(code, value, value)）：
 * 否则同一份没被翻译的值，在别的页面显示原码、在这个页面显示「未知」，
 * 线上排查时完全看不出到底存了什么。
 */
export function getDictLabel(categoryCode, value, defaultLabel = '未知') {
  if (!value && value !== 0) {
    return defaultLabel
  }

  const items = dictCache[categoryCode] || []
  const valueStr = String(value)

  // 优先匹配 itemValue，其次匹配 itemCode
  const item = items.find(i => 
    i.itemValue === valueStr || 
    i.itemCode === valueStr
  )

  return item?.itemLabel || defaultLabel
}

/**
 * 获取字典项列表
 * @param {string} categoryCode - 字典分类编码
 * @returns {Array} 字典项数组
 */
export function getDictItems(categoryCode) {
  return dictCache[categoryCode] || []
}

/**
 * 根据标签获取值
 * @param {string} categoryCode - 字典分类编码
 * @param {string} label - 字典项标签
 * @returns {string|null} 字典项值
 */
export function getDictValue(categoryCode, label) {
  const items = dictCache[categoryCode] || []
  const item = items.find(i => i.itemLabel === label)
  return item?.itemValue || item?.itemCode || null
}

/**
 * 商品单位字典缺项时的内置中文兜底，避免 CAN/CATTY 等英文码直出到界面上
 */
const UNIT_FALLBACK = {
  CAN: '罐',
  TIN: '罐',
  BOTTLE: '瓶',
  BOX: '箱',
  CASE: '盒',
  BAG: '袋',
  BUCKET: '桶',
  BARREL: '桶',
  PACK: '包',
  PIECE: '件',
  PCS: '件',
  TRAY: '盘',
  ROLL: '卷',
  CATTY: '斤',
  KG: 'kg',
  G: 'g',
  BOWL: '盆',
  PORTION: '份'
}

/**
 * 统一的商品单位展示
 * 字典命中优先；未命中时用内置中文兜底；仍无法识别才回落原码；
 * 空值返回空串，不能落到 getDictLabel 默认的「未知」。
 * @param {string} unitCode - 单位码（如 CAN/BOTTLE）
 * @param {string} defaultLabel - 保底文案（默认空串）
 * @returns {string}
 */
export function getUnitLabel(unitCode, defaultLabel = '') {
  if (unitCode === null || unitCode === undefined || unitCode === '') return ''
  const label = getDictLabel('product_unit', unitCode, '')
  if (label) return label
  const key = String(unitCode).trim().toUpperCase()
  if (UNIT_FALLBACK[key]) return UNIT_FALLBACK[key]
  return defaultLabel ? defaultLabel : String(unitCode)
}

/**
 * 数量展示去尾零（2400.00 → 2400），避免拼出「2400.00件」
 * @param {number|string} value - 数量
 * @returns {string}
 */
export function formatQty(value) {
  if (value === null || value === undefined || value === '') return '-'
  const num = Number(value)
  if (!isFinite(num)) return String(value)
  return String(parseFloat(num.toFixed(3)))
}

/**
 * 单价展示保留 2~4 位：单价列落库 4 位，采购员调价后的 8.5721 若显示成 8.57，
 * 供应商就按 ¥8.57 发货而账单是 ¥8.5721。金额与数量不要用它。
 * @param {number|string} value - 单价
 * @param {string} fallback - 空值占位
 * @returns {string}
 */
export function formatUnitPrice(value, fallback = '-') {
  if (value === null || value === undefined || value === '') return fallback
  const num = Number(value)
  if (!isFinite(num)) return String(value)
  const text = num.toFixed(4).replace(/0+$/, '').replace(/\.$/, '')
  if (!text.includes('.')) return `${text}.00`
  return text.split('.')[1].length === 1 ? `${text}0` : text
}

/**
 * 清空字典缓存（用于刷新或退出登录时）
 */
export function clearDictCache() {
  dictCache = {}
  dictLoaded = false
  loadingPromise = null
  
  // 同时清除本地存储
  clearStorage()
  
}

/**
 * 检查字典是否已加载
 * @returns {boolean}
 */
export function isDictLoaded() {
  return dictLoaded
}

/**
 * 获取字典加载状态
 * @returns {boolean}
 */
export function isDictLoading() {
  return loadingPromise !== null
}

/**
 * 批量转换字典值
 * @param {string} categoryCode - 字典分类编码
 * @param {Array} values - 需要转换的值数组
 * @returns {Object} 映射对象 { value: label }
 */
export function batchTranslate(categoryCode, values) {
  const result = {}
  values.forEach(value => {
    result[value] = getDictLabel(categoryCode, value)
  })
  return result
}

/**
 * 获取字典项的额外属性（如颜色、图标等）
 * @param {string} categoryCode - 字典分类编码
 * @param {string|number} value - 字典项值
 * @returns {Object|null} 字典项完整信息
 */
export function getDictItemInfo(categoryCode, value) {
  const items = dictCache[categoryCode] || []
  const valueStr = String(value)
  return items.find(i => 
    i.itemValue === valueStr || 
    i.itemCode === valueStr
  ) || null
}
