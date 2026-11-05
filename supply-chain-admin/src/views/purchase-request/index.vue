<template>
  <div class="purchase-request-page">
    <PageHeader title="要货审核" description="审核门店提交的要货申请，支持单条审核、批量审核及智能需求汇总" />

    <ContentCard>
      <FilterBar>
        <el-input v-model="filter.keyword" placeholder="要货单号" clearable style="width: 170px" @keyup.enter="handleSearch" />
        <el-select v-model="filter.storeId" placeholder="门店" clearable filterable style="width: 160px">
          <el-option v-for="store in storeList" :key="store.id" :label="store.storeName" :value="store.id" />
        </el-select>
        <el-select v-model="filter.status" placeholder="单据状态" clearable style="width: 140px">
          <el-option label="全部" value="" />
          <el-option
            v-for="item in getDictItems('audit_status')"
            :key="item.itemCode"
            :label="item.itemLabel"
            :value="item.itemValue"
          />
        </el-select>
        <el-select v-model="filter.urgency" placeholder="紧急程度" clearable style="width: 140px">
          <el-option label="全部" value="" />
          <el-option
            v-for="item in getDictItems('urgency_level')"
            :key="item.itemCode"
            :label="item.itemLabel"
            :value="item.itemValue"
          />
        </el-select>
        <el-date-picker
          v-model="filter.dateRange"
          type="datetimerange"
          range-separator="至"
          start-placeholder="开始时间"
          end-placeholder="结束时间"
          style="max-width: 220px"
          format="YYYY-MM-DD HH:mm"
          value-format="YYYY-MM-DD HH:mm:ss"
        />
        <template #extra>
          <el-button type="primary" :loading="loading" @click="handleSearch">查询</el-button>
          <el-button @click="resetFilter">重置</el-button>
        </template>
      </FilterBar>

      <div class="table-toolbar">
        <div class="toolbar-left">
          <el-button v-permission="'purchaseRequest:audit'" type="primary" :disabled="!selectedRows.length" @click="handleBatchApprove">批量通过</el-button>
          <el-button v-permission="'purchaseRequest:audit'" type="danger" plain :disabled="!selectedRows.length" @click="openBatchReject">批量驳回</el-button>
          <el-button @click="summaryVisible = true">智能需求汇总</el-button>
        </div>
        <span class="selection-hint" :class="{ 'is-empty': !selectedRows.length }">
          已选 {{ selectedRows.length }} 项
        </span>
      </div>

      <el-table :data="tableData" v-loading="loading" @selection-change="handleSelectionChange" border stripe>
        <el-table-column type="selection" width="50" align="center" />
        <el-table-column type="index" label="序号" width="60" align="center" />
        <el-table-column prop="requestNo" label="要货单号" width="210" />
        <el-table-column prop="storeName" label="门店" width="140" show-overflow-tooltip />
        <el-table-column label="期望到货" width="150" align="center">
          <template #default="{ row }">{{ formatDateTimeMinute(row.expectedArrivalTime) || '-' }}</template>
        </el-table-column>
        <el-table-column label="紧急程度" width="100" align="center">
          <template #default="{ row }">
            <el-tag :type="urgencyTagType(row.urgentLevel)" size="small" effect="plain">
              {{ getDictLabel('urgency_level', row.urgentLevel) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="100" align="center">
          <template #default="{ row }">
            <el-tag :type="statusTagType(row.status)" size="small">
              {{ getDictLabel('audit_status', row.status) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="提交时间" width="150" align="center">
          <template #default="{ row }">{{ formatDateTimeMinute(row.createTime) || '-' }}</template>
        </el-table-column>
        <el-table-column label="备注" min-width="150" show-overflow-tooltip>
          <template #default="{ row }">{{ row.remark || '-' }}</template>
        </el-table-column>
        <el-table-column label="操作" width="140" fixed="right" align="center">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openDetail(row)">详情</el-button>
            <el-button v-if="row.status === '0'" v-permission="'purchaseRequest:audit'" link type="success" size="small" @click="openReview(row)">审核</el-button>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty :image-size="80" description="暂无待审核的要货单" />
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
          @current-change="handlePageChange"
        />
      </div>
    </ContentCard>

    <!-- 批量驳回：必须填写原因，提交后刷新列表 -->
    <el-dialog v-model="batchRejectVisible" title="批量驳回" width="450px" destroy-on-close>
      <div class="batch-reject-hint">
        将驳回已选单据中 <strong>{{ pendingSelectedCount }}</strong> 条待审核申请
      </div>
      <el-input v-model="rejectReason" type="textarea" :rows="3" placeholder="请输入驳回原因（必填）" />
      <template #footer>
        <el-button @click="batchRejectVisible = false">取消</el-button>
        <el-button type="danger" :loading="batchLoading" @click="confirmBatchReject">确认驳回</el-button>
      </template>
    </el-dialog>

    <ReviewDialog v-model:visible="reviewVisible" :request-id="activeId" @reviewed="fetchData" />
    <DetailDialog v-model:visible="detailVisible" :request-id="activeId" />
    <SummaryDialog v-model:visible="summaryVisible" />
  </div>
</template>

<script setup lang="ts">
/**
 * 要货审核页：审核门店要货申请，支持单条/批量审核与智能需求汇总。
 * 数据来源：purchaseRequestApi / storeApi。
 */
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { purchaseRequestApi, storeApi } from '@/api'
import { fetchAllPages } from '@/utils/fetchAll'
import PageHeader from '@/components/PageHeader.vue'
import FilterBar from '@/components/FilterBar.vue'
import ContentCard from '@/components/ContentCard.vue'
import ReviewDialog from './components/ReviewDialog.vue'
import DetailDialog from './components/DetailDialog.vue'
import SummaryDialog from './components/SummaryDialog.vue'
import type { PageResult, PurchaseRequest } from './types'
import { useDict } from '@/utils/dict'
import { formatDateTimeMinute } from '@/utils/date'

const { getDictLabel, getDictItems } = useDict()
const route = useRoute()

type TagType = 'success' | 'warning' | 'info' | 'danger' | 'primary'

const loading = ref(false)
const batchLoading = ref(false)
const total = ref(0)
const tableData = ref<PurchaseRequest[]>([])
const selectedRows = ref<PurchaseRequest[]>([])
const storeList = ref<{ id: number; storeName: string }[]>([])

const pageParam = reactive({ pageNum: 1, pageSize: 10 })

const filter = reactive({
  keyword: '',
  storeId: '' as number | '',
  status: '',
  urgency: '',
  dateRange: [] as string[]
})

const reviewVisible = ref(false)
const detailVisible = ref(false)
const summaryVisible = ref(false)
const batchRejectVisible = ref(false)
const activeId = ref<number | null>(null)
const rejectReason = ref('')

/** 已选中单据里真正处于待审核状态的条数，批量操作只处理这些 */
const pendingSelectedCount = computed(() => selectedRows.value.filter((row) => row.status === '0').length)

/** 紧急程度对应的标签色（与字典值同步维护） */
const URGENCY_TAGS: Record<string, TagType> = {
  LOW: 'info',
  NORMAL: 'success',
  HIGH: 'warning',
  URGENT: 'danger'
}

const urgencyTagType = (level?: string): TagType => URGENCY_TAGS[(level || '').toUpperCase()] || 'info'

/**
 * 单据状态对应的标签色：0 待审核 / 1 通过 / 2 驳回 / 3 已撤回
 * 撤回单不是待办，用灰色 info，避免和待审核的黄色混在一起看不出轻重
 */
const STATUS_TAGS: Record<string, TagType> = {
  '0': 'warning',
  '1': 'success',
  '2': 'danger',
  '3': 'info'
}

const statusTagType = (status?: string): TagType => STATUS_TAGS[status || ''] || 'info'

/** 组合分页与筛选条件后拉取要货单列表（status 为空即查全部状态） */
const fetchData = async () => {
  loading.value = true
  try {
    const params = {
      ...pageParam,
      keyword: filter.keyword || undefined,
      storeId: filter.storeId || undefined,
      status: filter.status || undefined,
      urgency: filter.urgency || undefined,
      startTime: filter.dateRange?.[0] || undefined,
      endTime: filter.dateRange?.[1] || undefined
    }
    const res = (await purchaseRequestApi.getPendingList(params)) as unknown as PageResult<PurchaseRequest>
    tableData.value = res.records || []
    total.value = res.total || 0
  } catch {
    tableData.value = []
  } finally {
    loading.value = false
  }
}

/** 查询按钮统一把页码归到第一页，避免停留在空页 */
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
  Object.assign(filter, { keyword: '', storeId: '', status: '', urgency: '', dateRange: [] })
  pageParam.pageNum = 1
  fetchData()
}

const handleSelectionChange = (rows: PurchaseRequest[]) => {
  selectedRows.value = rows
}

const openReview = (row: PurchaseRequest) => {
  activeId.value = row.id
  reviewVisible.value = true
}

const openDetail = (row: PurchaseRequest) => {
  activeId.value = row.id
  detailVisible.value = true
}

const handleBatchApprove = () => {
  if (!pendingSelectedCount.value) return ElMessage.warning('请选择待审核的单据')
  ElMessageBox.confirm(`确认批量通过选中的 ${pendingSelectedCount.value} 条申请吗？`, '提示', { type: 'warning' })
    .then(async () => {
      batchLoading.value = true
      try {
        const ids = selectedRows.value.filter((row) => row.status === '0').map((row) => row.id)
        await purchaseRequestApi.batchReview({ ids, approved: true })
        ElMessage.success('批量审核成功')
        fetchData()
      } catch (error: unknown) {
        // 错误提示由 request 拦截器统一弹出，页面不再重复 toast
      } finally {
        batchLoading.value = false
      }
    })
    .catch(() => {})
}

const openBatchReject = () => {
  if (!pendingSelectedCount.value) return ElMessage.warning('请选择待审核的单据')
  rejectReason.value = ''
  batchRejectVisible.value = true
}

const confirmBatchReject = async () => {
  if (!rejectReason.value.trim()) return ElMessage.warning('请输入驳回原因')
  batchLoading.value = true
  try {
    const ids = selectedRows.value.filter((row) => row.status === '0').map((row) => row.id)
    await purchaseRequestApi.batchReview({ ids, approved: false, remark: rejectReason.value })
    ElMessage.success('批量驳回成功')
    batchRejectVisible.value = false
    fetchData()
  } catch (error: unknown) {
    // 错误提示由 request 拦截器统一弹出，页面不再重复 toast
  } finally {
    batchLoading.value = false
  }
}

const fetchStoreList = async () => {
  try {
    // 后端 pageSize 上限 100，按页循环拉全量
    storeList.value = await fetchAllPages<{ id: number; storeName: string }>((pageNum, pageSize) =>
      storeApi.getList({ pageNum, pageSize }) as any)
  } catch {
    storeList.value = []
  }
}

onMounted(() => {
  // 支持从其他页面带搜索词跳转（如顶部全局搜索直达某张要货单）
  const searchParam = route.query.search as string
  if (searchParam) filter.keyword = searchParam
  fetchData()
  fetchStoreList()
})
</script>

<style scoped lang="scss">
.table-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
}

.toolbar-left {
  display: flex;
  align-items: center;
  gap: 8px;
}

.selection-hint {
  font-size: 12px;
  color: #006be6;
  transition: color 0.16s ease;
}

.selection-hint.is-empty {
  color: #8a94a6;
}

.batch-reject-hint {
  margin-bottom: 12px;
  font-size: 13px;
  color: #5c6679;
}
</style>
