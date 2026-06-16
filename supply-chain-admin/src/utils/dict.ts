import { useDictStore } from '@/store'

export function useDict() {
  const dictStore = useDictStore()

  const getDictLabel = (categoryCode: string, itemValue: string): string => {
    return dictStore.getItemLabel(categoryCode, itemValue)||'-'
  }

  const getDictItems = (categoryCode: string) => {
    return dictStore.getItems(categoryCode)
  }

  const loadDict = async () => {
    await dictStore.loadAllDict()
  }

  return {
    getDictLabel,
    getDictItems,
    loadDict,
    dictMap: dictStore.dictMap,
    dictLoaded: dictStore.loaded,
  }
}
