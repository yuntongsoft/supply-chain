<template>
  <div class="abnormal-page">
    <PageHeader title="履约异常管理" description="汇总采购履约过程中的异常上报，跟踪处理进度直至解决" />

    <!-- 异常统计：5 张卡等分一行 -->
    <div class="stat-row">
      <StatCard
        v-for="card in statCards"
        :key="card.label"
        :label="card.label"
        :value="card.value"
        :color="card.color"
        :icon="card.icon"
        :footer="card.footer"
      />
    </div>

    <!-- 筛选条件：复用 FilterBar，保持全站筛选条视觉一致 -->
    <ContentCard>
      <FilterBar>
        <el-select v-model="filter.abnormalStatus" placeholder="异常状态" clearable style="width: 150px">
          <el-option
            v-for="item in getDictItems('abnormal_status')"
            :key="item.itemCode"
            :label="item.itemLabel"
            :value="item.itemValue"
          />
        </el-select>
        <el-input
          v-model="filter.keyword"
          placeholder="搜索异常类型/描述"
          clearable
          style="width: 200px"
          @keyup.enter="handleSearch"
        />
        <template #extra>
          <el-button type="primary" :loading="loading" @click="handleSearch">查询</el-button>
          <el-button @click="handleReset">重置</el-button>
        </template>
      </FilterBar>

      <el-table :data="tableData" v-loading="loading" @row-dblclick="handleViewDetail" border stripe>
        <el-table-column type="index" label="序号" width="60" align="center" />
        <el-table-column prop="orderNo" label="采购单号" width="200" />
        <el-table-column prop="supplierName" label="供应商" width="180" show-overflow-tooltip />
        <el-table-column label="异常类型" width="130" align="center">
          <template #default="{ row }">
            <el-tag :type="abnormalTypeTagType(row.abnormalType)" size="small" effect="plain">
              {{ getDictLabel('abnormal_type', row.abnormalType) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="description" label="异常描述" min-width="220" show-overflow-tooltip />
        <el-table-column label="处理状态" width="110" align="center">
          <template #default="{ row }">
            <el-tag :type="statusTagType(row.abnormalStatus)" size="small">
              {{ getDictLabel('abnormal_status', row.abnormalStatus) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="operatorName" label="提交人" width="110" />
        <el-table-column label="创建时间" width="150" align="center">
          <template #default="{ row }">{{ formatDateTimeMinute(row.createTime) || '-' }}</template>
        </el-table-column>
        <el-table-column label="操作" width="150" fixed="right" align="center">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="handleViewDetail(row)">查看详情</el-button>
            <el-button
              v-if="['0', '1'].includes(String(row.abnormalStatus))"
              v-permission="'purchaseOrder:abnormal:handle'"
              link
              type="warning"
              size="small"
              @click="handleProcess(row)"
            >处理</el-button>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty :image-size="80" description="暂无履约异常" />
        </template>
      </el-table>

      <div class="pagination-bar">
        <el-pagination
          v-model:current-page="pageParam.pageNum"
          v-model:page-size="pageParam.pageSize"
          :total="total"
          :page-sizes="[10, 20, 50, 100]"
          layout="total, sizes, prev, pager, next, jumper"
          @size-change="handleSizeChange"
          @current-change="fetchList"
        />
      </div>
    </ContentCard>

    <!-- 异常详情：可发起供应商响应或管理员处理 -->
    <AbnormalDetailDialog
      v-model:visible="detailDialogVisible"
      :abnormal-id="currentAbnormalId"
      @respond="handleRespond"
      @process="handleProcess"
      @closed="handleSuccess"
    />

    <SupplierRespondDialog v-model:visible="respondDialogVisible" :abnormal-id="currentAbnormalId" @success="handleSuccess" />

    <AdminHandleDialog v-model:visible="handleDialogVisible" :abnormal-id="currentAbnormalId" @success="handleSuccess" />
  </div>
</template>

<script setup lang="ts">
/**
 * 履约异常管理页：汇总采购履约异常，支持按状态/关键词查询与处理。
 * 数据来源：abnormalApi.page / getStatistics。
 */
import { onMounted, reactive, ref, shallowRef } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Clock, Operation, CircleCheck, Warning } from '@element-plus/icons-vue'
import PageHeader from '@/components/PageHeader.vue'
import FilterBar from '@/components/FilterBar.vue'
import ContentCard from '@/components/ContentCard.vue'
import StatCard from '@/components/StatCard.vue'
import AbnormalDetailDialog from './components/AbnormalDetailDialog.vue'
import SupplierRespondDialog from './components/SupplierRespondDialog.vue'
import AdminHandleDialog from './components/AdminHandleDialog.vue'
import { abnormalApi } from '@/api'
import type { AbnormalRecord, AbnormalStatistics } from './types'
import { useDict } from '@/utils/dict'
import { formatDateTimeMinute } from '@/utils/date'

const { getDictLabel, getDictItems } = useDict()
const route = useRoute()

type TagType = 'success' | 'warning' | 'info' | 'danger' | 'primary'

const filter = reactive({
  abnormalStatus: undefined as number | string | undefined,
  keyword: ''
})

const pageParam = reactive({ pageNum: 1, pageSize: 10 })

const loading = ref(false)
const total = ref(0)
const tableData = ref<AbnormalRecord[]>([])

/**
 * 六张统计卡：一张总数卡 + abnormal_status 0~4 五个状态各一张。
 * 今日新增属于时间维度，挂在总数卡脚注——与状态卡并列相加会破坏「各状态卡之和 = 总数」。
 */
const CARD_META = [
  { key: 'total', label: '异常总数', color: '#006be6', icon: Warning, footer: '全部异常记录' },
  { key: 'pending', label: '待处理', color: '#f79009', icon: Clock, footer: '尚未有人接手' },
  { key: 'processing', label: '处理中', color: '#006be6', icon: Operation, footer: '已响应待闭环' },
  { key: 'resolved', label: '已解决', color: '#12b76a', icon: CircleCheck, footer: '已闭环待归档' },
  { key: 'closed', label: '已关闭', color: '#8a94a6', icon: CircleCheck, footer: '人工关闭不再跟进' },
  { key: 'escalated', label: '已升级', color: '#f04438', icon: Warning, footer: '超时自动升级' }
]

// CARD_META 里带的是图标组件，ref() 深响应会把组件变成 proxy 触发告警，改 shallowRef
const statCards = shallowRef(CARD_META.map((meta) => ({ ...meta, value: 0 })))

const detailDialogVisible = ref(false)
const respondDialogVisible = ref(false)
const handleDialogVisible = ref(false)
const currentAbnormalId = ref<number>(0)

/** 异常类型对应的标签色（与字典 abnormal_type 同步维护） */
const ABNORMAL_TYPE_TAGS: Record<string, TagType> = {
  QUALITY_ISSUE: 'danger',
  QUANTITY_SHORTAGE: 'warning',
  WRONG_PRODUCT: 'warning',
  DELAY_DELIVERY: 'info',
  OVERDUE_PICKING: 'danger',
  OVERDUE_SHIPPING: 'danger',
  PRICE_DISPUTE: 'warning',
  OTHER: 'info'
}

const abnormalTypeTagType = (type?: string): TagType => ABNORMAL_TYPE_TAGS[type || ''] || 'info'

/** 处理状态对应的标签色：0 待处理 / 1 处理中 / 2 已解决 / 3 已关闭 / 4 已升级 */
const STATUS_TAGS: Record<string, TagType> = {
  '0': 'warning',
  '1': 'info',
  '2': 'success',
  '3': 'success',
  '4': 'danger'
}

const statusTagType = (status: number | string): TagType => STATUS_TAGS[String(status)] || 'info'

/** 组合分页与筛选条件后拉取异常列表 */
const fetchList = async () => {
  loading.value = true
  try {
    const res = (await abnormalApi.page({
      pageNum: pageParam.pageNum,
      pageSize: pageParam.pageSize,
      abnormalStatus: filter.abnormalStatus,
      keyword: filter.keyword || undefined
    })) as unknown as { records: AbnormalRecord[]; total: number }
    tableData.value = res?.records || []
    total.value = res?.total || 0
  } catch {
    tableData.value = []
  } finally {
    loading.value = false
  }
}

/** 顶部统计卡数据，失败时静默不影响列表使用 */
const fetchStatistics = async () => {
  try {
    const res = (await abnormalApi.getStatistics()) as unknown as AbnormalStatistics
    if (!res) return
    const values: Record<string, number> = {
      total: res.total || 0,
      pending: res.pending || 0,
      processing: res.processing || 0,
      resolved: res.resolved || 0,
      closed: res.closed || 0,
      escalated: res.escalated || 0
    }
    statCards.value = CARD_META.map((meta) => ({
      ...meta,
      value: values[meta.key] || 0,
      // 今日新增属时间维度，只挂在总数卡脚注，不单独占一张状态卡
      footer: meta.key === 'total' ? `今日新增 ${res.todayNew || 0} 条` : meta.footer
    }))
  } catch {
    /* 统计失败不打断主流程 */
  }
}

const handleSearch = () => {
  pageParam.pageNum = 1
  fetchList()
}

/** 切换每页条数时回到第一页重新查询 */
const handleSizeChange = () => {
  pageParam.pageNum = 1
  fetchList()
}

const handleReset = () => {
  filter.abnormalStatus = undefined
  filter.keyword = ''
  pageParam.pageNum = 1
  fetchList()
}

const handleViewDetail = (row: AbnormalRecord) => {
  currentAbnormalId.value = row.id
  detailDialogVisible.value = true
}

const handleRespond = (row: AbnormalRecord) => {
  currentAbnormalId.value = row.id
  respondDialogVisible.value = true
}

const handleProcess = (row: AbnormalRecord) => {
  currentAbnormalId.value = row.id
  handleDialogVisible.value = true
}

/** 响应/处理成功后同步刷新列表与统计 */
const handleSuccess = () => {
  fetchList()
  fetchStatistics()
}

onMounted(() => {
  // 支持从采购履约页带关键词跳转（如按采购单号直达异常记录）
  const keyword = route.query.keyword as string
  if (keyword) filter.keyword = keyword
  fetchList()
  fetchStatistics()
})
</script>

<style scoped lang="scss">
/* 卡片数量随状态数变化，自适应栅格等分，避免固定列数在卡数变化时拉伸或空列 */
.stat-row {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(180px, 1fr));
  gap: 16px;
  margin-bottom: 16px;
}
</style>
