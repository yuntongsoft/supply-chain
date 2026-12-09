<template>
  <div class="purchase-order-page">
    <PageHeader title="采购履约" description="按要货单直接建采购单，并跟踪审核、配货、发货到收货完结的全过程" />

    <!-- 履约状态统计：点卡片即按该卡状态集合筛选下方列表，再点一次取消 -->
    <div class="stat-row">
      <StatCard
        v-for="card in statCards"
        :key="cardKey(card)"
        :label="card.label"
        :value="card.value"
        :color="card.color"
        :icon="card.icon"
        :footer="card.footer"
        :class="{ 'is-active': cardKey({ statuses: filter.cardStatuses }) === cardKey(card) }"
        @click="toggleStatusFilter(card)"
      />
    </div>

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
        <el-button v-permission="'purchaseOrder:create'" type="primary" :icon="Plus" @click="openManual(null)">
          新建采购订单
        </el-button>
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
        <el-table-column label="操作" width="240" fixed="right" align="center">
          <template #default="{ row }">
            <el-button v-if="canAudit(row)" v-permission="'purchaseOrder:audit'" type="primary" link size="small" @click="openAudit(row)">审核</el-button>
            <el-button v-if="canEdit(row)" v-permission="'purchaseOrder:edit'" type="primary" link size="small" @click="openManual(row)">编辑</el-button>
            <el-button
              v-if="canViewReceivings(row)"
              type="success"
              link
              size="small"
              @click="openReceivings(row)"
            >收货进度</el-button>
            <el-button v-if="canPreEdit(row)" v-permission="'purchaseOrder:edit'" type="primary" link size="small" @click="openPreEdit(row)">预编辑</el-button>
            <el-button v-if="canReportException(row)" v-permission="'purchaseOrder:abnormal:handle'" type="warning" link size="small" @click="openException(row)">异常</el-button>
            <el-button v-if="canVoid(row)" v-permission="'purchaseOrder:void'" type="danger" link size="small" @click="voidOrder(row)">作废</el-button>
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
                <el-button v-if="canAudit(item)" v-permission="'purchaseOrder:audit'" type="primary" link size="small" @click="openAudit(item)">审核</el-button>
                <el-button v-if="canEdit(item)" v-permission="'purchaseOrder:edit'" type="primary" link size="small" @click="openManual(item)">编辑</el-button>
                <el-button
                  v-if="canViewReceivings(item)"
                  type="success"
                  link
                  size="small"
                  @click="openReceivings(item)"
                >收货进度</el-button>
                <el-button v-if="canPreEdit(item)" v-permission="'purchaseOrder:edit'" type="primary" link size="small" @click="openPreEdit(item)">预编辑</el-button>
                <el-button v-if="canReportException(item)" v-permission="'purchaseOrder:abnormal:handle'" type="warning" link size="small" @click="openException(item)">异常</el-button>
                <el-button v-if="canVoid(item)" v-permission="'purchaseOrder:void'" type="danger" link size="small" @click="voidOrder(item)">作废</el-button>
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
    <ManualPurchaseDialog v-model:visible="manualVisible" :order="manualOrder" @saved="refresh" />
    <AuditDialog v-model:visible="auditVisible" :order="currentOrder" @audited="refresh" />
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref, shallowRef } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus, Tickets, Operation, Van, Box, CircleCheck, Warning, Clock } from '@element-plus/icons-vue'
import PageHeader from '@/components/PageHeader.vue'
import FilterBar from '@/components/FilterBar.vue'
import ContentCard from '@/components/ContentCard.vue'
import StatCard from '@/components/StatCard.vue'
import PreEditDialog from './components/PreEditDialog.vue'
import ExceptionDialog from './components/ExceptionDialog.vue'
import DetailDialog from './components/DetailDialog.vue'
import ReceivingProgressDialog from './components/ReceivingProgressDialog.vue'
import ManualPurchaseDialog from './components/ManualPurchaseDialog.vue'
import AuditDialog from './components/AuditDialog.vue'
import { PURCHASE_ORDER_STATUS_TAGS, getStatusTagType } from '@/utils/status'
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
const manualVisible = ref(false)
const manualOrder = ref<PurchaseOrder | null>(null)
const auditVisible = ref(false)

