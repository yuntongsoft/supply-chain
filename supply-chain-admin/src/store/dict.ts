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

// 从 localStorage 读取字典数据
const loadFromStorage = (): Record<string, DictItem[]> => {
  try {
    const stored = localStorage.getItem(STORAGE_KEY)
    if (stored) {
      const data = JSON.parse(stored)
      if (data && Object.keys(data).length > 0) {
        console.log('[字典] 从本地存储恢复数据，分类数量:', Object.keys(data).length)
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
    localStorage.setItem(STORAGE_KEY, JSON.stringify(dictMap))
    console.log('[字典] 已保存到本地存储')
  } catch (e) {
    console.error('[字典] 保存本地存储失败:', e)
  }
}

// 清除本地存储
const clearStorage = () => {
  try {
    localStorage.removeItem(STORAGE_KEY)
    console.log('[字典] 已清除本地存储')
  } catch (e) {
    console.error('[字典] 清除本地存储失败:', e)
  }
}

export const useDictStore = defineStore('dict', {
  state: () => ({
    dictMap: loadFromStorage(),
    loaded: false,
    loading: false,
  }),
  getters: {
    getDictItems: (state) => (categoryCode: string): DictItem[] => {
      return state.dictMap[categoryCode] || []
    },
    getItemLabel: (state) => (categoryCode: string, itemValue: string): string => {
      const items = state.dictMap[categoryCode] || []
      const item = items.find(i => i.itemCode === itemValue || i.itemValue === itemValue)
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
      // 如果已经加载过且有数据，直接返回
      if (this.loaded && Object.keys(this.dictMap).length > 0) {
        console.log('[字典] 使用缓存数据')
        return
      }
      
      // 如果本地存储有数据，先使用本地数据
      const localData = loadFromStorage()
      if (Object.keys(localData).length > 0) {
        this.dictMap = localData
        this.loaded = true
        console.log('[字典] 使用本地存储数据')
      }
      
      // 如果正在加载中，等待完成
      if (this.loading) {
        console.log('[字典] 等待加载完成')
        return
      }
      
      this.loading = true
      console.log('[字典] 开始从服务器加载...')
      
      try {
        const res = await dictApi.getAllDict()
        this.dictMap = res || {}
        this.loaded = true
        // 保存到本地存储
        saveToStorage(this.dictMap)
        console.log('[字典] 加载成功，分类数量:', Object.keys(this.dictMap).length)
        console.log('[字典] 分类列表:', Object.keys(this.dictMap))
      } catch (error) {
        console.error('[字典] 加载失败:', error)
        // 加载失败时，如果本地有数据则继续使用
        if (Object.keys(this.dictMap).length === 0) {
          this.dictMap = {}
          this.loaded = false
        }
      } finally {
        this.loading = false
      }
    },
    
    /**
     * 清空字典缓存（退出登录时调用）
     */
    clearDictCache() {
      this.dictMap = {}
      this.loaded = false
      this.loading = false
      clearStorage()
      console.log('[字典] 缓存已清空')
    },
    
    getItems(categoryCode: string) {
      return this.dictMap[categoryCode] || []
    },
    
    translate(categoryCode: string, itemCode: string) {
      return this.getItemLabel(categoryCode, itemCode)
    },
  },
})
