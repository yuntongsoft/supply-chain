import type {
  EChartsOption,
  TooltipComponentOption,
  XAXisComponentOption,
  YAXisComponentOption
} from 'echarts'

/**
 * 看板图表的共用样式片段。
 * 色板与 StatCard 的语义色是同一套（主色=进行中、青=资产、绿=正向、橙=待处理、红=异常、靛=分类），
 * 否则同一份数据在卡片和图里显示成两种颜色，读者没法把图和卡片对上。
 */
export const CHART_COLORS = [
  '#006be6',
  '#3cc4b1',
  '#12b76a',
  '#f79009',
  '#f04438',
  '#6172f3',
  '#8a94a6'
]

export const CHART_TEXT = '#5c6679'
export const CHART_GRID = '#e4e7ee'

/** 系统要求「减少动效」时关掉图表动画：过渡对这部分用户是干扰而不是反馈 */
const reducedMotion =
  typeof window !== 'undefined' &&
  !!window.matchMedia &&
  window.matchMedia('(prefers-reduced-motion: reduce)').matches

/** 铺在每张图 option 首位：色板、字体与动画时长在此归一 */
export const chartBase = (): EChartsOption => ({
  color: CHART_COLORS,
  animationDuration: reducedMotion ? 0 : 480,
  animationDurationUpdate: reducedMotion ? 0 : 320,
  animationEasing: 'cubicOut',
  textStyle: {
    fontFamily: "'PingFang SC', 'Microsoft YaHei', 'Helvetica Neue', Helvetica, Arial, sans-serif",
    color: CHART_TEXT
  }
})

/** 轴触发浮层的统一外观；数值怎么读由调用方的 formatter 决定 */
export const chartTooltip = (): TooltipComponentOption => ({
  trigger: 'axis',
  backgroundColor: 'rgba(27, 34, 51, 0.92)',
  borderWidth: 0,
  padding: [8, 12],
  textStyle: { color: '#ffffff', fontSize: 12 },
  axisPointer: { type: 'line', lineStyle: { color: '#c6ccd8', type: 'dashed' } }
})

/**
 * 类目轴：只留一条基线，网格线让给数值轴，避免一张图里三套横线。
 * 带柱的图必须 boundaryGap:true，否则刻度落在网格线上，首尾两根柱会被边界切掉半根
 */
export const categoryAxis = (data: string[], withBar = false): XAXisComponentOption => ({
  type: 'category',
  data,
  boundaryGap: withBar,
  axisLine: { lineStyle: { color: CHART_GRID } },
  axisTick: { show: false },
  axisLabel: { color: CHART_TEXT, fontSize: 12, hideOverlap: true }
})

/**
 * 数值轴的可选样式。这里刻意只开四个口子：
 * 直接把 echarts 的轴选项透传进来的话，它的联合类型会把调用方逼成一堆断言。
 */
export interface ValueAxisStyle {
  /** 横向虚线网格，副轴一般关掉，只留主轴的刻度感 */
  grid?: boolean
  /** 刻度最小间隔，单量轴传 1 避免出现 0.5 单 */
  minInterval?: number
  /** 刻度文本 */
  formatter?: (value: number) => string
}

export const valueAxis = (name: string, style: ValueAxisStyle = {}): YAXisComponentOption => ({
  type: 'value',
  name,
  nameTextStyle: { color: '#8a94a6', fontSize: 11, padding: [0, 0, 6, 0] },
  axisLine: { show: false },
  axisTick: { show: false },
  splitLine: { show: style.grid !== false, lineStyle: { color: CHART_GRID, type: 'dashed' } },
  minInterval: style.minInterval,
  axisLabel: { color: CHART_TEXT, fontSize: 12, formatter: style.formatter }
})

/**
 * 金额数值轴：整轴只做一次「按万元读」的判定，轴名与刻度一起翻。
 * 逐点判定会在轴上出现「1 / 2 / 2.5万」这种混读，刻度就失去了比较的意义。
 */
export const moneyAxis = (maxValue: number): YAXisComponentOption => {
  const byWan = maxValue >= 10000
  return valueAxis(byWan ? '金额(万元)' : '金额(元)', {
    formatter: (value: number) => {
      if (!Number.isFinite(value) || value === 0) return '0'
      if (!byWan) return value.toLocaleString('zh-CN', { maximumFractionDigits: 0 })
      return (value / 10000).toLocaleString('zh-CN', { maximumFractionDigits: 1 })
    }
  })
}
