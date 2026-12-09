<template>
  <div class="dashboard">
    <PageHeader
      title="运营看板"
      description="今天要动手的单据与这段时间的经营结果。卡片数字与它下钻过去的列表页同源，点卡片即可处理"
    >
      <template #extra>
        <LayoutSettings
          :sections="DASHBOARD_SECTIONS"
          :presets="DASHBOARD_PRESETS"
          :visible-keys="visibleSections"
          :matched-preset="matchedPreset"
          @toggle="onToggleSection"
          @preset="applyPreset"
        />
      </template>
    </PageHeader>

    <FilterBar>
      <el-radio-group v-model="timeRange" @change="handleRangeChange">
        <el-radio-button value="week">近 7 天</el-radio-button>
        <el-radio-button value="month">本月</el-radio-button>
        <el-radio-button value="quarter">本季度</el-radio-button>
        <el-radio-button value="year">本年</el-radio-button>
        <el-radio-button value="custom">自定义</el-radio-button>
      </el-radio-group>
      <el-date-picker
        v-if="timeRange === 'custom'"
        v-model="dateRange"
        type="daterange"
        range-separator="至"
        start-placeholder="开始日期"
        end-placeholder="结束日期"
        style="width: 260px"
        @change="fetchData"
      />
      <template #extra>
        <span v-if="windowLabel" class="window-hint">统计区间 {{ windowLabel }}</span>
        <el-button :loading="loading" @click="fetchData">刷新</el-button>
      </template>
    </FilterBar>

    <el-alert
      v-if="loadError"
      type="error"
      show-icon
      :closable="false"
      class="board-alert"
      title="看板数据没有加载上来"
      description="这次请求没有成功，下面的空白不是业务结果。请检查后端服务后重试。"
    />

    <ContentCard v-if="hasStats" class="board-section">
      <el-tabs v-model="activeGroup">
        <el-tab-pane
          v-for="group in statGroups"
          :key="group.group"
          :label="group.label"
          :name="group.group"
        >
          <p class="scope-hint">{{ group.hint }}</p>
          <el-row :gutter="16" class="stat-row">
            <el-col
              v-for="card in group.cards"
              :key="card.type"
              :xs="12"
              :sm="8"
              :md="6"
              :lg="4"
            >
              <StatCard
                :label="card.label"
                :value="displayValue(card)"
                :color="card.color"
                :icon="CARD_ICONS[card.type]"
                :footer="cardFooter(card)"
                :clickable="!!card.route"
                @click="go(card.route)"
              />
            </el-col>
          </el-row>
        </el-tab-pane>
      </el-tabs>
    </ContentCard>

    <div
      v-if="showTrend || showCategory"
      class="panel-grid"
      :class="{ 'is-single': !showTrend || !showCategory }"
    >
      <ContentCard v-if="showTrend" class="board-section">
        <ChartBox
          title="采购趋势"
          description="区间内已生效采购单的金额与单量，不含待审核、已驳回、已作废"
          :option="trendOption"
          :loading="loading"
          :empty="trendEmpty"
          :height="trendHeight"
          :empty-text="blockUnloaded('trend') ? DEGRADED_EMPTY_TEXT : '所选区间内没有生效的采购单'"
        />
        <p v-if="!trendEmpty" class="trend-summary">{{ trendSummary }}</p>
      </ContentCard>

      <ContentCard v-if="showCategory" class="board-section">
        <ChartBox
          title="品类金额占比"
          :description="`已完结采购单按品类汇总，与数据报表同口径；图上取前 ${CATEGORY_LIMIT} 类`"
          :option="categoryOption"
          :loading="loading"
          :empty="categoryEmpty"
          height="240px"
          :empty-text="
            blockUnloaded('category') ? DEGRADED_EMPTY_TEXT : '所选区间内还没有已完结的采购单'
          "
        />
        <ul v-if="!categoryEmpty" class="category-list">
          <li v-for="(item, index) in categoryRows" :key="item.name">
            <span class="category-rank">{{ index + 1 }}</span>
            <span class="category-name" :title="item.name">{{ item.name }}</span>
            <span class="category-amount">{{ formatMoney(item.value) }}</span>
            <span class="category-share">{{ item.share }}</span>
          </li>
        </ul>
      </ContentCard>
    </div>

    <ContentCard
      v-if="isVisible('pending')"
      class="board-section"
      title="待办清单"
      description="紧急在前，同档里等得最久的在前；点击行进入对应列表处理"
    >
      <template #extra>
        <template v-if="!blockUnloaded('pending')">
          <span class="pending-count">
            <i class="count-dot is-urgent"></i>紧急 {{ urgentCount }}
          </span>
          <span class="pending-count">
            <i class="count-dot is-routine"></i>常规 {{ routineCount }}
          </span>
        </template>
      </template>

      <el-table
        :data="visiblePending"
        v-loading="loading"
        stripe
        highlight-current-row
        style="width: 100%"
        @row-click="openPending"
      >
        <el-table-column label="事项" min-width="150">
          <template #default="{ row }">
            <div class="pending-main">
              <span class="pending-category">{{ row.category }}</span>
              <el-tag :type="row.severity === 'urgent' ? 'danger' : 'warning'" size="small" effect="light">
                {{ row.status }}
              </el-tag>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="单据" min-width="190">
          <template #default="{ row }">
            <div class="pending-doc">
              <!-- 补货建议这类没有单号的行，第一行直接放对象名 -->
              <span class="pending-code">{{ row.code || row.subject || '—' }}</span>
              <span v-if="row.code && row.subject" class="pending-subject">{{ row.subject }}</span>
            </div>
          </template>
        </el-table-column>
        <el-table-column prop="reason" label="说明" min-width="200" show-overflow-tooltip />
        <el-table-column prop="time" label="提交时间" width="150" align="center" />
        <el-table-column label="下一步" width="150" align="center">
          <template #default="{ row }">
            <el-button type="primary" link size="small" @click.stop="openPending(row)">
              {{ row.nextStep }}
            </el-button>
          </template>
        </el-table-column>
      </el-table>

      <div v-if="pendingList.length > PENDING_PREVIEW" class="pending-more">
        <el-button link type="primary" @click="pendingExpanded = !pendingExpanded">
          {{ pendingExpanded ? '收起' : `展开全部 ${pendingList.length} 项` }}
        </el-button>
      </div>
    </ContentCard>
  </div>