const pageParam = reactive({ pageNum: 1, pageSize: 10 })

const filter = reactive({
  keyword: '',
  status: '',
  /** 统计卡选中的状态集合（可跨状态），与单值 status 互斥 */
  cardStatuses: [] as string[],
  createTimeRange: [] as string[]
})

/**
 * 统计卡固定配置：数值按 statKey 取而不是数组下标——加一张卡就把后面的数字整体挪一位，
 * 是看不见的错。statuses 必须与后端 /purchase-order/statistics 的分桶逐项对齐，
 * 「待配货」「待收货」「异常」本身跨多个状态，单值筛选必然失配。
 * 待审核用「待处理」橙：这一排里只有它要人点头才往下走。
 * 已驳回(10)、已作废(11) 不占卡片，终止态没有后续动作，靠状态下拉查即可。
 */
const CARD_META: Array<{
  label: string
  statuses: string[]
  statKey: keyof PurchaseOrderStatistics
  color: string
  icon: typeof Tickets
  footer: string
}> = [
  { label: '待审核', statuses: ['9'], statKey: 'pendingAudit', color: '#f79009', icon: Clock, footer: '未通知供应商' },
  { label: '待配货', statuses: ['0', '1'], statKey: 'pendingPicking', color: '#006be6', icon: Tickets, footer: '已审核待配货' },
  { label: '配货中', statuses: ['2'], statKey: 'picking', color: '#006be6', icon: Operation, footer: '供应商备货中' },
  { label: '已发货', statuses: ['3'], statKey: 'shipped', color: '#006be6', icon: Van, footer: '在途未到仓' },
  { label: '待收货', statuses: ['4', '7'], statKey: 'pendingReceive', color: '#006be6', icon: Box, footer: '到仓待验收' },
  { label: '已完结', statuses: ['5'], statKey: 'completed', color: '#12b76a', icon: CircleCheck, footer: '已收货待结算' },
  { label: '异常', statuses: ['6', '8'], statKey: 'abnormal', color: '#f04438', icon: Warning, footer: '需人工介入' }
]

/** 卡片状态数组的唯一键，用于模板 key 与「当前激活卡」判定 */
const cardKey = (card: { statuses: string[] }) => card.statuses.join(',')

// CARD_META 里带的是图标组件，ref() 深响应会把组件变成 proxy 触发告警，改 shallowRef
const statCards = shallowRef(CARD_META.map((meta) => ({ ...meta, value: 0 })))

/** 金额统一两位小数 + 千分位，空值显示 0.00 */
const formatAmount = (value?: number) =>
  `¥${(value ?? 0).toLocaleString(undefined, { minimumFractionDigits: 2 })}`

/** 履约状态 → Element Plus 标签色，未知状态回落 info */
const statusTagType = (status?: string) => getStatusTagType(PURCHASE_ORDER_STATUS_TAGS, status)

/** 待配货/配货中/已发货阶段允许预编辑采购单 */
const canPreEdit = (order: PurchaseOrder) => ['0', '1', '2'].includes(order.status)

/** 只有人工新建、停在待审核的单需要审核 */
const canAudit = (order: PurchaseOrder) => order.status === '9'

/** 待审核是直采单唯一的可改档：只有 ManualPurchaseSupport 写 '9'，审核通过后数量已进履约与库存链路 */
const canEdit = (order: PurchaseOrder) => order.status === '9'

/** 未发货前可作废；询价定标生成的单要连带回退报价与询价状态，不走这个入口 */
const canVoid = (order: PurchaseOrder) =>
  !order.inquiryId && ['9', '0', '1'].includes(order.status)

