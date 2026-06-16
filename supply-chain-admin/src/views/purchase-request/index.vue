<template>
  <div class="purchase-request-page">
    <PageHeader title="要货审核" description="审核门店提交的要货申请，支持单条审核、批量审核及智能需求汇总" />

    <ContentCard>
      <div class="filter-bar">
        <el-input v-model="filter.keyword" placeholder="要货单号" clearable style="width:180px" />
        <el-select v-model="filter.storeId" placeholder="门店" clearable filterable style="width:160px">
          <el-option v-for="store in storeList" :key="store.id" :label="store.storeName" :value="store.id" />
        </el-select>
        <el-select v-model="filter.status" placeholder="单据状态" clearable style="width:140px">
          <el-option label="全部" value="" />
          <el-option
              v-for="item in getDictItems('audit_status')"
              :key="item.itemCode"
              :label="item.itemLabel"
              :value="item.itemValue"
          />
        </el-select>
        <el-select v-model="filter.urgency" placeholder="紧急程度" clearable style="width:140px">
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
          style="max-width:280px"
          format="YYYY-MM-DD HH:mm"
          value-format="YYYY-MM-DD HH:mm:ss"
        />
        <el-button type="primary" :loading="loading" @click="fetchData">查询</el-button>
        <el-button @click="resetFilter">重置</el-button>
      </div>

      <div class="toolbar">
        <el-button type="primary" :disabled="!selectedRows.length" @click="handleBatchApprove">批量通过</el-button>
        <el-button type="danger" :disabled="!selectedRows.length" @click="handleBatchReject">批量驳回</el-button>
        <el-button @click="showSummaryDialog = true">智能需求汇总</el-button>
      </div>

      <el-table
        :data="tableData"
        border
        stripe
        v-loading="loading"
        highlight-current-row
        @selection-change="handleSelectionChange"
      >
        <el-table-column type="selection" width="50" align="center" />
        <el-table-column type="index" label="序号" width="60" align="center" />
        <el-table-column prop="requestNo" label="要货单号" width="250" />
        <el-table-column prop="storeName" label="门店" width="140" />
        <el-table-column label="期望到货" width="160" align="center">
          <template #default="{ row }">
            {{ row.expectedArrivalTime ? row.expectedArrivalTime.replace('T', ' ').substring(0, 16) : '-' }}
          </template>
        </el-table-column>
        <el-table-column label="紧急程度" width="100" align="center">
          <template #default="{ row }">
            <el-tag :type="getUrgencyTag(row.urgentLevel)" size="small" effect="plain">
              {{ getDictLabel('urgency_level', row.urgentLevel) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="100" align="center">
          <template #default="{ row }">
            <el-tag :type="getStatusTag(row.status)" size="small">
              {{ getDictLabel('audit_status', row.status) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="createTime" label="提交时间" width="170" align="center" />
        <el-table-column prop="remark" label="备注" min-width="150" show-overflow-tooltip>
          <template #default="{ row }">
            {{ row.remark || '-' }}
          </template>
        </el-table-column>
        <el-table-column label="操作" width="200" fixed="right" align="center">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="showDetailDialog(row)">详情</el-button>
            <template v-if="row.status === '0'">
              <el-button link type="success" size="small" @click="handleApprove(row)">审核</el-button>
            </template>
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
          @size-change="fetchData"
          @current-change="fetchData"
        />
      </div>
    </ContentCard>

    <el-dialog v-model="reviewDialogVisible" title="审核要货单" width="800px" destroy-on-close>
      <el-descriptions :column="2" border style="margin-bottom: 16px;">
        <el-descriptions-item label="要货单号">{{ currentItem?.requestNo }}</el-descriptions-item>
        <el-descriptions-item label="门店名称">{{ currentItem?.storeName }}</el-descriptions-item>
        <el-descriptions-item label="期望到货时间">{{ currentItem?.expectedArrivalTime?.replace('T', ' ').substring(0, 16) }}</el-descriptions-item>
        <el-descriptions-item label="紧急程度">
          <el-tag :type="getUrgencyTag(currentItem?.urgentLevel)" size="small" effect="plain">
            {{ getDictLabel('urgency_level', currentItem?.urgentLevel) }}
          </el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="备注" :span="2">{{ currentItem?.remark || '-' }}</el-descriptions-item>
      </el-descriptions>
      
      <el-table :data="currentItem?.items || []" border style="margin-bottom: 16px;" max-height="300">
        <el-table-column type="index" label="序号" width="60" align="center" />
        <el-table-column prop="productName" label="商品名称" min-width="150" />
        <el-table-column prop="productCode" label="商品编码" width="120" />
        <el-table-column prop="specification" label="规格" width="100" />
        <el-table-column prop="unit" label="单位" width="80" align="center">
          <template #default="{ row }">{{ getDictLabel('product_unit', row.unit) }}</template>
        </el-table-column>
        <el-table-column prop="quantity" label="数量" width="100" align="center" />
      </el-table>

      <el-radio-group v-model="reviewResult" style="margin-bottom: 16px;">
        <el-radio value="pass">通过</el-radio>
        <el-radio value="reject">驳回</el-radio>
      </el-radio-group>
      <el-input 
        v-if="reviewResult === 'reject'" 
        v-model="rejectReason" 
        type="textarea" 
        :rows="3" 
        placeholder="请输入驳回原因（必填）" 
        style="margin-top: 12px;"
      />
      <template #footer>
        <el-button @click="reviewDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitLoading" @click="confirmReview">
          {{ reviewResult === 'pass' ? '确认通过' : '确认驳回' }}
        </el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="batchRejectDialogVisible" title="批量驳回" width="450px" destroy-on-close>
      <div style="margin-bottom: 12px; color: #666;">
        已选择 <strong>{{ selectedRows.filter(r => r.status === '0').length }}</strong> 条待审核单据
      </div>
      <el-input 
        v-model="rejectReason" 
        type="textarea" 
        :rows="3" 
        placeholder="请输入驳回原因（必填）" 
      />
      <template #footer>
        <el-button @click="batchRejectDialogVisible = false">取消</el-button>
        <el-button type="danger" :loading="submitLoading" @click="confirmBatchReject">确认驳回</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="detailDialogVisible" title="要货单详情" width="700px" destroy-on-close>
      <el-descriptions :column="2" border style="margin-bottom: 16px;">
        <el-descriptions-item label="要货单号" :span="1">{{ currentItem?.requestNo }}</el-descriptions-item>
        <el-descriptions-item label="门店名称" :span="1">{{ currentItem?.storeName }}</el-descriptions-item>
        <el-descriptions-item label="期望到货" :span="1">{{ currentItem?.expectedArrivalTime }}</el-descriptions-item>
        <el-descriptions-item label="紧急程度" :span="1">
          <el-tag :type="getUrgencyTag(currentItem?.urgentLevel)" size="small">
            {{ getDictLabel('urgency_level', currentItem?.urgentLevel) }}
          </el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="单据状态" :span="1">
          <el-tag :type="getStatusTag(currentItem?.status)" size="small">
            {{ getDictLabel('audit_status', currentItem?.status) }}
          </el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="提交时间" :span="1">{{ currentItem?.createTime }}</el-descriptions-item>
        <el-descriptions-item label="备注说明" :span="2">{{ currentItem?.remark || '-' }}</el-descriptions-item>
      </el-descriptions>

      <div style="font-weight: 600; margin-bottom: 8px;">要货明细</div>
      <el-table :data="currentItem?.items || []" border size="small">
        <el-table-column type="index" label="序号" width="60" align="center" />
        <el-table-column prop="productName" label="商品名称" min-width="160" />
        <el-table-column prop="productCode" label="商品编码" width="120" />
        <el-table-column prop="specification" label="规格" width="100" />
        <el-table-column prop="unit" label="单位" width="70" align="center">
          <template #default="{ row }">{{ getDictLabel('product_unit', row.unit) }}</template>
        </el-table-column>
        <el-table-column prop="quantity" label="要货数量" width="100" align="center" />
      </el-table>

      <div style="font-weight: 600; margin: 16px 0 8px;">审核日志</div>
      <el-table :data="reviewLogs" border size="small" v-loading="logLoading">
        <el-table-column prop="reviewerName" label="审核人" width="100" align="center" />
        <el-table-column prop="reviewResult" label="审核结果" width="100" align="center">
          <template #default="{ row }">
            <el-tag :type="row.reviewResult === 0 ? 'success' : 'danger'" size="small">
              {{ row.reviewResult === 0 ? '通过' : '驳回' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="审核意见" min-width="200">
          <template #default="{ row }">
            {{ row.rejectReason || row.remark || '-' }}
          </template>
        </el-table-column>
        <el-table-column prop="createTime" label="审核时间" width="170" align="center" />
      </el-table>
      <el-empty v-if="!logLoading && reviewLogs.length === 0" description="暂无审核记录" />
    </el-dialog>

    <el-dialog v-model="showSummaryDialog" title="智能需求汇总" width="1200px" destroy-on-close @open="fetchAggregateProductList">
      <div style="margin-bottom: 16px; display: flex; align-items: center; gap: 16px;">
        <el-input 
          v-model="aggregateSearch.productName" 
          placeholder="请输入商品名称搜索" 
          style="width: 250px;"
          @keyup.enter="fetchAggregateProductList"
        />
        <el-button type="primary" @click="fetchAggregateProductList" :loading="aggregateLoading">查询</el-button>
        <el-button type="success" @click="showBatchInquiryDialog" :disabled="selectedProductIds.length === 0">发起询价</el-button>
        <span style="margin-left: auto; color: #666;">已选{{ selectedProductIds.length }}项</span>
      </div>
      <el-table :data="aggregateProductList" border v-loading="aggregateLoading" stripe @selection-change="handleAggregateSelectionChange" :row-key="(row: any) => row.productId">
        <el-table-column type="selection" width="55" align="center" :selectable="(row: any) => row.inquiryStatus === 0" />
        <el-table-column type="index" label="序号" width="60" align="center" />
        <el-table-column prop="productName" label="商品名称" min-width="200" />
        <el-table-column prop="specification" label="规格" width="120" />
        <el-table-column prop="unit" label="单位" width="70" align="center">
          <template #default="{ row }">{{ getDictLabel('product_unit', row.unit) }}</template>
        </el-table-column>
        <el-table-column prop="storeCount" label="门店数量" width="100" align="center" />
        <el-table-column prop="totalQuantity" label="总需求量" width="120" align="center" />
        <el-table-column prop="inquiryStatus" label="询价状态" width="100" align="center">
          <template #default="{ row }">
            <el-tag v-if="row.inquiryStatus === 0" type="warning" size="small">待询价</el-tag>
            <el-tag v-else-if="row.inquiryStatus === 1" type="primary" size="small">已询价</el-tag>
            <el-tag v-else-if="row.inquiryStatus === 2" type="success" size="small">已采购</el-tag>
          </template>
        </el-table-column>
      </el-table>
      <div style="margin-top: 16px; text-align: right;">
        <el-pagination
          v-model:current-page="aggregatePage.pageNum"
          v-model:page-size="aggregatePage.pageSize"
          :total="aggregatePage.total"
          :page-sizes="[10, 20, 50, 100]"
          layout="total, sizes, prev, pager, next, jumper"
          @size-change="fetchAggregateProductList"
          @current-change="fetchAggregateProductList"
        />
      </div>

      <el-dialog v-model="inquiryDialogVisible" title="发起询价" width="500px" append-to-body destroy-on-close>
        <el-form :model="inquiryForm" label-width="100px">
          <el-form-item label="截止日期" required>
            <el-date-picker v-model="inquiryForm.deadline" type="datetime" placeholder="选择报价截止日期" style="width:100%" />
          </el-form-item>
          <el-form-item label="询价有效期">
            <el-input-number v-model="inquiryForm.validDays" :min="1" :max="30" />
            <span style="margin-left: 8px;">天</span>
          </el-form-item>
          <el-form-item label="供货要求">
            <el-input v-model="inquiryForm.supplyRequirement" type="textarea" :rows="3" placeholder="请输入供货要求" />
          </el-form-item>
        </el-form>
        <template #footer>
          <el-button @click="inquiryDialogVisible = false">取消</el-button>
          <el-button type="primary" :loading="inquiryLoading" @click="handleBatchCreateInquiry">确认发起询价</el-button>
        </template>
      </el-dialog>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, onMounted } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { purchaseRequestApi, storeApi, inquiryApi } from '@/api'
import PageHeader from '@/components/PageHeader.vue'
import ContentCard from '@/components/ContentCard.vue'
import { useDict } from '@/utils/dict'

const { getDictLabel,getDictItems} = useDict()
const route = useRoute()

interface PurchaseRequestItem {
  id: number
  requestNo: string
  storeId: number
  storeName: string
  expectedArrivalTime: string
  urgentLevel: string
  remark: string
  status: string
  createTime: string
  items: PurchaseRequestItemDetail[]
}

interface PurchaseRequestItemDetail {
  id: number
  productName: string
  productCode: string
  specification: string
  unit: string
  quantity: number
  purchaseStatus?: string
}

interface ReviewLog {
  id: number
  requestId: number
  reviewerId: number
  reviewerName: string
  reviewResult: string
  reviewComment: string
  createTime: string
}

const loading = ref(false)
const submitLoading = ref(false)
const logLoading = ref(false)
const aggregateLoading = ref(false)
const inquiryLoading = ref(false)
const total = ref(0)
const tableData = ref<PurchaseRequestItem[]>([])
const selectedRows = ref<PurchaseRequestItem[]>([])
const reviewLogs = ref<ReviewLog[]>([])
const aggregateProductList = ref<any[]>([])
const selectedProductIds = ref<number[]>([])
const selectedInquiredProductIds = ref<number[]>([])
const storeList = ref<{ id: number; storeName: string }[]>([])

const aggregateSearch = reactive({
  productName: ''
})

const aggregatePage = reactive({
  pageNum: 1,
  pageSize: 10,
  total: 0
})

const reviewDialogVisible = ref(false)
const batchRejectDialogVisible = ref(false)
const detailDialogVisible = ref(false)
const showSummaryDialog = ref(false)
const inquiryDialogVisible = ref(false)
const reviewResult = ref<'pass' | 'reject'>('pass')
const rejectReason = ref('')
const currentItem = ref<PurchaseRequestItem | null>(null)

const inquiryForm = reactive({
  deadline: '',
  validDays: 7,
  supplyRequirement: ''
})

const pageParam = reactive({
  pageNum: 1,
  pageSize: 10
})

const filter = reactive({
  keyword: '',
  storeId: '',
  status: '',
  urgency: '',
  dateRange: [] as string[]
})

const fetchAggregateProductList = async () => {
  aggregateLoading.value = true
  try {
    const params = {
      pageNum: aggregatePage.pageNum,
      pageSize: aggregatePage.pageSize,
      productName: aggregateSearch.productName || undefined
    }
    const res:any = await purchaseRequestApi.getAggregateProductList(params)
    aggregateProductList.value = res.records || []
    aggregatePage.total = res.total || 0
    selectedProductIds.value = []
  } catch (error) {
    console.error('获取汇总商品列表失败:', error)
    ElMessage.error('获取汇总商品列表失败')
  } finally {
    aggregateLoading.value = false
  }
}

const handleAggregateSelectionChange = (selection: any[]) => {
  selectedProductIds.value = selection.map(item => item.productId)
  selectedInquiredProductIds.value = selection.filter(item => item.inquiryStatus === 1).map(item => item.productId)
}


const formatDateTime = (date: any) => {
  if (!date) return null
  const d = new Date(date)
  const year = d.getFullYear()
  const month = String(d.getMonth() + 1).padStart(2, '0')
  const day = String(d.getDate()).padStart(2, '0')
  const hours = String(d.getHours()).padStart(2, '0')
  const minutes = String(d.getMinutes()).padStart(2, '0')
  const seconds = String(d.getSeconds()).padStart(2, '0')
  return `${year}-${month}-${day} ${hours}:${minutes}:${seconds}`
}

const showBatchInquiryDialog = () => {
  if (selectedProductIds.value.length === 0) {
    return ElMessage.warning('请先选择要询价的商品')
  }
  inquiryForm.deadline = ''
  inquiryForm.validDays = 7
  inquiryForm.supplyRequirement = ''
  inquiryDialogVisible.value = true
}

const handleBatchCreateInquiry = async () => {
  if (selectedProductIds.value.length === 0) {
    return ElMessage.warning('请先选择要询价的商品')
  }
  if (!inquiryForm.deadline) {
    return ElMessage.warning('请选择截止日期')
  }
  inquiryLoading.value = true
  try {
    await inquiryApi.autoCreate({
      productIds: selectedProductIds.value,
      deadline: formatDateTime(inquiryForm.deadline),
      validDays: inquiryForm.validDays,
      supplyRequirement: inquiryForm.supplyRequirement
    })
    ElMessage.success('询价单已创建成功')
    inquiryDialogVisible.value = false
    fetchAggregateProductList()
  } catch (error: any) {
    ElMessage.error(error.message || '创建询价单失败')
  } finally {
    inquiryLoading.value = false
  }
}


const getUrgencyTag = (level?: string) => {
  const map: Record<string, string> = {
    normal: '', NORMAL: '',
    urgent: 'warning', URGENT: 'warning',
    emergency: 'danger', EMERGENCY: 'danger',
    low: 'info', LOW: 'info'
  }
  return map[level || ''] || 'info'
}


const getStatusTag = (status?: string) => {
  const map: Record<string, string> = {
    '0': 'warning',
    '1': 'success',
    '2': 'danger'
  }
  return map[status as string] || 'info'
}

const fetchData = async () => {
  loading.value = true
  try {
    const params: any = { ...pageParam }
    if (filter.keyword) params.keyword = filter.keyword
    if (filter.storeId) params.storeId = filter.storeId
    if (filter.status) params.status = filter.status
    if (filter.urgency) params.urgency = filter.urgency
    // 处理日期范围条件
    if (filter.dateRange && filter.dateRange.length === 2) {
      params.startTime = filter.dateRange[0]
      params.endTime = filter.dateRange[1]
    }
    const res:any = await purchaseRequestApi.getPendingList(params)
    tableData.value = res.records || []
    total.value = res.total || 0
  } catch (error) {
    console.error('获取要货单列表失败:', error)
    ElMessage.error('获取要货单列表失败')
    tableData.value = []
  } finally {
    loading.value = false
  }
}

const resetFilter = () => {
  Object.assign(filter, { keyword: '', storeId: '', status: '', urgency: '', dateRange: [] })
  pageParam.pageNum = 1
  fetchData()
}

const handleSelectionChange = (val: PurchaseRequestItem[]) => {
  selectedRows.value = val
}

const handleApprove = async (row: PurchaseRequestItem) => {
  currentItem.value = row
  reviewResult.value = 'pass'
  rejectReason.value = ''
  reviewDialogVisible.value = true
  
  if (row.id) {
    try {
      const res:any = await purchaseRequestApi.getDetail(row.id)
      currentItem.value = res
    } catch (error) {
      console.error('获取明细失败:', error)
    }
  }
}

const confirmReview = async () => {
  if (reviewResult.value === 'reject' && !rejectReason.value.trim()) {
    return ElMessage.warning('请输入驳回原因')
  }
  submitLoading.value = true
  try {
    await purchaseRequestApi.review({ 
      id: currentItem.value!.id, 
      approved: reviewResult.value === 'pass',
      remark: reviewResult.value === 'reject' ? rejectReason.value : ''
    })
    ElMessage.success(reviewResult.value === 'pass' ? '审核已通过' : '已驳回申请')
    reviewDialogVisible.value = false
    fetchData()
  } catch (error: any) {
    ElMessage.error(error.message || '操作失败')
  } finally {
    submitLoading.value = false
  }
}

const handleBatchApprove = () => {
  const pendingItems = selectedRows.value.filter(r => r.status === '0')
  if (pendingItems.length === 0) {
    return ElMessage.warning('请选择待审核的单据')
  }
  ElMessageBox.confirm(`确认批量通过选中的 ${pendingItems.length} 条申请吗？`, '提示', { type: 'warning' })
    .then(async () => {
      try {
        await purchaseRequestApi.batchReview({ ids: pendingItems.map(r => r.id), approved: true })
        ElMessage.success('批量审核成功')
        fetchData()
      } catch (error: any) {
        ElMessage.error(error.message || '操作失败')
      }
    }).catch(() => {})
}

const handleBatchReject = () => {
  const pendingItems = selectedRows.value.filter(r => r.status === '0')
  if (pendingItems.length === 0) {
    return ElMessage.warning('请选择待审核的单据')
  }
  rejectReason.value = ''
  batchRejectDialogVisible.value = true
}

const confirmBatchReject = async () => {
  if (!rejectReason.value.trim()) {
    return ElMessage.warning('请输入驳回原因')
  }
  const pendingItems = selectedRows.value.filter(r => r.status === '0')
  submitLoading.value = true
  try {
    await purchaseRequestApi.batchReview({ 
      ids: pendingItems.map(r => r.id), 
      approved: false, 
      remark: rejectReason.value 
    })
    ElMessage.success('批量驳回成功')
    batchRejectDialogVisible.value = false
    fetchData()
  } catch (error: any) {
    ElMessage.error(error.message || '操作失败')
  } finally {
    submitLoading.value = false
  }
}

const showDetailDialog = async (row: PurchaseRequestItem) => {
  currentItem.value = row
  detailDialogVisible.value = true
  reviewLogs.value = []
  if (row.id) {
    logLoading.value = true
    try {
      const res:any = await purchaseRequestApi.getDetail(row.id)
      currentItem.value = res
      const logRes:any = await purchaseRequestApi.getReviewLog({ requestId: row.id })
      reviewLogs.value = logRes || []
    } catch (error) {
      console.error('获取详情失败:', error)
    } finally {
      logLoading.value = false
    }
  }
}

onMounted(() => {
  // 从 URL 参数中读取 search 参数并填充到搜索框
  const searchParam = route.query.search as string
  if (searchParam) {
    filter.keyword = searchParam
  }
  
  fetchData()
  fetchStoreList()
})

const fetchStoreList = async () => {
  try {
    const res:any = await storeApi.getList({ pageNum: 1, pageSize: 1000 })
    storeList.value = res.records || []
  } catch (error) {
    console.error('获取门店列表失败:', error)
  }
}
</script>

<style scoped lang="scss">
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
  margin-bottom: 16px;
}

.pagination-bar {
  margin-top: 20px;
  display: flex;
  justify-content: flex-end;
}
</style>