</template>

<script setup lang="ts">
import { computed, markRaw, onMounted, ref, shallowRef, watch } from 'vue'
import type { Component } from 'vue'
import { useRouter } from 'vue-router'
import type { EChartsOption, TooltipComponentFormatterCallbackParams } from 'echarts'
import { ElMessage } from 'element-plus'
import {
  Box,
  Coin,
  Discount,
  DocumentChecked,
  Memo,
  Money,
  Operation,
  RefreshRight,
  Search,
  ShoppingCart,
  Switch,
  Tickets,
  Upload,
  Van,
  Wallet,
  WarningFilled
} from '@element-plus/icons-vue'
import PageHeader from '@/components/PageHeader.vue'
import FilterBar from '@/components/FilterBar.vue'
import ContentCard from '@/components/ContentCard.vue'
import StatCard from '@/components/StatCard.vue'
import ChartBox from '@/components/ChartBox.vue'
import LayoutSettings from './components/LayoutSettings.vue'
import { dashboardApi } from '@/api'
import { formatMoney, formatMoneyWan } from '@/utils/format'
import { escapeHtml } from '@/utils/html'
import { useReportTimeRange } from '@/utils/useReport'
import { categoryAxis, chartBase, chartTooltip, moneyAxis, valueAxis } from '@/utils/chartTheme'
import { DASHBOARD_PRESETS, DASHBOARD_SECTIONS, useDashboardLayout } from '@/utils/useDashboardLayout'
import type { DashboardSection } from '@/utils/useDashboardLayout'

/** 后端 DashboardDTO 的前端映射，卡片按 group 分面板，value 为 null 表示该块取数失败 */
interface StatCardData {
  group: 'purchase' | 'wms' | 'sales'
  type: string
  label: string
  value: number | null
  format: 'count' | 'money' | 'percent'
  color: string
  footer?: string
  route?: string
}

