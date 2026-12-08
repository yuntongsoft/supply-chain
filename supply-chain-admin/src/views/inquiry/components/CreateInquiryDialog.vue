<template>
  <BaseDialog :model-value="visible" @update:model-value="$emit('update:visible', $event)" title="创建询价单" width="1000px">
    <el-steps :active="currentStep" align-center style="margin: 10px 0 30px">
      <el-step title="配置参数" />
      <el-step title="选择需求" />
      <el-step v-if="config.mode === '1'" title="选择供应商" />
      <el-step v-else title="确认提交" />
    </el-steps>
    <div v-if="currentStep === 0" class="step-content">
      <el-form :model="config" label-width="100px" :rules="rules" ref="formRef">
        <el-form-item label="询价方式" prop="mode">
          <el-radio-group v-model="config.mode">
            <el-radio v-for="item in getDictItems('inquiry_mode')" :key="item.itemCode" :value="item.itemCode">{{item.itemLabel}}</el-radio>
          </el-radio-group>
          <div style="margin-top: 8px; color: #5c6679; font-size: 13px;">
            <span v-if="config.mode === '0'">自动询价：系统根据商品与供应商的绑定关系自动匹配供应商</span>
            <span v-else>手动询价：人工选择特定供应商进行询价</span>
          </div>
        </el-form-item>
        <el-form-item label="截止日期" prop="deadline">
          <el-date-picker v-model="config.deadline" type="datetime" value-format="YYYY-MM-DD HH:mm:ss" :disabled-date="disabledDeadlineDate" placeholder="选择报价截止日期" style="width:100%" />
        </el-form-item>
        <el-form-item label="有效期（天）" prop="validDays">
          <el-input-number v-model="config.validDays" :min="1" :max="30" />
        </el-form-item>
        <el-form-item label="供货要求">
          <el-input v-model="config.supplyRequirement" type="textarea" :rows="4" placeholder="请输入供货要求，如：含税含运费、交货周期等" />
        </el-form-item>
      </el-form>
    </div>

    <div v-if="currentStep === 1" class="step-content">
      <div style="margin-bottom: 16px; display: flex; align-items: center; gap: 16px;">
        <el-input 
          v-model="demandSearch.productName" 
          placeholder="请输入商品名称搜索" 
          style="width: 250px;"
          @keyup.enter="fetchDemandList"
        />
        <el-button type="primary" @click="fetchDemandList" :loading="demandLoading">查询</el-button>
        <span style="margin-left: auto; color: #5c6679;">已选{{ selectedDemands.length }}项</span>
      </div>
      <el-table ref="demandTableRef" :data="demandList" border stripe @selection-change="handleDemandSelect" highlight-current-row v-loading="demandLoading" row-key="productId">
        <el-table-column type="selection" width="50" align="center" :reserve-selection="true" />
        <el-table-column type="index" label="序号" width="60" align="center" />
        <el-table-column prop="productName" label="商品名称" min-width="150" />
        <el-table-column prop="productCode" label="商品编码" width="120" />
        <el-table-column prop="specification" label="规格" width="120" />
        <el-table-column prop="unit" label="单位" width="80" align="center">
          <template #default="{ row }">
            <el-tag size="small">{{ getDictLabel('product_unit', row.unit) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="storeCount" label="门店数量" width="100" align="center" />
        <el-table-column label="需求量（剩余/总）" width="170" align="center">
          <template #default="{ row }">
            <span class="qty-remaining">{{ formatQty(row.remainingQuantity ?? row.totalQuantity) }}</span>
            <span class="qty-total">/ {{ formatQty(row.totalQuantity) }}</span>
          </template>
        </el-table-column>
      </el-table>
      <div style="margin-top: 16px; text-align: right;">
        <el-pagination
          v-model:current-page="demandPage.pageNum"
          v-model:page-size="demandPage.pageSize"
          :total="demandPage.total"
          :page-sizes="[10, 20, 50, 100]"
          layout="total, sizes, prev, pager, next, jumper"
          @size-change="handleDemandSizeChange"
          @current-change="fetchDemandList"
        />
      </div>
    </div>

    <div v-if="currentStep === 2 && config.mode === '1'" class="step-content">
      <AiShortlistPanel
        :product-ids="selectedProductIds"
        @apply="applyShortlist"
        @use-deadline="useShortlistDeadline"
      />
      <div class="step-tip">选择要询价的供应商（可多选）</div>
      <el-table ref="supplierTableRef" :data="supplierList" border stripe @selection-change="handleSupplierSelect" highlight-current-row v-loading="supplierLoading" row-key="id">
        <el-table-column type="selection" width="50" align="center" :reserve-selection="true" />
        <el-table-column prop="supplierName" label="供应商名称" min-width="200" />
        <el-table-column prop="contactName" label="联系人" width="100" />
        <el-table-column prop="contactPhone" label="联系电话" width="130" />
        <el-table-column label="状态" width="80" align="center">
          <template #default="{ row }">
            <el-tag :type="row.status === '0' ? 'success' : 'danger'" size="small">{{ row.status === '0' ? '启用' : '禁用' }}</el-tag>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <!-- 自动询价的确认页面 -->
    <div v-if="currentStep === 2 && config.mode === '0'" class="step-content">
      <AiShortlistPanel
        :product-ids="selectedProductIds"
        :pickable="false"
        @use-deadline="useShortlistDeadline"
      />
      <div class="confirm-summary">
        <h4 style="margin-bottom: 16px;">询价单信息确认</h4>
        <el-row :gutter="20">
          <el-col :span="12">
            <div class="info-item">
              <span class="label">询价方式：</span>
              <span class="value">自动询价</span>
            </div>
          </el-col>
          <el-col :span="12">
            <div class="info-item">
              <span class="label">截止日期：</span>
              <span class="value">{{ config.deadline }}</span>
            </div>
          </el-col>
          <el-col :span="12">
            <div class="info-item">
              <span class="label">有效天数：</span>
              <span class="value">{{ config.validDays }} 天</span>
            </div>
          </el-col>
          <el-col :span="12">
            <div class="info-item">
              <span class="label">商品数量：</span>
              <span class="value">{{ selectedDemands.length }} 种</span>
            </div>
          </el-col>
          <el-col :span="24">
            <div class="info-item">
              <span class="label">供货要求：</span>
              <span class="value">{{ config.supplyRequirement || '-' }}</span>
            </div>
          </el-col>
        </el-row>
        <h4 style="margin-top: 20px; margin-bottom: 12px;">商品清单</h4>
        <el-table :data="selectedDemands" border stripe size="small">
          <el-table-column type="index" label="序号" width="60" align="center" />
          <el-table-column prop="productName" label="商品名称" min-width="150" />
          <el-table-column prop="specification" label="规格" width="120" />
          <el-table-column label="需求量（剩余/总）" width="170" align="center">
            <template #default="{ row }">
              <span class="qty-remaining">{{ formatQty(row.remainingQuantity ?? row.totalQuantity) }}</span>
              <span class="qty-total">/ {{ formatQty(row.totalQuantity) }}</span>
            </template>
          </el-table-column>
        </el-table>
      </div>
    </div>

    <template #footer>
      <div class="dialog-footer">
        <el-button v-if="currentStep > 0" @click="currentStep--">上一步</el-button>
        <el-button 
          v-if="(currentStep < 1) || (currentStep === 1 && config.mode === '1')" 
          type="primary" 
          @click="handleNext"
        >下一步</el-button>
        <el-button v-else-if="currentStep >= 1" type="primary" :loading="submitLoading" @click="handleSubmit">提交询价</el-button>
        <el-button @click="$emit('update:visible', false)">取消</el-button>
      </div>
    </template>
  </BaseDialog>
</template>

<script setup lang="ts">
import { ref, reactive, computed, watch, nextTick } from 'vue'
import BaseDialog from '@/components/BaseDialog.vue'
import AiShortlistPanel from './AiShortlistPanel.vue'
import { tickShortlistSuppliers } from './quoteCompareHelpers'
import { ElMessage, FormInstance, FormRules } from 'element-plus'
import { purchaseRequestApi, supplierApi, inquiryApi } from '@/api'
import { useDict } from '@/utils/dict'
import { formatQty } from '@/utils/format'
import type { DemandProductRow, PagedResult, SupplierRow } from '../types'

const { getDictLabel,getDictItems } = useDict()
const props = defineProps<{ visible: boolean }>()
const emit = defineEmits<{ 'update:visible': [value: boolean]; 'success': [] }>()

const currentStep = ref(0)
const submitLoading = ref(false)
const demandLoading = ref(false)
const supplierLoading = ref(false)
const demandTableRef = ref()
const supplierTableRef = ref()
const formRef = ref<FormInstance>()

const demandList = ref<DemandProductRow[]>([])
const supplierList = ref<SupplierRow[]>([])
const selectedDemands = ref<DemandProductRow[]>([])
const selectedSuppliers = ref<SupplierRow[]>([])

const config = reactive({
  mode: '0',
  deadline: '',
  validDays: 1,
  supplyRequirement: ''
})

// 商品搜索条件
const demandSearch = reactive({
  productName: ''
})

// 商品分页参数
const demandPage = reactive({
  pageNum: 1,
  pageSize: 10,
  total: 0
})

const rules: FormRules = {
  deadline: [{ required: true, message: '请选择截止日期', trigger: 'change' }],
  validDays: [{ required: true, message: '请输入有效期天数', trigger: 'blur' }]
}

const formatDateTime = (date: string) => {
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

/** 选择器回传 'YYYY-MM-DD HH:mm:ss' 字符串，手工解析避免各浏览器 new Date 行为差异 */
const parseDeadline = (value: string) => {
  if (!value) return null
  const d = new Date(String(value).replace(/-/g, '/'))
  return isNaN(d.getTime()) ? null : d
}

/** 历史日期不可选，当天可继续选（只要时间晚于当前） */
const disabledDeadlineDate = (date: Date) => {
  const today = new Date()
  today.setHours(0, 0, 0, 0)
  return date.getTime() < today.getTime()
}

/** 截止时间必须晚于当前时间，与后端校验保持一致 */
const deadlineExpired = () => {
  const d = parseDeadline(config.deadline)
  return !!d && d.getTime() <= Date.now()
}

const handleDemandSizeChange = () => {
  demandPage.pageNum = 1
  fetchDemandList()
}

const fetchDemandList = async () => {
  demandLoading.value = true
  try {
    const selectedIds = selectedDemands.value.map(item => item.productId)
    const params = {
      pageNum: demandPage.pageNum,
      pageSize: demandPage.pageSize,
      keyword: demandSearch.productName
    }
    const res = (await purchaseRequestApi.getAggregateProductList(params)) as PagedResult<DemandProductRow>
    demandList.value = res.records || []
    demandPage.total = res.total || 0
    await nextTick()
    if (selectedIds.length > 0) {
      selectedIds.forEach((productId: number) => {
        const row = demandList.value.find(item => item.productId === productId)
        if (row) {
          demandTableRef.value?.toggleRowSelection(row, true)
        }
      })
    }
  } catch (error) {
    demandList.value = []
    demandPage.total = 0
  } finally {
    demandLoading.value = false
  }
}

const fetchSupplierList = async () => {
  supplierLoading.value = true
  try {
    const res = (await supplierApi.getList({ pageNum: 1, pageSize: 100 })) as PagedResult<SupplierRow>
    supplierList.value = res.records || []
  } catch (error) {
    supplierList.value = []
  } finally {
    supplierLoading.value = false
  }
}

watch(() => props.visible, (val) => {
  if (val) {
    currentStep.value = 0
    selectedDemands.value = []
    selectedSuppliers.value = []
    fetchDemandList()
    fetchSupplierList()
  }
})

watch(currentStep, async (val) => {
  if (val === 0 && selectedDemands.value.length > 0) {
    await nextTick()
    selectedDemands.value.forEach(item => {
      const row = demandList.value.find(d => d.id === item.id)
      if (row) {
        demandTableRef.value?.toggleRowSelection(row, true)
      }
    })
  }
  if (val === 1 && selectedSuppliers.value.length > 0) {
    await nextTick()
    selectedSuppliers.value.forEach(item => {
      const row = supplierList.value.find(s => s.id === item.id)
      if (row) {
        supplierTableRef.value?.toggleRowSelection(row, true)
      }
    })
  }
})

const handleDemandSelect = (selection: DemandProductRow[]) => {
  selectedDemands.value = selection
}

const handleSupplierSelect = (selection: SupplierRow[]) => {
  selectedSuppliers.value = selection
}

const selectedProductIds = computed(() => selectedDemands.value.map(item => item.productId))

const applyShortlist = (supplierIds: number[]) => {
  const missing = tickShortlistSuppliers(supplierTableRef.value, supplierList.value, selectedSuppliers.value, supplierIds)
  if (missing > 0) {
    ElMessage.warning(`建议名单里有 ${missing} 家不在当前列表，需手工勾选`)
  }
}

const useShortlistDeadline = (deadline: string) => {
  config.deadline = deadline
  ElMessage.success(`截止日期已改为 ${deadline.slice(0, 16)}`)
}

const fetchSuppliersByProducts = async () => {
  const productIds = selectedDemands.value.map(d => d.productId).filter((id: number) => id != null)
  if (productIds.length === 0) {
    supplierList.value = []
    return
  }
  supplierLoading.value = true
  try {
    const selectedSupplierIds = selectedSuppliers.value.map(s => s.id)
    const res = (await supplierApi.getByProducts(productIds)) as SupplierRow[] | null
    supplierList.value = res || []
    await nextTick()
    selectedSupplierIds.forEach((id: number) => {
      const row = supplierList.value.find(s => s.id === id)
      if (row) {
        supplierTableRef.value?.toggleRowSelection(row, true)
      }
    })
  } catch (error) {
    supplierList.value = []
  } finally {
    supplierLoading.value = false
  }
}

const handleNext = () => {
  if (currentStep.value === 0) {
    //配置参数，检查截止日期和有效天数
    if (!config.deadline) {
      ElMessage.warning('请选择截止日期')
      return
    }
    if (deadlineExpired()) {
      ElMessage.warning('截止时间必须晚于当前时间')
      return
    }
    if (!config.validDays) {
      ElMessage.warning('请输入有效期天数')
      return
    }
    // 重置商品分页
    demandPage.pageNum = 1
    fetchDemandList()
  } else if (currentStep.value === 1) {
    //选择商品需求
    if (selectedDemands.value.length === 0) {
      ElMessage.warning('请至少选择一项需求')
      return
    }
    // 如果是手动询价，需要获取供应商列表
    if (config.mode === '1') {
      fetchSuppliersByProducts()
    }
  } else if (currentStep.value === 2 && config.mode === '1') {
    //手动询价需要选择供应商
    if (selectedSuppliers.value.length === 0) {
      ElMessage.warning('请至少选择一家供应商')
      return
    }
  }
  currentStep.value++
}

const handleSubmit = async () => {
  if (!config.deadline) {
    ElMessage.warning('请选择截止日期')
    return
  }
  if (deadlineExpired()) {
    ElMessage.warning('截止时间必须晚于当前时间')
    return
  }
  submitLoading.value = true
  try {
    const deadline = formatDateTime(config.deadline)!
    const productIds = selectedDemands.value.map(d => d.productId)
    if (config.mode === '1') {
      await inquiryApi.manualCreate({
        productIds,
        supplierIds: selectedSuppliers.value.map(s => s.id),
        deadline,
        validDays: config.validDays,
        supplyRequirement: config.supplyRequirement
      })
    } else {
      await inquiryApi.autoCreate({
        productIds,
        deadline,
        validDays: config.validDays,
        supplyRequirement: config.supplyRequirement
      })
    }
    ElMessage.success('询价单创建成功')
    emit('update:visible', false)
    emit('success')
  } catch (error) {
    // 错误提示由 request 拦截器统一弹出，页面不再重复 toast
  } finally {
    submitLoading.value = false
  }
}
</script>

<style scoped>
.step-content {
  padding: 10px 0;
  min-height: 300px;
}
.step-tip {
  margin-bottom: 12px;
  color: #8a94a6;
  font-size: 13px;
}
.dialog-footer {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
}
/* 剩余需求是询价数量的真实分母，总量只做参照，弱化显示 */
.qty-remaining {
  color: #1d2939;
  font-weight: 600;
}
.qty-total {
  margin-left: 4px;
  color: #8a94a6;
}
</style>