<template>
  <div class="abnormal-management">
    <PageHeader title="履约异常管理" />

    <!-- 统计看板 -->
    <el-row :gutter="16" class="kanban-row">
      <el-col :span="4" v-for="card in kanbanCards" :key="card.label">
        <KanbanCard :label="card.label" :value="card.value" :color="card.color" />
      </el-col>
    </el-row>

    <ContentCard>
      <!-- 筛选栏 -->
      <div class="filter-bar">
        <el-select v-model="filter.abnormalStatus" placeholder="异常状态" clearable style="width:150px">
          <el-option label="全部" value="" />
          <el-option
              v-for="item in getDictItems('abnormal_status')"
              :key="item.itemCode"
              :label="item.itemLabel"
              :value="item.itemValue"
          />
        </el-select>
        <el-input v-model="filter.keyword" placeholder="搜索异常类型/描述" clearable style="width:200px" @keyup.enter="handleSearch" />
        <el-button type="primary" :loading="loading" @click="handleSearch">查询</el-button>
        <el-button @click="handleReset">重置</el-button>
      </div>

      <!-- 异常列表 -->
      <el-table :data="tableData" border stripe v-loading="loading" highlight-current-row @row-dblclick="handleViewDetail">
        <el-table-column type="index" label="序号" width="60" align="center" />
        <el-table-column prop="orderNo" label="采购单号" width="180" />
        <el-table-column prop="supplierName" label="供应商" width="150" />
        <el-table-column prop="abnormalTypeLabel" label="异常类型" width="120" align="center">
          <template #default="{ row }">
            <el-tag :type="getAbnormalTypeTag(row.abnormalType)" size="small">
              {{ getDictLabel('abnormal_type',row.abnormalType) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="description" label="异常描述" min-width="200" show-overflow-tooltip />
        <el-table-column prop="abnormalStatusLabel" label="处理状态" width="100" align="center">
          <template #default="{ row }">
            <el-tag :type="getStatusTag(row.abnormalStatus)" size="small">
              {{ getDictLabel('abnormal_status',row.abnormalStatus) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="operatorName" label="提交人" width="100" />
        <el-table-column prop="createTime" label="创建时间" width="160" />
        <el-table-column label="操作" width="200" fixed="right" align="center">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="handleViewDetail(row)">
              查看详情
            </el-button>
<!--            <el-button-->
<!--              v-if="row.abnormalStatus === '0'"-->
<!--              link-->
<!--              type="success"-->
<!--              size="small"-->
<!--              @click="handleRespond(row)"-->
<!--            >-->
<!--              响应-->
<!--            </el-button>-->
            <el-button
              v-if="row.abnormalStatus === '1' || row.abnormalStatus === '0'"
              link
              type="warning"
              size="small"
              @click="handleProcess(row)"
            >
              处理
            </el-button>
          </template>
        </el-table-column>
      </el-table>

      <!-- 分页 -->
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

    <!-- 异常详情对话框 -->
    <AbnormalDetailDialog
      v-model:visible="detailDialogVisible"
      :abnormal-id="currentAbnormalId"
      @respond="handleRespond"
      @process="handleProcess"
    />

    <!-- 供应商响应对话框 -->
    <SupplierRespondDialog
      v-model:visible="respondDialogVisible"
      :abnormal-id="currentAbnormalId"
      @success="handleSuccess"
    />

    <!-- 管理员处理对话框 -->
    <AdminHandleDialog
      v-model:visible="handleDialogVisible"
      :abnormal-id="currentAbnormalId"
      @success="handleSuccess"
    />
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, onMounted } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import PageHeader from '@/components/PageHeader.vue'
import ContentCard from '@/components/ContentCard.vue'
import KanbanCard from '@/components/KanbanCard.vue'
import AbnormalDetailDialog from './components/AbnormalDetailDialog.vue'
import SupplierRespondDialog from './components/SupplierRespondDialog.vue'
import AdminHandleDialog from './components/AdminHandleDialog.vue'
import { abnormalApi } from '@/api'
import { useDict } from '@/utils/dict'

const { getDictLabel,getDictItems } = useDict()
const route = useRoute()

// 筛选条件
const filter = reactive({
  abnormalStatus: undefined as number | undefined,
  keyword: ''
})

// 分页
const pageParam = reactive({
  pageNum: 1,
  pageSize: 10
})

// 表格数据
const loading = ref(false)
const total = ref(0)
const tableData = ref<any[]>([])

// 统计看板
const kanbanCards = ref([
  { label: '待处理', value: 0, color: '#2c5282' },
  { label: '处理中', value: 0, color: '#2b6cb0' },
  { label: '已解决', value: 0, color: '#3a6da0' },
  { label: '已升级', value: 0, color: '#e53e3e' },
  { label: '今日新增', value: 0, color: '#065f46' },
])

// 对话框
const detailDialogVisible = ref(false)
const respondDialogVisible = ref(false)
const handleDialogVisible = ref(false)
const currentAbnormalId = ref<number>(0)

// 获取异常列表
const fetchList = async () => {
  loading.value = true
  try {
    const res:any = await abnormalApi.page({
      pageNum: pageParam.pageNum,
      pageSize: pageParam.pageSize,
      abnormalStatus: filter.abnormalStatus,
      keyword: filter.keyword
    })
    
    // 响应拦截器已解包，res 直接是 PageResult 对象
    if (res) {
      tableData.value = res.records || []
      total.value = res.total || 0
    }
  } catch (error) {
    console.error('获取异常列表失败:', error)
    ElMessage.error('获取异常列表失败')
  } finally {
    loading.value = false
  }
}

// 获取统计数据（从后台API获取）
const fetchStatistics = async () => {
  try {
    const res: any = await abnormalApi.getStatistics()
    
    if (res) {
      kanbanCards.value = [
        { label: '待处理', value: res.pending || 0, color: '#2c5282' },
        { label: '处理中', value: res.processing || 0, color: '#2b6cb0' },
        { label: '已解决', value: res.resolved || 0, color: '#3a6da0' },
        { label: '已升级', value: res.escalated || 0, color: '#e53e3e' },
        { label: '今日新增', value: res.todayNew || 0, color: '#065f46' },
      ]
    }
  } catch (error) {
    console.error('获取异常统计数据失败:', error)
  }
}

// 搜索
const handleSearch = () => {
  pageParam.pageNum = 1
  fetchList()
}

// 重置
const handleReset = () => {
  filter.abnormalStatus = undefined
  filter.keyword = ''
  pageParam.pageNum = 1
  fetchList()
}

// 分页大小变化
const handleSizeChange = () => {
  pageParam.pageNum = 1
  fetchList()
}

// 页码变化
const handlePageChange = () => {
  fetchList()
}

// 查看详情
const handleViewDetail = (row: any) => {
  currentAbnormalId.value = row.id
  detailDialogVisible.value = true
}

// 响应异常
const handleRespond = (row: any) => {
  currentAbnormalId.value = row.id
  respondDialogVisible.value = true
}

// 处理异常
const handleProcess = (row: any) => {
  currentAbnormalId.value = row.id
  handleDialogVisible.value = true
}

// 成功回调
const handleSuccess = () => {
  fetchList()
  fetchStatistics()
}

// 获取异常类型标签颜色
const getAbnormalTypeTag = (type: string) => {
  const map: Record<string, string> = {
    'QUALITY_ISSUE': 'danger',
    'QUANTITY_SHORTAGE': 'warning',
    'WRONG_PRODUCT': 'warning',
    'DELAY_DELIVERY': 'info',
    'OVERDUE_PICKING': 'danger',
    'OVERDUE_SHIPPING': 'danger',
    'PRICE_DISPUTE': 'warning',
    'OTHER': 'info'
  }
  return map[type] || 'info'
}

// 获取状态标签颜色
const getStatusTag = (status: number) => {
  const map: Record<number, string> = {
    0: 'warning',
    1: 'info',
    2: 'success',
    3: '',
    4: 'danger'
  }
  return map[status] || 'info'
}

onMounted(() => {
  // 从路由参数中获取关键词（从采购履约页面跳转时传入）
  if (route.query.keyword) {
    filter.keyword = route.query.keyword as string
  }
  
  // 同时获取列表和统计数据
  fetchList()
  fetchStatistics()
})
</script>

<style scoped lang="scss">
.abnormal-management {
  padding: 20px;
}

.kanban-row {
  margin-bottom: 16px;
}

.filter-bar {
  display: flex;
  gap: 12px;
  align-items: center;
  margin-bottom: 16px;
}

.pagination-bar {
  margin-top: 20px;
  display: flex;
  justify-content: flex-end;
}
</style>
