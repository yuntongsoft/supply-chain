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
      
      // 检查缓存是否过期
      if (age < CACHE_EXPIRE_TIME) {
        console.log('[字典] 从本地存储恢复缓存，已缓存', Math.floor(age / 1000 / 60), '分钟')
        dictCache = cachedData
        dictLoaded = true
        return true
      } else {
        console.log('[字典] 本地缓存已过期，清除')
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
    console.log('[字典] 已保存到本地存储')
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
    console.log('[字典] 使用内存缓存数据')
    return dictCache
  }
  
  // ⭐ 尝试从本地存储恢复缓存
  if (loadFromStorage()) {
    console.log('[字典] 使用本地存储缓存')
    return dictCache
  }

  // 如果正在加载中，等待之前的请求完成
  if (loadingPromise) {
    console.log('[字典] 等待加载完成')
    return loadingPromise
  }

  // 开始加载
  loadingPromise = new Promise(async (resolve, reject) => {
    try {
      console.log('[字典] 开始从服务器加载...')
      const res = await request({
        url: '/api/admin/dict/all',
        method: 'GET'
      })

      if (res.code === 200 && res.data) {
        dictCache = res.data
        dictLoaded = true
        
        // ⭐ 保存到本地存储
        saveToStorage()
        
        console.log('[字典] 加载成功，分类数量:', Object.keys(dictCache).length)
        console.log('[字典] 分类列表:', Object.keys(dictCache))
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
 * 清空字典缓存（用于刷新或退出登录时）
 */
export function clearDictCache() {
  dictCache = {}
  dictLoaded = false
  loadingPromise = null
  
  // ⭐ 同时清除本地存储
  clearStorage()
  
  console.log('[字典] 缓存已清空（内存+本地存储）')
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