interface PendingItem {
  docType: string
  businessId?: number
  category: string
  code?: string
  subject?: string
  status: string
  severity: 'urgent' | 'routine'
  reason?: string
  nextStep?: string
  time?: string
  route?: string
}

interface TrendData {
  dates: string[]
  amounts: number[]
  quantities: number[]
  granularity?: 'day' | 'month'
}

interface CategoryItem {
  name: string
  value: number
  orderCount?: number
}

interface DashboardStatistics {
  cards?: StatCardData[]
  pendingList?: PendingItem[]
  trendData?: TrendData | null
  categoryData?: CategoryItem[]
  windowLabel?: string
  degraded?: boolean
  degradedModules?: string[]
}

const EMPTY_TREND: TrendData = { dates: [], amounts: [], quantities: [] }

/** 环形图只画前 N 类，剩下的并成「其他」，十几瓣的饼图读不出任何东西 */
const CATEGORY_LIMIT = 6
/** 待办默认露出的行数，再长就把首屏挤掉了 */
const PENDING_PREVIEW = 8

/** 取数失败不说成「区间内没有单据」：那是句业务结论，而这次只是没拿到数 */
const DEGRADED_EMPTY_TEXT = '这块数据这次没取到'
const blockUnloaded = (key: string) => degradedModules.value.includes(key)

/** 卡片 type -> 图标，与后端 DashboardStatCardDTO.type 一一对应 */
const CARD_ICONS: Record<string, Component> = {
  purchase_request: markRaw(Tickets),
  inquiry_order: markRaw(Search),
  purchase_order_audit: markRaw(DocumentChecked),
  purchase_order_picking: markRaw(Operation),
  purchase_order_receive: markRaw(Box),
  purchase_order_abnormal: markRaw(WarningFilled),
  wms_inbound: markRaw(Van),
  wms_outbound: markRaw(Upload),
  wms_stocktake: markRaw(Memo),
  wms_transfer: markRaw(Switch),
  replenishment: markRaw(RefreshRight),
  stock_amount: markRaw(Money),
  sales_amount: markRaw(Money),
  refund_amount: markRaw(Discount),
  net_sales: markRaw(ShoppingCart),
  net_cost: markRaw(Wallet),
  gross_profit: markRaw(Operation),
  gross_rate: markRaw(Coin)
}

const router = useRouter()
const { timeRange, dateRange, currentDateRange, ensureDateRange, handleTimeRangeChange } =
  useReportTimeRange('month')
const { isVisible, visibleSections, matchedPreset, toggle, applyPreset } = useDashboardLayout()

const loading = ref(false)
const loadError = ref(false)
const cards = shallowRef<StatCardData[]>([])
const pendingList = shallowRef<PendingItem[]>([])
const trend = shallowRef<TrendData>(EMPTY_TREND)
const categories = shallowRef<CategoryItem[]>([])
const windowLabel = ref('')
const degradedModules = shallowRef<string[]>([])
const activeGroup = ref<StatCardData['group']>('purchase')
const pendingExpanded = ref(false)

const statGroups = computed(() =>
  DASHBOARD_SECTIONS.filter((section) => section.key.startsWith('stats:') && isVisible(section.key))
    .map((section) => {
      const group = section.key.slice('stats:'.length) as StatCardData['group']
      return {
        group,
        label: section.label,
        hint:
          group === 'sales'
            ? `${windowLabel.value || '所选区间'} 期间的销售与毛利，与毛利报表同口径`
            : '截至当前的积压与库存，不随上面的统计区间变化',
        cards: cards.value.filter((card) => card.group === group)
      }
    })
    .filter((group) => group.cards.length > 0)
)

const hasStats = computed(() => statGroups.value.length > 0)

/** 当前激活的面板被隐藏后要落到还在的那一块上 */
watch(statGroups, (groups) => {
  if (!groups.some((group) => group.group === activeGroup.value)) {
    activeGroup.value = groups[0]?.group ?? 'purchase'
  }
})