/** 已发货及之后的阶段才有门店收货记录可看，用白名单而不是状态值比较，待审核等新增档不会被误判 */
const canViewReceivings = (order: PurchaseOrder) => ['3', '4', '5', '7', '8'].includes(order.status)

/** 未生效（待审核）与已终止（驳回/作废/完结）的单据没有履约过程，不上报异常 */
const canReportException = (order: PurchaseOrder) =>
  !['5', '6', '7', '8', '9', '10', '11'].includes(order.status)

/** 请求序号：连续筛选/翻页时只采用最后一次请求的结果，避免旧响应覆盖新条件 */
let fetchSeq = 0

/** 组合分页与筛选条件后拉取采购单列表 */
const fetchData = async () => {
  const seq = ++fetchSeq
  loading.value = true
  try {
    const res = (await purchaseOrderApi.getList({
      ...pageParam,
      keyword: filter.keyword || undefined,
      // 卡片筛选（可跨状态）优先；未点卡片时才用下拉单选值
      status: filter.cardStatuses.length ? undefined : filter.status || undefined,
      statuses: filter.cardStatuses.length ? filter.cardStatuses.join(',') : undefined,
      createTimeStart: filter.createTimeRange?.[0] || undefined,
      createTimeEnd: filter.createTimeRange?.[1] || undefined
    })) as unknown as { records: PurchaseOrder[]; total: number }
    if (seq !== fetchSeq) return
    tableData.value = res.records || []
    total.value = res.total || 0
  } catch {
    // 错误提示由 request 拦截器统一弹出，保留上一次列表让用户知道是加载失败而非无数据
  } finally {
    if (seq === fetchSeq) loading.value = false
  }
}

/** 顶部统计卡数据，失败时静默不影响列表使用 */
const fetchStatistics = async () => {
  try {
    const stats = (await purchaseOrderApi.getStatistics()) as unknown as PurchaseOrderStatistics
    if (!stats) return
    statCards.value = CARD_META.map((meta) => ({ ...meta, value: Number(stats[meta.statKey]) || 0 }))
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

const openAudit = (order: PurchaseOrder) => {
  currentOrder.value = order
  auditVisible.value = true
}

/** 新建与编辑共用一个弹窗，靠传入的单据区分 */
const openManual = (order: PurchaseOrder | null) => {
  manualOrder.value = order
  manualVisible.value = true
}

/** 作废直接采购单：单据停在终态，它占住的需求数量退回汇总 */
const voidOrder = async (order: PurchaseOrder) => {
  try {
    await ElMessageBox.confirm(
      `作废后「${order.orderNo}」不再执行，已占用的需求数量会退回要货汇总。`,
      '确认作废这张采购单？',
      { type: 'warning', confirmButtonText: '确认作废', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  try {
    await purchaseOrderApi.manualVoid(order.id)
    ElMessage.success('采购单已作废')
    refresh()
  } catch {
    // 错误提示由 request 拦截器统一弹出
  }
}

/** 建单与审核都会改变状态分布，列表和统计卡一起刷 */
const refresh = () => {
  fetchData()
  fetchStatistics()
}

onMounted(() => {
  // 支持从其他页面带搜索词跳转（如 WMS 页回查某张采购单）
  const searchParam = route.query.search as string
  if (searchParam) filter.keyword = searchParam
  // 看板卡片按状态集合下钻，回写到 cardStatuses 才能同时筛列表并点亮对应卡片
  const statusesParam = route.query.statuses as string
  if (statusesParam) {
    filter.cardStatuses = statusesParam.split(',').filter(Boolean)
    filter.status = ''
  }
  fetchData()
  fetchStatistics()
})
</script>

<style scoped lang="scss">
/* 七张卡用网格等宽铺开：el-col 的 span 只能整除 24，七张必然错位，
   窄屏时按 150px 下限自动换行，比固定列数更稳 */
.stat-row {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(150px, 1fr));
  gap: 16px;
  margin-bottom: 16px;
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
