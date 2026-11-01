import { defineStore } from 'pinia'
import { dictApi } from '@/api'

interface DictItem {
  itemLabel: string
  itemValue: string
  itemCode: string
  sortOrder: number
  status: number
}

const STORAGE_KEY = 'scm_dict_data'

// 本地缓存 10 分钟，与后端 Redis TTL 对齐，避免字典修改后长期使用脏数据
const DICT_STORAGE_TTL = 10 * 60 * 1000

// 从 localStorage 读取字典数据（带 TTL，过期视为无缓存）
const loadFromStorage = (): Record<string, DictItem[]> => {
  try {
    const stored = localStorage.getItem(STORAGE_KEY)
    if (stored) {
      const parsed = JSON.parse(stored)
      // 兼容旧版本直接存 dictMap 的结构
      const data = parsed && parsed.data ? parsed.data : parsed
      const savedAt = parsed && typeof parsed.savedAt === 'number' ? parsed.savedAt : 0
      if (data && Object.keys(data).length > 0) {
        if (savedAt > 0 && Date.now() - savedAt > DICT_STORAGE_TTL) {
          clearStorage()
          return {}
        }
        return data
      }
    }
  } catch (e) {
    console.error('[字典] 读取本地存储失败:', e)
  }
  return {}
}

// 保存字典数据到 localStorage
const saveToStorage = (dictMap: Record<string, DictItem[]>) => {
  try {
    localStorage.setItem(STORAGE_KEY, JSON.stringify({ data: dictMap, savedAt: Date.now() }))
  } catch (e) {
    console.error('[字典] 保存本地存储失败:', e)
  }
}

// 清除本地存储
const clearStorage = () => {
  try {
    localStorage.removeItem(STORAGE_KEY)
  } catch (e) {
    console.error('[字典] 清除本地存储失败:', e)
  }
}

/**
 * 并发共享请求：多个调用方同时触发 loadAllDict 时复用同一个 Promise，
 * 后来的调用方等待首个请求完成，避免首屏拿到空字典而回退显示裸码。
 */
let inflightLoad: Promise<void> | null = null

export const useDictStore = defineStore('dict', {
  state: () => ({
    dictMap: loadFromStorage(),
    loaded: false,
    loading: false,
    // 内存字典的加载时间：用于 TTL 失效，避免 loaded 一旦置 true 就永不过期
    loadedAt: 0,
  }),
  getters: {
    getDictItems: (state) => (categoryCode: string): DictItem[] => {
      return state.dictMap[categoryCode] || []
    },
    getItemLabel: (state) => (categoryCode: string, itemValue: string): string => {
      const items = state.dictMap[categoryCode] || []
      // itemValue 存在重复（product_unit 的 PIECE 有 4 项），
      // 必须先按唯一的 itemCode 精确匹配，未命中再回落 itemValue，
      // 否则「PIECE」会被第一条同值项翻译成「瓶」
      const byCode = items.find(i => i.itemCode === itemValue)
      const item = byCode || items.find(i => i.itemValue === itemValue)
      return item?.itemLabel || itemValue || ''
    },
    getItemValue: (state) => (categoryCode: string, label: string): string => {
      const items = state.dictMap[categoryCode] || []
      const item = items.find(i => i.itemLabel === label)
      return item?.itemCode || item?.itemValue || label || ''
    },
  },
  actions: {
    async loadAllDict() {
      // 已加载且未超过 TTL：直接复用内存字典
      if (this.loaded && Object.keys(this.dictMap).length > 0
          && this.loadedAt > 0 && Date.now() - this.loadedAt < DICT_STORAGE_TTL) {
        return
      }
      // 并发调用复用同一个请求，避免第二个调用方在 loading 期间直接返回、首屏拿空字典
      if (inflightLoad) {
        return inflightLoad
      }

      inflightLoad = (async () => {
        // 本地存储仍有效时先用缓存渲染，再用接口结果覆盖
        const localData = loadFromStorage()
        if (Object.keys(localData).length > 0) {
          this.dictMap = localData
          this.loaded = true
          this.loadedAt = Date.now()
        }

        this.loading = true
        try {
          const res = await dictApi.getAllDict()
          // request 封装未声明响应体泛型，这里显式收敛为字典映射
          this.dictMap = (res as unknown as Record<string, DictItem[]>) || {}
          this.loaded = true
          this.loadedAt = Date.now()
          saveToStorage(this.dictMap)
        } catch (error) {
          console.error('[字典] 加载失败:', error)
          // 加载失败时，如果本地有数据则继续使用
          if (Object.keys(this.dictMap).length === 0) {
            this.dictMap = {}
            this.loaded = false
            this.loadedAt = 0
          }
        } finally {
          this.loading = false
          inflightLoad = null
        }
      })()
      return inflightLoad
    },
    
    /**
     * 清空字典缓存（退出登录时调用）
     */
    clearDictCache() {
      this.dictMap = {}
      this.loaded = false
      this.loading = false
      this.loadedAt = 0
      inflightLoad = null
      clearStorage()
    },
    
    getItems(categoryCode: string) {
      return this.dictMap[categoryCode] || []
    },
    
    translate(categoryCode: string, itemCode: string) {
      return this.getItemLabel(categoryCode, itemCode)
    },
  },
})