const showTrend = computed(() => isVisible('trend'))
const showCategory = computed(() => isVisible('category'))

const displayValue = (card: StatCardData): string => {
  if (card.value === null || card.value === undefined) return '—'
  if (card.format === 'money') return formatMoneyWan(card.value)
  if (card.format === 'percent') return `${card.value.toFixed(2)}%`
  return Math.round(card.value).toLocaleString('zh-CN')
}

const go = (route?: string) => {
  if (route) router.push(route)
}

/**
 * 破折号单独站着读不出是 0 还是没取到，就把卡片自己的脚注换成这句话；
 * 毛利率是唯一的例外——净销售额不大于 0 时它按定义算不出，后端已把脚注换成那句话，不能再写成没取到
 */
const cardFooter = (card: StatCardData) => {
  const unloaded = card.value === null || card.value === undefined
  return unloaded && card.format !== 'percent' ? '这次没取到' : card.footer
}

const onToggleSection = (key: DashboardSection) => {
  if (!toggle(key)) ElMessage.info('至少要保留一块内容')
}

/**
 * 刚切到「自定义」时区间还是空的，此时既不发起请求，也不该在用户刚点开选项时就提示选完日期；
 * 屏幕上的数字仍是上一次区间取到的，区间标签跟着留着，选了范围才刷新
 */
const handleRangeChange = () => {
  handleTimeRangeChange()
  if (timeRange.value !== 'custom' || dateRange.value.length === 2) fetchData()
}

const tooltipParams = (params: TooltipComponentFormatterCallbackParams) =>
  Array.isArray(params) ? params : [params]

const trendAmounts = computed(() => trend.value.amounts.map((item) => Number(item) || 0))
const trendQuantities = computed(() => trend.value.quantities.map((item) => Number(item) || 0))

const trendEmpty = computed(
  () =>
    !trend.value.dates.length ||
    (!trendAmounts.value.some((value) => value > 0) &&
      !trendQuantities.value.some((value) => value > 0))
)

/** 区间跨度大时后端改按月分桶，容器要给月份标签留出更多高度 */
const trendHeight = computed(() => (trend.value.granularity === 'month' ? '300px' : '280px'))

const trendOption = computed<EChartsOption>(() => {
  const amounts = trendAmounts.value
  const maxAmount = amounts.length ? Math.max(...amounts) : 0
  return {
    ...chartBase(),
    tooltip: {
      ...chartTooltip(),
      formatter: (params: TooltipComponentFormatterCallbackParams) =>
        tooltipParams(params)
          .map((item) => {
            const value = Number(item.value) || 0
            const text = item.seriesName === '采购金额' ? formatMoney(value) : `${value} 单`
            return `${item.marker}${escapeHtml(item.seriesName)}：${text}`
          })
          .join('<br/>')
    },
    legend: {
      data: ['采购金额', '采购单量'],
      top: 0,
      right: 0,
      icon: 'roundRect',
      itemWidth: 10,
      itemHeight: 10,
      itemGap: 16,
      textStyle: { color: '#5c6679', fontSize: 12 }
    },
    grid: { left: 8, right: 8, top: 34, bottom: 0, containLabel: true },
    xAxis: categoryAxis(trend.value.dates, true),
    yAxis: [
      moneyAxis(maxAmount),
      // 副轴不写轴名：刻度名落在右上角，正好被同一行的图例盖住，而图例里的「采购单量」已经说明了这根轴读什么
      valueAxis('', {
        grid: false,
        minInterval: 1,
        formatter: (value: number) => String(Math.round(value))
      })
    ],
    series: [
      {
        name: '采购金额',
        type: 'line',
        yAxisIndex: 0,
        smooth: true,
        symbol: 'circle',
        symbolSize: 6,
        showSymbol: trend.value.dates.length <= 40,
        data: amounts,
        lineStyle: { width: 2, color: '#006be6' },
        itemStyle: { color: '#006be6', borderColor: '#fff', borderWidth: 2 },
        areaStyle: {
          color: {
            type: 'linear',
            x: 0,
            y: 0,
            x2: 0,
            y2: 1,
            colorStops: [
              { offset: 0, color: 'rgba(0, 107, 230, 0.16)' },
              { offset: 1, color: 'rgba(0, 107, 230, 0)' }
            ]
          }
        }
      },
      {
        name: '采购单量',
        type: 'bar',
        yAxisIndex: 1,
        barMaxWidth: 18,
        data: trendQuantities.value,
        itemStyle: { color: '#cfe6fb', borderRadius: [3, 3, 0, 0] }
      }
    ]
  }
})

