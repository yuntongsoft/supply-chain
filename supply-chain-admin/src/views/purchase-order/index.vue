<template>
  <div class="purchase-order">
    <PageHeader title="采购履约" />

    <el-row :gutter="16" class="kanban-row">
      <el-col :span="4" v-for="card in kanbanCards" :key="card.label">
        <KanbanCard :label="card.label" :value="card.value" :color="card.color" />
      </el-col>
    </el-row>

    <ContentCard>
      <div class="filter-bar">
        <el-select v-model="filter.status" placeholder="履约状态" clearable style="width:200px">
          <el-option label="全部" value="" />
          <el-option
              v-for="item in getDictItems('purchase_order_status')"
              :key="item.itemCode"
              :label="item.itemLabel"
              :value="item.itemValue"
          />
        </el-select>
        <el-input v-model="filter.keyword" placeholder="采购单号" clearable style="width:200px" />
        <el-date-picker
          v-model="filter.createTimeRange"
          type="daterange"
          range-separator="至"
          start-placeholder="开始日期"
          end-placeholder="结束日期"
          style="max-width:280px"
        />
        <el-button type="primary" :loading="loading" @click="fetchData">查询</el-button>
        <el-button @click="resetFilter">重置</el-button>
        <div class="toolbar">
          <el-radio-group v-model="viewMode">
            <el-radio-button value="list">列表</el-radio-button>
            <el-radio-button value="card">卡片</el-radio-button>
          </el-radio-group>
        </div>
      </div>

      <el-table v-if="viewMode === 'list'" :data="tableData" border stripe v-loading="loading" highlight-current-row>
        <el-table-column type="index" label="序号" width="60" align="center" />
        <el-table-column prop="orderNo" label="采购单号" width="180" />
        <el-table-column prop="supplierName" label="供应商" min-width="180" />
        <el-table-column label="商品数" width="100" align="center">
          <template #default="{ row }">{{ row.items?.length || 0 }}</template>
        </el-table-column>
        <el-table-column prop="totalAmount" label="总金额(元)" width="140" align="right">
          <template #default="{ row }">¥{{ row.totalAmount?.toLocaleString(undefined, { minimumFractionDigits: 2 }) || '0.00' }}</template>
        </el-table-column>
        <el-table-column label="状态" width="120" align="center">
          <template #default="{ row }">
            <el-tag :type="getStatusTag(row.status)" size="small">{{ getDictLabel('purchase_order_status', row.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="createTime" label="创建时间" width="180" />
        <el-table-column label="操作" width="240" fixed="right">
          <template #default="{ row }">
            <el-button v-if="['0', '1', '2'].includes(row.status)" type="primary" link size="small" @click="showPreEdit(row)">预编辑</el-button>
            <el-button v-if="!['5', '6','7','8'].includes(row.status)" type="warning" link size="small" @click="showException(row)">异常</el-button>
            <el-button link size="small" @click="showDetail(row)">详情</el-button>
          </template>
        </el-table-column>
      </el-table>

      <el-row v-if="viewMode === 'card'" :gutter="16" v-loading="loading">
        <el-col :span="8" v-for="item in tableData" :key="item.id" style="margin-bottom:16px">
          <div class="order-card">
            <div class="order-card-header">
              <span class="order-code">{{ item.orderNo }}</span>
              <el-tag :type="getStatusTag(item.status)" size="small">{{ getDictLabel('purchase_order_status', item.status)}}</el-tag>
            </div>
            <div class="order-card-body">
              <div class="order-info"><span>供应商</span><span>{{ item.supplierName }}</span></div>
              <div class="order-info"><span>商品数</span><span>{{ item.items?.length || 0 }} 种</span></div>
              <div class="order-info"><span>总金额</span><span class="amount">¥{{ item.totalAmount?.toLocaleString(undefined, { minimumFractionDigits: 2 }) || '0.00' }}</span></div>
              <div class="order-info"><span>创建时间</span><span>{{ item.createTime }}</span></div>
            </div>
            <div class="order-card-footer">
              <el-button v-if="['0', '1', '2'].includes(item.status)" type="primary" link size="small" @click="showPreEdit(item)">预编辑</el-button>
              <el-button v-if="!['5', '6'].includes(item.status)" type="warning" link size="small" @click="showException(item)">异常</el-button>
              <el-button link size="small" @click="showDetail(item)">详情</el-button>
            </div>
          </div>
        </el-col>
      </el-row>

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

    <PreEditDialog v-model:visible="showPreEditDialog" :order="currentOrder" @success="fetchData" />
    <ExceptionDialog v-model:visible="showExceptionDialog" :order="currentOrder" @success="fetchData" />
    <DetailDialog v-model:visible="showDetailDialog" :order="currentOrder" />
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, onMounted } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import PageHeader from '@/components/PageHeader.vue'
import ContentCard from '@/components/ContentCard.vue'
import KanbanCard from '@/components/KanbanCard.vue'
import PreEditDialog from './components/PreEditDialog.vue'
import ExceptionDialog from './components/ExceptionDialog.vue'
import DetailDialog from './components/DetailDialog.vue'
import { purchaseOrderApi } from '@/api'
import { useDict } from '@/utils/dict'

const { getDictLabel,getDictItems } = useDict()
const route = useRoute()

interface OrderItem {
  id: number
  orderNo: string
  supplierName: string
  totalAmount: number
  status: string
  createTime: string
  items?: any[]
}

const loading = ref(false)
const total = ref(0)
const viewMode = ref('list')
const tableData = ref<OrderItem[]>([])
const showPreEditDialog = ref(false)
const showExceptionDialog = ref(false)
const showDetailDialog = ref(false)
const currentOrder = ref<OrderItem | null>(null)

const pageParam = reactive({
  pageNum: 1,
  pageSize: 10
})

const filter = reactive({
  status: '',
  keyword: '',
  createTimeRange: [] as Date[]
})

const kanbanCards = ref([
  { label: '待配货', value: 0, color: '#2c5282' },
  { label: '配货中', value: 0, color: '#2b6cb0' },
  { label: '已发货', value: 0, color: '#3a6da0' },
  { label: '待收货', value: 0, color: '#5a8dc0' },
  { label: '已完结', value: 0, color: '#065f46' },
  { label: '异常', value: 0, color: '#e53e3e' },
])

const getStatusTag = (status?: string) => {
  const map: Record<string, string> = {
    '0': 'primary',
    '1': 'warning',
    '2': 'info',
    '3': 'info',
    '4': 'warning',
    '5': 'success',
    '6': 'danger'
  }
  return map[status || ''] || 'info'
}

// 从后端统计数据更新看板
const updateKanbanFromStatistics = (stats: any) => {
  if (!stats) return
  kanbanCards.value = [
    { label: '待配货', value: stats.pendingPicking || 0, color: '#2c5282' },
    { label: '配货中', value: stats.picking || 0, color: '#2b6cb0' },
    { label: '已发货', value: stats.shipped || 0, color: '#3a6da0' },
    { label: '待收货', value: stats.pendingReceive || 0, color: '#5a8dc0' },
    { label: '已完结', value: stats.completed || 0, color: '#065f46' },
    { label: '异常', value: stats.abnormal || 0, color: '#e53e3e' },
  ]
}

const fetchData = async () => {
  loading.value = true
  try {
    const params: any = {
      pageNum: pageParam.pageNum,
      pageSize: pageParam.pageSize,
      includeCompleted: true
    }
    if (filter.status) params.status = filter.status
    if (filter.keyword) params.keyword = filter.keyword
    if (filter.createTimeRange && filter.createTimeRange.length === 2) {
      params.createTimeStart = filter.createTimeRange[0].toISOString().split('T')[0]
      params.createTimeEnd = filter.createTimeRange[1].toISOString().split('T')[0]
    }
    console.log('请求参数:', params)
    const res = await purchaseOrderApi.getList(params)
    tableData.value = res.records || []
    total.value = res.total || 0
  } catch (error) {
    console.error('获取采购单列表失败:', error)
    ElMessage.error('获取采购单列表失败')
    tableData.value = []
  } finally {
    loading.value = false
  }
}

const resetFilter = () => {
  filter.status = ''
  filter.keyword = ''
  filter.createTimeRange = []
  pageParam.pageNum = 1
  fetchData()
}

const fetchKanban = async () => {
  try {
    const res = await purchaseOrderApi.getStatistics()
    if (res) {
      updateKanbanFromStatistics(res)
    }
  } catch (error) {
    console.error('获取采购单统计失败:', error)
  }
}

const handleSizeChange = () => {
  pageParam.pageNum = 1
  fetchData()
}

const handlePageChange = () => {
  fetchData()
}

const showPreEdit = (order: OrderItem) => {
  currentOrder.value = order
  showPreEditDialog.value = true
}

const showException = (order: OrderItem) => {
  currentOrder.value = order
  showExceptionDialog.value = true
}

const showDetail = (order: OrderItem) => {
  currentOrder.value = order
  showDetailDialog.value = true
}

onMounted(() => {
  // 从 URL 参数中读取 search 参数并填充到搜索框
  const searchParam = route.query.search as string
  if (searchParam) {
    filter.keyword = searchParam
  }
  
  fetchData()
  fetchKanban()
})
</script>

<style scoped lang="scss">
.purchase-order {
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

.order-card {
  background: #fff;
  border-radius: 8px;
  border: 1px solid #e5e7eb;
  padding: 16px;
  transition: all 0.3s;
  &:hover {
    box-shadow: 0 4px 12px rgba(0,0,0,0.08);
    border-color: #1a365d;
  }
  .order-card-header {
    display: flex;
    justify-content: space-between;
    align-items: center;
    margin-bottom: 12px;
    padding-bottom: 8px;
    border-bottom: 1px solid #f3f4f6;
    .order-code {
      font-weight: 600;
      color: #111827;
    }
  }
  .order-card-body {
    .order-info {
      display: flex;
      justify-content: space-between;
      font-size: 13px;
      margin-bottom: 8px;
      span:first-child {
        color: #6b7280;
      }
      span:last-child {
        color: #1f2937;
      }
      .amount {
        color: #1a365d;
        font-weight: 600;
        font-size: 14px;
      }
    }
  }
  .order-card-footer {
    display: flex;
    justify-content: flex-end;
    gap: 8px;
    margin-top: 12px;
    padding-top: 12px;
    border-top: 1px dashed #e5e7eb;
  }
}
</style>
