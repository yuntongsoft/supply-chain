<template>
  <div class="purchase-order-page">
    <PageHeader title="采购履约" description="跟踪采购单从配货、发货到收货完结的履约全过程" />

    <!-- 履约状态统计：点卡片即按该卡状态集合筛选下方列表，再点一次取消 -->
    <el-row :gutter="16" class="stat-row">
      <el-col v-for="card in statCards" :key="cardKey(card)" :span="4">
        <StatCard
          :label="card.label"
          :value="card.value"
          :color="card.color"
          :icon="card.icon"
          :footer="card.footer"
          :class="{ 'is-active': cardKey({ statuses: filter.cardStatuses }) === cardKey(card) }"
          @click="toggleStatusFilter(card)"
        />
      </el-col>
    </el-row>

    <ContentCard>
      <FilterBar>
        <el-input v-model="filter.keyword" placeholder="采购单号" clearable style="width: 170px" @keyup.enter="handleSearch" />
        <el-select v-model="filter.status" placeholder="履约状态" clearable style="width: 150px" @change="handleStatusSelectChange">
          <el-option
            v-for="item in getDictItems('purchase_order_status')"
            :key="item.itemCode"
            :label="item.itemLabel"
            :value="item.itemValue"
          />
        </el-select>
        <el-date-picker
          v-model="filter.createTimeRange"
          type="daterange"
          range-separator="至"
          start-placeholder="开始日期"
          end-placeholder="结束日期"
          value-format="YYYY-MM-DD"
          style="max-width: 260px"
        />
        <template #extra>
          <el-button type="primary" :loading="loading" @click="handleSearch">查询</el-button>
          <el-button @click="resetFilter">重置</el-button>
        </template>
      </FilterBar>

      <div class="table-toolbar">
        <el-radio-group v-model="viewMode" size="small">
          <el-radio-button value="list">列表</el-radio-button>
          <el-radio-button value="card">卡片</el-radio-button>
        </el-radio-group>
      </div>

      <!-- 列表视图 -->
      <el-table v-if="viewMode === 'list'" :data="tableData" v-loading="loading" border stripe>
        <el-table-column type="index" label="序号" width="56" align="center" />
        <el-table-column prop="orderNo" label="采购单号" min-width="170" show-overflow-tooltip />
        <el-table-column prop="supplierName" label="供应商" min-width="160" show-overflow-tooltip />
        <el-table-column label="配送模式" min-width="110" align="center">
          <template #default="{ row }">
            <el-tag :type="row.deliveryMode === 1 ? 'primary' : 'warning'" size="small" effect="plain">
              {{ row.deliveryMode === 1 ? '集采集配' : '直配' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="商品数" width="80" align="center">
          <template #default="{ row }">{{ row.items?.length || 0 }}</template>
        </el-table-column>
        <el-table-column label="总金额(元)" min-width="130" align="right">
          <template #default="{ row }">{{ formatAmount(row.totalAmount) }}</template>
        </el-table-column>
        <el-table-column label="状态" min-width="110" align="center">
          <template #default="{ row }">
            <el-tag :type="statusTagType(row.status)" size="small">
              {{ getDictLabel('purchase_order_status', row.status) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="创建时间" min-width="160" align="center">
          <template #default="{ row }">{{ formatDateTimeMinute(row.createTime) || '-' }}</template>
        </el-table-column>
        <el-table-column label="操作" width="200" fixed="right" align="center">
          <template #default="{ row }">
            <el-button
              v-if="Number(row.status) >= 3"
              type="success"
              link
              size="small"
              @click="openReceivings(row)"
            >收货进度</el-button>
            <el-button v-if="canPreEdit(row)" v-permission="'purchaseOrder:edit'" type="primary" link size="small" @click="openPreEdit(row)">预编辑</el-button>
            <el-button v-if="canReportException(row)" v-permission="'purchaseOrder:abnormal:handle'" type="warning" link size="small" @click="openException(row)">异常</el-button>
            <el-button link size="small" @click="openDetail(row)">详情</el-button>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty :image-size="80" description="暂无采购单" />
        </template>
      </el-table>

      <!-- 卡片视图：同一批数据的大卡片浏览 -->
      <div v-else class="card-view" v-loading="loading">
        <el-row :gutter="16">
          <el-col v-for="item in tableData" :key="item.id" :span="8" class="card-col">
            <div class="order-card">
              <div class="order-card-header">
                <span class="order-code">{{ item.orderNo }}</span>
                <el-tag :type="statusTagType(item.status)" size="small">
                  {{ getDictLabel('purchase_order_status', item.status) }}
                </el-tag>
              </div>
              <div class="order-card-body">
                <div class="order-info"><span>供应商</span><span>{{ item.supplierName || '-' }}</span></div>
                <div class="order-info">
                  <span>配送模式</span>
                  <el-tag :type="item.deliveryMode === 1 ? 'primary' : 'warning'" size="small" effect="plain">
                    {{ item.deliveryMode === 1 ? '集采集配' : '直配' }}
                  </el-tag>
                </div>
                <div class="order-info"><span>商品数</span><span>{{ item.items?.length || 0 }} 种</span></div>
                <div class="order-info"><span>总金额</span><span class="amount">{{ formatAmount(item.totalAmount) }}</span></div>
                <div class="order-info"><span>创建时间</span><span>{{ formatDateTimeMinute(item.createTime) || '-' }}</span></div>
              </div>
              <div class="order-card-footer">
                <el-button
                  v-if="Number(item.status) >= 3"
                  type="success"
                  link
                  size="small"
                  @click="openReceivings(item)"
                >收货进度</el-button>
                <el-button v-if="canPreEdit(item)" v-permission="'purchaseOrder:edit'" type="primary" link size="small" @click="openPreEdit(item)">预编辑</el-button>
                <el-button v-if="canReportException(item)" v-permission="'purchaseOrder:abnormal:handle'" type="warning" link size="small" @click="openException(item)">异常</el-button>
                <el-button link size="small" @click="openDetail(item)">详情</el-button>
              </div>
            </div>
          </el-col>
        </el-row>
        <el-empty v-if="!loading && !tableData.length" :image-size="80" description="暂无采购单" />
      </div>

      <div class="pagination-bar">
        <el-pagination
          v-model:current-page="pageParam.pageNum"
          v-model:page-size="pageParam.pageSize"
          :total="total"
          :page-sizes="[10, 20, 50, 100]"
          layout="total, sizes, prev, pager, next, jumper"
          @size-change="handleSizeChange"
          @current-change="handlePageChange"
        />
      </div>
    </ContentCard>

    <PreEditDialog v-model:visible="preEditVisible" :order="currentOrder" @success="fetchData" />
    <ExceptionDialog v-model:visible="exceptionVisible" :order="currentOrder" @success="fetchData" />
    <DetailDialog v-model:visible="detailVisible" :order="currentOrder" />
    <ReceivingProgressDialog v-model:visible="receivingVisible" :order="currentOrder" />
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref, shallowRef } from 'vue'
import { useRoute } from 'vue-router'
import { Tickets, Operation, Van, Box, CircleCheck, Warning } from '@element-plus/icons-vue'
import PageHeader from '@/components/PageHeader.vue'
import FilterBar from '@/components/FilterBar.vue'
import ContentCard from '@/components/ContentCard.vue'
import StatCard from '@/components/StatCard.vue'
import PreEditDialog from './components/PreEditDialog.vue'
import ExceptionDialog from './components/ExceptionDialog.vue'
import DetailDialog from './components/DetailDialog.vue'
import ReceivingProgressDialog from './components/ReceivingProgressDialog.vue'
import { purchaseOrderApi } from '@/api'
import type { PurchaseOrder, PurchaseOrderStatistics } from './types'
import { useDict } from '@/utils/dict'
import { formatDateTimeMinute } from '@/utils/date'

const { getDictLabel, getDictItems } = useDict()
const route = useRoute()

const loading = ref(false)
const total = ref(0)
const viewMode = ref<'list' | 'card'>('list')
const tableData = ref<PurchaseOrder[]>([])
const currentOrder = ref<PurchaseOrder | null>(null)

const preEditVisible = ref(false)
const exceptionVisible = ref(false)
const detailVisible = ref(false)
const receivingVisible = ref(false)

const pageParam = reactive({ pageNum: 1, pageSize: 10 })

const filter = reactive({
  keyword: '',
  status: '',
  /** 统计卡选中的状态集合（可跨状态），与单值 status 互斥 */
  cardStatuses: [] as string[],
  createTimeRange: [] as string[]
})

/**
 * 六个履约阶段的固定展示配置：文案、状态值、图标与说明不随数据变化，
 * 只有数值由统计接口刷新，避免每次刷新重复写字面量。
 * 配色只区分三类：进行中的环节用主色，已完结用绿，异常用红，
 * 不给每个环节单独配色——六个色块并排看不出轻重，反而干扰阅读。
 *
 * statuses 必须与后端 /purchase-order/statistics 的口径逐项对齐：
 * 待配货 = 待配送(0) + 待配货(1)、配货中 = 配货完成(2)、已发货 = 已发货(3)、
 * 待收货 = 门店待收货(4) + 部分收货(7)、已完结 = 已完结(5)、异常 = 履约异常(6) + 部分异常(8)
 * 用数组而非单值，是因为「待配货」「待收货」「异常」三个卡片本身跨多个状态，单值筛选必然失配。
 */
const CARD_META = [
  { label: '待配货', statuses: ['0', '1'], color: '#006be6', icon: Tickets, footer: '已审核待配货' },
  { label: '配货中', statuses: ['2'], color: '#006be6', icon: Operation, footer: '供应商备货中' },
  { label: '已发货', statuses: ['3'], color: '#006be6', icon: Van, footer: '在途未到仓' },
  { label: '待收货', statuses: ['4', '7'], color: '#006be6', icon: Box, footer: '到仓待验收' },
  { label: '已完结', statuses: ['5'], color: '#12b76a', icon: CircleCheck, footer: '已收货待结算' },
  { label: '异常', statuses: ['6', '8'], color: '#f04438', icon: Warning, footer: '需人工介入' }
]

/** 卡片状态数组的唯一键，用于模板 key 与「当前激活卡」判定 */
const cardKey = (card: { statuses: string[] }) => card.statuses.join(',')

// CARD_META 里带的是图标组件，ref() 深响应会把组件变成 proxy 触发告警，改 shallowRef
const statCards = shallowRef(CARD_META.map((meta) => ({ ...meta, value: 0 })))

/** 金额统一两位小数 + 千分位，空值显示 0.00 */
const formatAmount = (value?: number) =>
  `¥${(value ?? 0).toLocaleString(undefined, { minimumFractionDigits: 2 })}`

type TagType = 'success' | 'warning' | 'info' | 'danger' | 'primary'

/** 履约状态对应的标签色：0 待配货 / 1 配货中 / 2 已发货 / 3 待收货 / 4 部分收货 / 5 已完结 / 6 异常 */
const STATUS_TAGS: Record<string, TagType> = {
  '0': 'primary',
  '1': 'warning',
  '2': 'info',
  '3': 'info',
  '4': 'warning',
  '5': 'success',
  '6': 'danger'
}

/** 履约状态 → Element Plus 标签色，未知状态回落 info */
const statusTagType = (status?: string): TagType => STATUS_TAGS[status || ''] || 'info'

/** 待配货/配货中/已发货阶段允许预编辑采购单 */
const canPreEdit = (order: PurchaseOrder) => ['0', '1', '2'].includes(order.status)

/** 终态（已完结及之后）不再允许上报履约异常 */
const canReportException = (order: PurchaseOrder) => !['5', '6', '7', '8'].includes(order.status)

/** 组合分页与筛选条件后拉取采购单列表 */
const fetchData = async () => {
  loading.value = true
  try {
    const res = (await purchaseOrderApi.getList({
      ...pageParam,
      includeCompleted: true,
      keyword: filter.keyword || undefined,
      // 卡片筛选（可跨状态）优先；未点卡片时才用下拉单选值
      status: filter.cardStatuses.length ? undefined : filter.status || undefined,
      statuses: filter.cardStatuses.length ? filter.cardStatuses.join(',') : undefined,
      createTimeStart: filter.createTimeRange?.[0] || undefined,
      createTimeEnd: filter.createTimeRange?.[1] || undefined
    })) as unknown as { records: PurchaseOrder[]; total: number }
    tableData.value = res.records || []
    total.value = res.total || 0
  } catch {
    tableData.value = []
  } finally {
    loading.value = false
  }
}

/** 顶部统计卡数据，失败时静默不影响列表使用 */
const fetchStatistics = async () => {
  try {
    const stats = (await purchaseOrderApi.getStatistics()) as unknown as PurchaseOrderStatistics
    if (!stats) return
    const values = [
      stats.pendingPicking || 0,
      stats.picking || 0,
      stats.shipped || 0,
      stats.pendingReceive || 0,
      stats.completed || 0,
      stats.abnormal || 0
    ]
    statCards.value = CARD_META.map((meta, index) => ({ ...meta, value: values[index] }))
  } catch {
    /* 统计失败不打断主流程 */
  }
}

/** 点统计卡按该卡的状态集合筛选列表：再点同一张即取消筛选 */
const toggleStatusFilter = (card: { statuses: string[] }) => {
  const key = cardKey(card)
  filter.cardStatuses = cardKey({ statuses: filter.cardStatuses }) === key ? [] : [...card.statuses]
  // 卡片筛选与下拉单选互斥，避免两者叠加后交集为空
  filter.status = ''
  pageParam.pageNum = 1
  fetchData()
}

/** 下拉单选履约状态时清掉卡片筛选，保证筛选条件只有一个生效 */
const handleStatusSelectChange = () => {
  filter.cardStatuses = []
}

const handleSearch = () => {
  pageParam.pageNum = 1
  fetchData()
}

/** 切换每页条数时回到第一页重新查询 */
const handleSizeChange = () => {
  pageParam.pageNum = 1
  fetchData()
}

/** 翻页：页码已由 v-model 同步，直接重新拉取 */
const handlePageChange = () => {
  fetchData()
}

/** 重置筛选条件并回到第一页 */
const resetFilter = () => {
  Object.assign(filter, { keyword: '', status: '', cardStatuses: [], createTimeRange: [] })
  pageParam.pageNum = 1
  fetchData()
}

const openPreEdit = (order: PurchaseOrder) => {
  currentOrder.value = order
  preEditVisible.value = true
}

const openException = (order: PurchaseOrder) => {
  currentOrder.value = order
  exceptionVisible.value = true
}

const openDetail = (order: PurchaseOrder) => {
  currentOrder.value = order
  detailVisible.value = true
}

/** 收货进度：总部查看各门店对这张采购单的实收、破损与差异原因 */
const openReceivings = (order: PurchaseOrder) => {
  currentOrder.value = order
  receivingVisible.value = true
}

/**
 * 查看入库单与越库单入口已移除：本项目不含 WMS 模块，采购单只跟踪直送门店的履约与收货。
 */

onMounted(() => {
  // 支持从其他页面带搜索词跳转（如 WMS 页回查某张采购单）
  const searchParam = route.query.search as string
  if (searchParam) filter.keyword = searchParam
  fetchData()
  fetchStatistics()
})
</script>

<style scoped lang="scss">
.stat-row {
  margin-bottom: 16px;
}

/* 同一行卡片等高：说明文字换行时不会出现某张卡矮一截 */
.stat-row :deep(.el-col) {
  display: flex;
}

.stat-row :deep(.stat-card) {
  flex: 1;
}

/* 统计卡与筛选条共用 filter.status：选中的卡加一圈主色描边，
   让用户知道列表为什么变了；再点一次即可取消筛选 */
.stat-row :deep(.stat-card.is-active) {
  border-color: #006be6;
  box-shadow: 0 0 0 3px rgba(0, 107, 230, 0.1);
}

.table-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
}

.card-col {
  margin-bottom: 16px;
}

/* 卡片视图：与统计卡同一套白卡语法 */
.order-card {
  background: #fff;
  border-radius: 12px;
  border: 1px solid #e4e7ee;
  padding: 16px;
  transition: box-shadow 0.2s ease, border-color 0.2s ease;
  &:hover {
    box-shadow: 0 8px 20px -6px rgba(16, 24, 40, 0.1), 0 2px 6px -2px rgba(16, 24, 40, 0.05);
    border-color: #cce4fa;
  }
  .order-card-header {
    display: flex;
    justify-content: space-between;
    align-items: center;
    margin-bottom: 12px;
    padding-bottom: 10px;
    border-bottom: 1px solid #eef0f5;
    .order-code {
      font-weight: 600;
      color: #1b2233;
    }
  }
  .order-card-body {
    .order-info {
      display: flex;
      justify-content: space-between;
      align-items: center;
      font-size: 13px;
      margin-bottom: 8px;
      span:first-child {
        color: #5c6679;
      }
      span:last-child {
        color: #1b2233;
      }
      .amount {
        color: #006be6;
        font-weight: 600;
      }
    }
  }
  .order-card-footer {
    display: flex;
    justify-content: flex-end;
    gap: 8px;
    margin-top: 12px;
    padding-top: 12px;
    border-top: 1px dashed #e4e7ee;
  }
}
</style>