const trendSummary = computed(() => {
  const buckets = trend.value.dates.length
  const total = trendAmounts.value.reduce((sum, value) => sum + value, 0)
  const orders = trendQuantities.value.reduce((sum, value) => sum + value, 0)
  if (!buckets) return ''
  const perBucket = total / buckets
  const label = trend.value.granularity === 'month' ? '月均' : '日均'
  return `区间合计 ${formatMoney(total)} · 采购 ${orders} 单 · ${label} ${formatMoney(perBucket)}`
})

const categoryEmpty = computed(() => !categories.value.some((item) => Number(item.value) > 0))

const categoryTotal = computed(() =>
  categories.value.reduce((sum, item) => sum + (Number(item.value) || 0), 0)
)

const categoryRows = computed(() =>
  categories.value.slice(0, CATEGORY_LIMIT).map((item) => {
    const value = Number(item.value) || 0
    return {
      name: item.name,
      value,
      share: categoryTotal.value ? `${((value / categoryTotal.value) * 100).toFixed(1)}%` : '—'
    }
  })
)

const categoryOption = computed<EChartsOption>(() => {
  const top = categories.value.slice(0, CATEGORY_LIMIT).map((item) => ({
    name: item.name,
    value: Number(item.value) || 0
  }))
  const rest = categories.value.slice(CATEGORY_LIMIT)
  const restAmount = rest.reduce((sum, item) => sum + (Number(item.value) || 0), 0)
  const data = restAmount > 0 ? [...top, { name: `其他 ${rest.length} 类`, value: restAmount }] : top
  return {
    ...chartBase(),
    tooltip: {
      ...chartTooltip(),
      trigger: 'item',
      formatter: (params: TooltipComponentFormatterCallbackParams) => {
        const item = tooltipParams(params)[0]
        return `${escapeHtml(item.name)}：${formatMoney(Number(item.value) || 0)}（${item.percent}%）`
      }
    },
    series: [
      {
        name: '品类金额',
        type: 'pie',
        radius: ['54%', '76%'],
        center: ['50%', '46%'],
        avoidLabelOverlap: true,
        itemStyle: { borderRadius: 5, borderColor: '#fff', borderWidth: 2 },
        label: { show: false },
        labelLine: { show: false },
        emphasis: { scale: true, scaleSize: 5 },
        data
      }
    ],
    graphic: [
      {
        type: 'text',
        left: 'center',
        top: '38%',
        style: {
          text: formatMoneyWan(categoryTotal.value),
          fontSize: 18,
          fontWeight: 700,
          fill: '#1b2233',
          textAlign: 'center'
        }
      },
      {
        type: 'text',
        left: 'center',
        top: '52%',
        style: { text: '品类合计', fontSize: 12, fill: '#8a94a6', textAlign: 'center' }
      }
    ]
  }
})

const urgentCount = computed(
  () => pendingList.value.filter((item) => item.severity === 'urgent').length
)
const routineCount = computed(() => pendingList.value.length - urgentCount.value)

const visiblePending = computed(() =>
  pendingExpanded.value ? pendingList.value : pendingList.value.slice(0, PENDING_PREVIEW)
)

const openPending = (row: PendingItem) => go(row.route)

const fetchData = async () => {
  if (!ensureDateRange()) return
  loading.value = true
  try {
    const res = (await dashboardApi.getStatistics(currentDateRange.value)) as DashboardStatistics
    cards.value = res?.cards ?? []
    pendingList.value = res?.pendingList ?? []
    trend.value = res?.trendData ?? EMPTY_TREND
    categories.value = res?.categoryData ?? []
    windowLabel.value = res?.windowLabel ?? ''
    degradedModules.value = res?.degradedModules ?? []
    pendingExpanded.value = false
    loadError.value = false
  } catch {
    // 整块没取到时清空而不是留着上一次的数字，旧数当新数看比空白更危险
    cards.value = []
    pendingList.value = []
    trend.value = EMPTY_TREND
    categories.value = []
    windowLabel.value = ''
    degradedModules.value = []
    loadError.value = true
  } finally {
    loading.value = false
  }
}

