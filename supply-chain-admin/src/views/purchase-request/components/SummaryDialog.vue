<template>
  <!--
    智能需求汇总弹窗：按商品聚合全部门店的要货需求，勾选待询价商品后可一键发起询价。
    只允许勾选"待询价"状态的行，已询价/已采购的行由后端标记不可再询。
  -->
  <el-dialog
    :model-value="visible"
    title="智能需求汇总"
    width="1100px"
    destroy-on-close
    @update:model-value="emit('update:visible', $event)"
    @open="handleOpen"
  >
    <div class="toolbar">
      <el-input
        v-model="searchName"
        placeholder="请输入商品名称搜索"
        clearable
        style="width: 240px"
        @keyup.enter="handleSearch"
        @clear="handleSearch"
      />
      <el-button type="primary" :loading="loading" @click="handleSearch">查询</el-button>
      <el-button v-permission="'inquiry:create'" type="success" :disabled="!selectedIds.length" @click="openInquiryDialog">发起询价</el-button>
      <span class="selection-hint" :class="{ 'is-empty': !selectedIds.length }">
        已选 {{ selectedIds.length }} 项
      </span>
    </div>

    <el-table
      :data="list"
      border
      v-loading="loading"
      :row-key="(row: AggregateProduct) => row.productId"
      @selection-change="handleSelectionChange"
    >
      <el-table-column type="selection" width="50" align="center" :selectable="canSelect" />
      <el-table-column type="index" label="序号" width="56" align="center" />
      <el-table-column prop="productName" label="商品名称" min-width="200" show-overflow-tooltip />
      <el-table-column prop="specification" label="规格" width="120" show-overflow-tooltip />
      <el-table-column label="单位" width="70" align="center">
        <template #default="{ row }">{{ getDictLabel('product_unit', row.unit) }}</template>
      </el-table-column>
      <el-table-column prop="storeCount" label="门店数量" width="90" align="center" />
      <el-table-column label="需求量（剩余/总）" width="180" align="center">
        <template #default="{ row }">
          <span class="qty-remaining">{{ formatQty(row.remainingQuantity ?? row.totalQuantity) }}</span>
          <span class="qty-total">/ {{ formatQty(row.totalQuantity) }}</span>
          <span v-if="Number(row.purchasedQuantity) > 0" class="qty-purchased">
            已直采 {{ formatQty(row.purchasedQuantity) }}
          </span>
        </template>
      </el-table-column>
      <el-table-column label="询价状态" width="100" align="center">
        <template #default="{ row }">
          <el-tag :type="inquiryTagType(row.inquiryStatus)" size="small">
            {{ inquiryStatusText(row.inquiryStatus) }}
          </el-tag>
        </template>
      </el-table-column>
      <template #empty>
        <el-empty :image-size="72" description="暂无待汇总的采购需求" />
      </template>
    </el-table>

    <div class="pagination-bar">
      <el-pagination
        v-model:current-page="page.pageNum"
        v-model:page-size="page.pageSize"
        :total="page.total"
        :page-sizes="[10, 20, 50, 100]"
        layout="total, sizes, prev, pager, next, jumper"
        @size-change="handleSizeChange"
        @current-change="loadList"
      />
    </div>

    <!-- 发起询价：收集截止时间与供货要求，提交后刷新汇总列表 -->
    <el-dialog v-model="inquiryVisible" title="发起询价" width="500px" append-to-body destroy-on-close>
      <AiShortlistPanel :product-ids="selectedIds" :pickable="false" @use-deadline="useShortlistDeadline" />
      <el-form :model="inquiryForm" label-width="100px">
        <el-form-item label="截止日期" required>
          <el-date-picker
            v-model="inquiryForm.deadline"
            type="datetime"
            value-format="YYYY-MM-DD HH:mm:ss"
            placeholder="选择报价截止日期"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="询价有效期">
          <el-input-number v-model="inquiryForm.validDays" :min="1" :max="30" />
          <span class="unit-hint">天</span>
        </el-form-item>
        <el-form-item label="供货要求">
          <el-input v-model="inquiryForm.supplyRequirement" type="textarea" :rows="3" placeholder="请输入供货要求" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="inquiryVisible = false">取消</el-button>
        <el-button v-permission="'inquiry:create'" type="primary" :loading="inquiryLoading" @click="submitInquiry">确认发起询价</el-button>
      </template>
    </el-dialog>
  </el-dialog>
</template>

<script setup lang="ts">
/**
 * 智能需求汇总弹窗：按商品聚合门店要货需求，勾选待询价商品一键发起询价。
 * 数据来源：purchaseRequestApi.getAggregateProductList / inquiryApi.autoCreate。
 */
import { reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import AiShortlistPanel from '@/views/inquiry/components/AiShortlistPanel.vue'
import { inquiryApi, purchaseRequestApi } from '@/api'
import { useDict } from '@/utils/dict'
import { formatDateTime } from '@/utils/date'
import { formatQty } from '@/utils/format'
import { INQUIRY_STATUS_TAGS, getStatusTagType } from '@/utils/status'
import type { AggregateProduct, PageResult } from '../types'

const props = defineProps<{
  visible: boolean
}>()

const emit = defineEmits<{
  'update:visible': [value: boolean]
}>()

const { getDictLabel } = useDict()

const loading = ref(false)
const list = ref<AggregateProduct[]>([])
const selectedIds = ref<number[]>([])
const searchName = ref('')
const page = reactive({ pageNum: 1, pageSize: 10, total: 0 })

const inquiryVisible = ref(false)
const inquiryLoading = ref(false)
const inquiryForm = reactive({
  deadline: '',
  validDays: 1,
  supplyRequirement: ''
})

/** 只有待询价（0）的商品可以勾选发起询价 */
const canSelect = (row: AggregateProduct) => row.inquiryStatus === 0

/** 询价状态文案：0 待询价 / 1 已询价 / 2 已采购 */
const INQUIRY_STATUS_TEXT: Record<number, string> = { 0: '待询价', 1: '已询价', 2: '已采购' }

const inquiryStatusText = (status: number) => INQUIRY_STATUS_TEXT[status] || '未知'

/** 询价状态 → 标签色 */
const inquiryTagType = (status: number) => getStatusTagType(INQUIRY_STATUS_TAGS, status)

/** 组合分页与搜索词拉取汇总商品列表 */
const loadList = async () => {
  loading.value = true
  try {
    const res = (await purchaseRequestApi.getAggregateProductList({
      pageNum: page.pageNum,
      pageSize: page.pageSize,
      productName: searchName.value || undefined
    })) as unknown as PageResult<AggregateProduct>
    list.value = res.records || []
    page.total = res.total || 0
    selectedIds.value = []
  } catch {
    list.value = []
  } finally {
    loading.value = false
  }
}

/** 每次打开弹窗回到第一页并清空条件，避免上次的筛选残留 */
const handleOpen = () => {
  searchName.value = ''
  page.pageNum = 1
  loadList()
}

const handleSearch = () => {
  page.pageNum = 1
  loadList()
}

/** 切换每页条数时回到第一页重新查询 */
const handleSizeChange = () => {
  page.pageNum = 1
  loadList()
}

const handleSelectionChange = (rows: AggregateProduct[]) => {
  selectedIds.value = rows.map((row) => row.productId)
}

const openInquiryDialog = () => {
  if (!selectedIds.value.length) return ElMessage.warning('请先选择要询价的商品')
  inquiryForm.deadline = ''
  inquiryForm.validDays = 1
  inquiryForm.supplyRequirement = ''
  inquiryVisible.value = true
}

/** 面板只改写表单里的截止日期，发起询价仍走原来的 autoCreate */
const useShortlistDeadline = (deadline: string) => {
  inquiryForm.deadline = deadline
}

const submitInquiry = async () => {
  if (!inquiryForm.deadline) return ElMessage.warning('请选择截止日期')
  inquiryLoading.value = true
  try {
    await inquiryApi.autoCreate({
      productIds: selectedIds.value,
      deadline: formatDateTime(inquiryForm.deadline),
      validDays: inquiryForm.validDays,
      supplyRequirement: inquiryForm.supplyRequirement
    })
    ElMessage.success('询价单已创建成功')
    inquiryVisible.value = false
    loadList()
  } catch (error: unknown) {
    // 错误提示由 request 拦截器统一弹出，页面不再重复 toast
  } finally {
    inquiryLoading.value = false
  }
}
</script>

<style scoped>
.toolbar {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 16px;
}

.selection-hint {
  margin-left: auto;
  font-size: 12px;
  color: #006be6;
}

.selection-hint.is-empty {
  color: #8a94a6;
}

.pagination-bar {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}

.unit-hint {
  margin-left: 8px;
  color: #5c6679;
}

.qty-remaining {
  font-weight: 600;
  color: #1b2233;
  font-variant-numeric: tabular-nums;
}

.qty-total {
  color: #8a94a6;
  font-variant-numeric: tabular-nums;
}

/* 已直采只出现在被占掉一部分的行里，用橙色提示「这条需求已经被买走一截」 */
.qty-purchased {
  margin-left: 6px;
  padding: 0 6px;
  font-size: 12px;
  color: #b54708;
  background: #fef4e6;
  border-radius: 999px;
  white-space: nowrap;
}
</style>
