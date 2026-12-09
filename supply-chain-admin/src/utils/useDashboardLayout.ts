import { computed, ref, watch } from 'vue'

/** 看板上可独立显隐的内容块，顺序即页面渲染顺序 */
export type DashboardSection =
  | 'stats:purchase'
  | 'stats:wms'
  | 'stats:sales'
  | 'trend'
  | 'category'
  | 'pending'

export const DASHBOARD_SECTIONS: Array<{ key: DashboardSection; label: string }> = [
  { key: 'stats:purchase', label: '采购待办' },
  { key: 'stats:wms', label: '仓储积压' },
  { key: 'stats:sales', label: '销售毛利' },
  { key: 'trend', label: '采购趋势' },
  { key: 'category', label: '品类占比' },
  { key: 'pending', label: '待办清单' }
]

/** 预设只决定「看哪几块」，不改时间区间——区间是每次要看的东西，预设是谁的岗位习惯 */
export const DASHBOARD_PRESETS: Array<{ label: string; sections: DashboardSection[] }> = [
  { label: '全部', sections: DASHBOARD_SECTIONS.map((item) => item.key) },
  { label: '采购为主', sections: ['stats:purchase', 'trend', 'category', 'pending'] },
  { label: '仓储为主', sections: ['stats:wms', 'pending'] },
  { label: '精简', sections: ['stats:purchase', 'stats:sales', 'pending'] }
]

/** 按登录账号分开：同一个浏览器常有人共用总账和采购两个账号 */
const storageKey = () => `sc.dashboard.layout.${localStorage.getItem('username') || 'anonymous'}`

const ALL_KEYS = DASHBOARD_SECTIONS.map((item) => item.key)

/** 只认已知的区块键：旧版本存下的键在功能下线后会永久隐藏一块空白 */
const readHidden = (): DashboardSection[] => {
  try {
    const raw = localStorage.getItem(storageKey())
    if (!raw) return []
    const parsed = JSON.parse(raw)
    if (!Array.isArray(parsed)) return []
    return parsed.filter((key): key is DashboardSection => ALL_KEYS.includes(key))
  } catch {
    return []
  }
}

export function useDashboardLayout() {
  const hidden = ref<DashboardSection[]>(readHidden())

  const isVisible = (key: DashboardSection) => !hidden.value.includes(key)

  const visibleSections = computed(() => ALL_KEYS.filter(isVisible))

  const matchedPreset = computed(() => {
    const current = visibleSections.value
    const hit = DASHBOARD_PRESETS.find(
      (preset) =>
        preset.sections.length === current.length &&
        preset.sections.every((key) => current.includes(key))
    )
    return hit?.label ?? ''
  })

  /** 返回 false 表示这次点击被拒绝（只剩一块时不再往下收） */
  const toggle = (key: DashboardSection): boolean => {
    if (isVisible(key)) {
      if (visibleSections.value.length <= 1) return false
      hidden.value = [...hidden.value, key]
      return true
    }
    hidden.value = hidden.value.filter((item) => item !== key)
    return true
  }

  const applyPreset = (label: string) => {
    const preset = DASHBOARD_PRESETS.find((item) => item.label === label)
    if (!preset) return
    hidden.value = ALL_KEYS.filter((key) => !preset.sections.includes(key))
  }

  watch(hidden, () => {
    try {
      localStorage.setItem(storageKey(), JSON.stringify(hidden.value))
    } catch {
      // 隐私模式下写入被拒：布局偏好丢了不影响看板可用，不打断操作
    }
  })

  return { hidden, isVisible, visibleSections, matchedPreset, toggle, applyPreset }
}