onMounted(fetchData)
</script>

<style scoped>
.dashboard {
  padding-bottom: 8px;
}

.board-alert {
  margin-bottom: 16px;
}

.board-section {
  margin-bottom: 16px;
}

.window-hint {
  font-size: 12px;
  color: #8a94a6;
  align-self: center;
  font-variant-numeric: tabular-nums;
}

.scope-hint {
  margin: 0 0 14px;
  font-size: 12px;
  color: #8a94a6;
}

.stat-row {
  row-gap: 16px;
}

/* 同一行的卡片要等高，否则金额卡与数量卡的下沿错开 */
.stat-row :deep(.stat-card) {
  height: 100%;
}

.panel-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.85fr) minmax(0, 1fr);
  gap: 16px;
  /* 卡片自己的下间距在行内被清零了，间距由这层提供，否则下面的待办清单会贴上来看 */
  margin-bottom: 16px;
}

/*
 * 两张卡等高：栅格会把矮的一侧拉到同一行高度，多出来的高度交给图表自己吃掉，
 * 否则矮卡下沿留一条空白，读起来像这块内容没画完
 */
.panel-grid :deep(.content-card) {
  display: flex;
  flex-direction: column;
}

.panel-grid :deep(.content-card > .chart-box) {
  flex: 1;
  min-height: 0;
}

/* flex-basis 取 ChartBox 传入的那个高度，所以只会长高不会被压扁 */
.panel-grid :deep(.chart-canvas),
.panel-grid :deep(.chart-empty),
.panel-grid :deep(.chart-skeleton) {
  flex: 1 1 auto;
}

.panel-grid.is-single {
  grid-template-columns: minmax(0, 1fr);
}

.panel-grid .board-section {
  margin-bottom: 0;
}

.trend-summary {
  margin: 12px 0 0;
  padding-top: 10px;
  border-top: 1px dashed #eef1f5;
  font-size: 12px;
  color: #5c6679;
  font-variant-numeric: tabular-nums;
}

.category-list {
  list-style: none;
  margin: 14px 0 0;
  padding: 0;
}

.category-list li {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 7px 0;
  font-size: 12px;
  border-bottom: 1px solid #f2f4f8;
}

.category-list li:last-child {
  border-bottom: none;
}

.category-rank {
  width: 18px;
  height: 18px;
  flex-shrink: 0;
  border-radius: 5px;
  background: #f2f4f8;
  color: #667085;
  font-size: 11px;
  line-height: 18px;
  text-align: center;
}

.category-name {
  flex: 1;
  min-width: 0;
  color: #1b2233;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.category-amount {
  color: #1b2233;
  font-variant-numeric: tabular-nums;
}

.category-share {
  width: 52px;
  text-align: right;
  color: #8a94a6;
  font-variant-numeric: tabular-nums;
}

.pending-main,
.pending-doc {
  display: flex;
  align-items: center;
  gap: 8px;
}

.pending-doc {
  flex-direction: column;
  align-items: flex-start;
  gap: 2px;
}

.pending-category {
  color: #1b2233;
  font-weight: 500;
}

.pending-code {
  font-size: 13px;
  color: #1b2233;
}

.pending-subject {
  font-size: 12px;
  color: #8a94a6;
}

.pending-count {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 12px;
  color: #5c6679;
}

.count-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
}

.count-dot.is-urgent {
  background: #f04438;
}

.count-dot.is-routine {
  background: #f79009;
}

.pending-more {
  padding-top: 10px;
  text-align: center;
}

@media (max-width: 1200px) {
  /* 单列时两卡的间距由栅格自己的 row-gap 给，卡片不再另加下边距 */
  .panel-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
