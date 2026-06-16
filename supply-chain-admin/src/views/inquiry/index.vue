<template>
  <div class="inquiry">
    <PageHeader title="询价管理" />

    <el-row :gutter="16" class="kanban-row">
      <el-col :span="6" v-for="card in kanbanCards" :key="card.label">
        <KanbanCard :label="card.label" :value="card.value" :color="card.color" />
      </el-col>
    </el-row>

    <ContentCard>
      <div class="filter-bar">
        <el-input v-model="filter.inquiryNo" placeholder="询价单号" clearable style="width:200px" />
        <el-select v-model="filter.status" placeholder="询价状态" clearable style="width:200px">
          <el-option
              v-for="item in getDictItems('inquiry_status')"
              :key="item.itemCode"
              :label="item.itemLabel"
              :value="item.itemValue"/>
        </el-select>
        <el-date-picker
          v-model="filter.deadlineRange"
          type="daterange"
          range-separator="至"
          start-placeholder="开始日期"
          end-placeholder="结束日期"
          style="max-width:280px"
        />
        <el-button type="primary" :loading="loading" @click="fetchData">查询</el-button>
        <el-button @click="resetFilter">重置</el-button>
        <div class="toolbar">
          <el-button type="primary" @click="showCreateDialog = true">新建询价</el-button>
        </div>
      </div>

      <el-table :data="tableData" border stripe v-loading="loading" highlight-current-row>
        <el-table-column type="index" label="序号" width="60" align="center" />
        <el-table-column prop="inquiryNo" label="询价单号" width="180" />
        <el-table-column prop="productCount" label="商品数" width="80" align="center" />
        <el-table-column label="询价方式" width="80" align="center">
          <template #default="{ row }">{{getDictLabel('inquiry_mode', row.inquiryMode) }}</template>
        </el-table-column>
        <el-table-column label="截止日期" width="160" align="center">
          <template #default="{ row }">{{ formatDeadline(row.deadline) }}</template>
        </el-table-column>
        <el-table-column label="状态" width="100" align="center">
          <template #default="{ row }">
            <el-tag :type="getStatusTag(row.status)" size="small">{{ getDictLabel('inquiry_status', row.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="supplyRequirement" label="供货要求" min-width="150" show-overflow-tooltip />
        <el-table-column prop="remark" label="备注" min-width="120" show-overflow-tooltip />
        <el-table-column label="操作" width="180" fixed="right">
          <template #default="{ row }">
            <el-button v-if="['1', '2', '3'].includes(row.status)" link type="primary" size="small" @click="showQuoteCompare(row)">报价对比</el-button>
            <el-button link size="small" @click="showDetail(row)">查看详情</el-button>
          </template>
        </el-table-column>
      </el-table>

      <div class="pagination-bar">
        <el-pagination
          v-model:current-page="pageParam.pageNum"
          v-model:page-size="pageParam.pageSize"
          :total="total"
          :page-sizes="[10, 20, 50, 100]"
          layout="total, sizes, prev, pager, next"
          @size-change="handleSizeChange"
          @current-change="handlePageChange"
        />
      </div>
    </ContentCard>

    <CreateInquiryDialog v-model:visible="showCreateDialog" @success="fetchData" />
    <QuoteCompareDialog v-model:visible="showQuoteDialog" :inquiry="selectedInquiry" @success="fetchData" />
    <DetailDialog v-model:visible="showDetailDialog" :inquiry="currentInquiry" />
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, onMounted } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { inquiryApi } from '@/api'
import PageHeader from '@/components/PageHeader.vue'
import ContentCard from '@/components/ContentCard.vue'
import KanbanCard from '@/components/KanbanCard.vue'
import CreateInquiryDialog from './components/CreateInquiryDialog.vue'
import QuoteCompareDialog from './components/QuoteCompareDialog.vue'
import DetailDialog from './components/DetailDialog.vue'
import { useDict } from '@/utils/dict'

const { getDictLabel,getDictItems } = useDict()
const route = useRoute()

interface InquiryItem {
  id: number
  inquiryNo: string
  inquiryMode: number
  deadline: string
  status: string
  items?: any[]
}

const loading = ref(false)
const total = ref(0)
const tableData = ref<InquiryItem[]>([])
const showCreateDialog = ref(false)
const showQuoteDialog = ref(false)
const showDetailDialog = ref(false)
const selectedInquiry = ref<InquiryItem | null>(null)
const currentInquiry = ref<InquiryItem | null>(null)

const pageParam = reactive({
  pageNum: 1,
  pageSize: 10
})

const filter = reactive({
  status: '',
  inquiryNo: '',
  deadlineRange: [] as Date[]
})

const kanbanCards = ref([
  { label: '报价中', value: 0, color: '#2c5282' },
  { label: '部分报价', value: 0, color: '#9a3412' },
  { label: '全部报价', value: 0, color: '#065f46' },
  { label: '已截止', value: 0, color: '#6b7280' },
])

const getStatusLabel = (status?: string | number) => {
  const statusStr = String(status || '')
  const map: Record<string, string> = {
    '0': '待报价',
    '1': '已报价',
    '2': '评标中',
    '3': '已完成',
    '4': '已关闭',
    '5': '已过期'
  }
  return map[statusStr] || statusStr || '-'
}

const getStatusTag = (status?: string | number) => {
  const statusStr = String(status || '')
  const map: Record<string, string> = {
    '0': 'primary',
    '1': 'warning',
    '2': 'info',
    '3': 'success',
    '4': 'danger',
    '5': 'danger'
  }
  return map[statusStr] || 'info'
}

const formatDeadline = (deadline: string) => {
  if (!deadline) return '-'
  const date = new Date(deadline)
  const year = date.getFullYear()
  const month = String(date.getMonth() + 1).padStart(2, '0')
  const day = String(date.getDate()).padStart(2, '0')
  const hours = String(date.getHours()).padStart(2, '0')
  const minutes = String(date.getMinutes()).padStart(2, '0')
  return `${year}-${month}-${day} ${hours}:${minutes}`
}

const fetchData = async () => {
  loading.value = true
  try {
    const params: any = { ...pageParam }
    if (filter.status) params.status = filter.status
    if (filter.inquiryNo) params.inquiryNo = filter.inquiryNo
    if (filter.deadlineRange && filter.deadlineRange.length === 2) {
      params.deadlineStart = filter.deadlineRange[0].toISOString().split('T')[0]
      params.deadlineEnd = filter.deadlineRange[1].toISOString().split('T')[0]
    }
    const res:any = await inquiryApi.getList(params)
    tableData.value = res.records || []
    total.value = res.total || 0
  } catch (error) {
    console.error('获取询价单列表失败:', error)
    ElMessage.error('获取询价单列表失败')
    tableData.value = []
  } finally {
    loading.value = false
  }
}

const resetFilter = () => {
  filter.status = ''
  filter.inquiryNo = ''
  filter.deadlineRange = []
  pageParam.pageNum = 1
  fetchData()
}

const fetchStatistics = async () => {
  try {
    const res:any = await inquiryApi.getStatistics()
    kanbanCards.value = [
      { label: '询价中', value: res.inquiringCount || 0, color: '#2c5282' },
      { label: '已报价', value: res.quotedCount || 0, color: '#9a3412' },
      { label: '已完成', value: res.completedCount || 0, color: '#065f46' },
      { label: '已关闭', value: res.closedCount || 0, color: '#6b7280' },
    ]
  } catch (error) {
    console.error('获取统计数据失败:', error)
  }
}

const handleSizeChange = () => {
  pageParam.pageNum = 1
  fetchData()
}

const handlePageChange = () => {
  fetchData()
}

const showQuoteCompare = (row: InquiryItem) => {
  selectedInquiry.value = row
  showQuoteDialog.value = true
}

const showDetail = async (row: InquiryItem) => {
  try {
    const res:any = await inquiryApi.getDetail(row.id)
    currentInquiry.value = res
    showDetailDialog.value = true
  } catch (error) {
    ElMessage.error('获取询价单详情失败')
  }
}

onMounted(() => {
  // 从 URL 参数中读取 search 参数并填充到搜索框
  const searchParam = route.query.search as string
  if (searchParam) {
    filter.inquiryNo = searchParam
  }
  
  fetchData()
  fetchStatistics()
})
</script>

<style scoped lang="scss">
.inquiry {
  .kanban-row {
    margin-bottom: 20px;
  }
}

.filter-bar {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  margin-bottom: 16px;

  :deep(.el-input) {
    width: auto;
  }
}

.toolbar {
  margin-left: auto;
}

.pagination-bar {
  margin-top: 20px;
  display: flex;
  justify-content: flex-end;
}
</style>
