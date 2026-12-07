<template>
  <BaseDialog :model-value="visible" @update:model-value="$emit('update:visible', $event)" title="直接发起供应商询价" width="1000px">
    <el-steps :active="currentStep" align-center style="margin: 10px 0 30px">
      <el-step title="配置参数" />
      <el-step title="选择商品" />
      <el-step title="选择供应商" />
      <el-step title="确认提交" />
    </el-steps>

    <!-- Step 0: 配置参数 -->
    <div v-if="currentStep === 0" class="step-content">
      <el-alert
          title="直接发起供应商询价"
          description="不依赖门店要货汇总，直接选择商品和供应商发起询价。中标后手动填写各门店要货数量，生成采购订单。"
          type="info"
          :closable="false"
          style="margin-bottom: 16px"
      />
      <el-form :model="config" label-width="100px" :rules="rules" ref="formRef">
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

    <!-- Step 1: 选择商品 -->
    <div v-if="currentStep === 1" class="step-content">
      <div style="margin-bottom: 16px; display: flex; align-items: center; gap: 16px;">
        <el-tree-select
            v-model="productSearch.categoryId"
            :data="categoryTree"
            :props="{ label: 'label', value: 'id', children: 'children' }"
            placeholder="选择分类"
            clearable
            check-strictly
            filterable
            style="width: 200px;"
            @change="fetchProductList"
        />
        <el-input
            v-model="productSearch.keyword"
            placeholder="商品名称/编码搜索"
            style="width: 250px;"
            @keyup.enter="fetchProductList"
        />
        <el-button type="primary" @click="fetchProductList" :loading="productLoading">查询</el-button>
        <span style="margin-left: auto; color: #5c6679;">已选{{ selectedProducts.length }}项</span>
      </div>
      <el-table
          ref="productTableRef"
          :data="productList"
          border
          stripe
          @selection-change="handleProductSelect"
          highlight-current-row
          v-loading="productLoading"
          row-key="id"
      >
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
        <el-table-column label="要货数量" width="150" align="center">
          <template #default="{ row }">
            <el-input-number
                v-model="productQuantities[row.id]"
                :min="1"
                :precision="0"
                size="small"
                controls-position="right"
                placeholder="请输入"
                style="width: 100%"
            />
          </template>
        </el-table-column>
      </el-table>
      <div style="margin-top: 16px; text-align: right;">
        <el-pagination
            v-model:current-page="productPage.pageNum"
            v-model:page-size="productPage.pageSize"
            :total="productPage.total"
            :page-sizes="[10, 20, 50, 100]"
            layout="total, sizes, prev, pager, next"
            @size-change="handleProductSizeChange"
            @current-change="fetchProductList"
        />
      </div>
    </div>

    <!-- Step 2: 选择供应商 -->
    <div v-if="currentStep === 2" class="step-content">
      <AiShortlistPanel
        :product-ids="selectedProductIds"
        @apply="applyShortlist"
        @use-deadline="useShortlistDeadline"
      />
      <div class="step-tip">选择要询价的供应商（可多选，仅显示已选商品关联的供应商）</div>
      <div style="margin-bottom: 16px; display: flex; align-items: center; gap: 16px;">
        <el-input
            v-model="supplierSearch.keyword"
            placeholder="供应商名称搜索"
            style="width: 250px;"
            @keyup.enter="fetchSupplierList"
        />
        <el-button type="primary" @click="fetchSupplierList" :loading="supplierLoading">查询</el-button>
        <span style="margin-left: auto; color: #5c6679;">已选{{ selectedSuppliers.length }}项</span>
      </div>
      <el-table
          ref="supplierTableRef"
          :data="supplierList"
          border
          stripe
          @selection-change="handleSupplierSelect"
          highlight-current-row
          v-loading="supplierLoading"
          row-key="id"
      >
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

    <!-- Step 3: 确认提交 -->
    <div v-if="currentStep === 3" class="step-content">
      <div class="confirm-summary">
        <h4 style="margin-bottom: 16px;">询价单信息确认</h4>
        <el-row :gutter="20">
          <el-col :span="12">
            <div class="info-item">
              <span class="label">询价方式：</span>
              <span class="value">直接询价</span>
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
              <span class="value">{{ selectedProducts.length }} 种</span>
            </div>
          </el-col>
          <el-col :span="12">
            <div class="info-item">
              <span class="label">供应商数：</span>
              <span class="value">{{ selectedSuppliers.length }} 家</span>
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
        <el-table :data="selectedProducts" border stripe size="small">
          <el-table-column type="index" label="序号" width="60" align="center" />
          <el-table-column prop="productName" label="商品名称" min-width="150" />
          <el-table-column prop="productCode" label="商品编码" width="120" />
          <el-table-column prop="specification" label="规格" width="120" />
          <el-table-column label="要货数量" width="110" align="center">
            <template #default="{ row }">{{ productQuantities[row.id] || '-' }}</template>
          </el-table-column>
        </el-table>
        <h4 style="margin-top: 20px; margin-bottom: 12px;">供应商清单</h4>
        <el-table :data="selectedSuppliers" border stripe size="small">
          <el-table-column type="index" label="序号" width="60" align="center" />
          <el-table-column prop="supplierName" label="供应商名称" min-width="200" />
          <el-table-column prop="contactName" label="联系人" width="100" />
          <el-table-column prop="contactPhone" label="联系电话" width="130" />
        </el-table>
      </div>
    </div>

    <template #footer>
      <div class="dialog-footer">
        <el-button v-if="currentStep > 0" @click="currentStep--">上一步</el-button>
        <el-button v-if="currentStep < 3" type="primary" @click="handleNext">下一步</el-button>
        <el-button v-if="currentStep === 3" type="primary" :loading="submitLoading" @click="handleSubmit">提交询价</el-button>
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
import { productApi, supplierApi, inquiryApi } from '@/api'
import { useDict } from '@/utils/dict'
import type { CategoryTreeNode, PagedResult, ProductRow, SupplierRow } from '../types'

const { getDictLabel } = useDict()
const props = defineProps<{ visible: boolean }>()
const emit = defineEmits<{ 'update:visible': [value: boolean]; 'success': [] }>()

const currentStep = ref(0)
const submitLoading = ref(false)
const productLoading = ref(false)
const supplierLoading = ref(false)
const productTableRef = ref()
const supplierTableRef = ref()
const formRef = ref<FormInstance>()

const productList = ref<ProductRow[]>([])
const supplierList = ref<SupplierRow[]>([])
const selectedProducts = ref<ProductRow[]>([])
const selectedSuppliers = ref<SupplierRow[]>([])
const productQuantities = reactive<Record<number, number>>({})
const categoryTree = ref<CategoryTreeNode[]>([])

const config = reactive({
  deadline: '',
  validDays: 1,
  supplyRequirement: ''
})

const productSearch = reactive({
  keyword: '',
  categoryId: null as number | null
})

const productPage = reactive({
  pageNum: 1,
  pageSize: 10,
  total: 0
})

const supplierSearch = reactive({
  keyword: ''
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

const handleProductSizeChange = () => {
  productPage.pageNum = 1
  fetchProductList()
}

const fetchProductList = async () => {
  productLoading.value = true
  try {
    const selectedIds = selectedProducts.value.map(item => item.id)
    const params: { pageNum: number; pageSize: number; keyword: string; status: string; categoryId?: number } = {
      pageNum: productPage.pageNum,
      pageSize: productPage.pageSize,
      keyword: productSearch.keyword,
      status: '0'
    }
    if (productSearch.categoryId) {
      params.categoryId = productSearch.categoryId
    }
    const res = (await productApi.getList(params)) as PagedResult<ProductRow>
    productList.value = res.records || []
    productPage.total = res.total || 0
    await nextTick()
    if (selectedIds.length > 0) {
      selectedIds.forEach((id: number) => {
        const row = productList.value.find(item => item.id === id)
        if (row) {
          productTableRef.value?.toggleRowSelection(row, true)
        }
      })
    }
  } catch (error) {
    productList.value = []
    productPage.total = 0
  } finally {
    productLoading.value = false
  }
}

const fetchCategoryTree = async () => {
  try {
    const res = (await productApi.getCategoryTree()) as CategoryTreeNode[] | null
    categoryTree.value = res || []
  } catch (error) {
    console.error('获取分类树失败', error)
    categoryTree.value = []
  }
}

const fetchSupplierList = async () => {
  supplierLoading.value = true
  try {
    // 根据已选商品获取关联供应商，而非获取全部供应商
    const productIds = selectedProducts.value.map(p => p.id)
    if (productIds.length === 0) {
      supplierList.value = []
      return
    }
    let res = (await supplierApi.getByProducts(productIds)) as SupplierRow[]
    // 前端搜索过滤
    if (supplierSearch.keyword) {
      const kw = supplierSearch.keyword.toLowerCase()
      res = res.filter(s =>
          (s.supplierName || '').toLowerCase().includes(kw)
      )
    }
    supplierList.value = res || []
  } catch (error) {
    supplierList.value = []
  } finally {
    supplierLoading.value = false
  }
}

watch(() => props.visible, (val) => {
  if (val) {
    currentStep.value = 0
    selectedProducts.value = []
    selectedSuppliers.value = []
    Object.keys(productQuantities).forEach((key) => delete productQuantities[Number(key)])
    supplierList.value = []
    config.deadline = ''
    config.validDays = 1
    config.supplyRequirement = ''
    productSearch.keyword = ''
    productSearch.categoryId = null
    supplierSearch.keyword = ''
    productPage.pageNum = 1
    fetchCategoryTree()
    fetchProductList()
  }
})

const handleProductSelect = (selection: ProductRow[]) => {
  selectedProducts.value = selection
}

const handleSupplierSelect = (selection: SupplierRow[]) => {
  selectedSuppliers.value = selection
}

const selectedProductIds = computed(() => selectedProducts.value.map(p => p.id))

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

const handleNext = async () => {
  if (currentStep.value === 0) {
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
    productPage.pageNum = 1
    fetchProductList()
  } else if (currentStep.value === 1) {
    if (selectedProducts.value.length === 0) {
      ElMessage.warning('请至少选择一个商品')
      return
    }
    const missingQuantity = selectedProducts.value.find(p => !(productQuantities[p.id] > 0))
    if (missingQuantity) {
      ElMessage.warning(`请输入「${missingQuantity.productName}」的要货数量`)
      return
    }
    // 进入供应商选择步骤时，根据已选商品获取关联供应商
    supplierSearch.keyword = ''
    selectedSuppliers.value = []
    await fetchSupplierList()
  } else if (currentStep.value === 2) {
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
    await inquiryApi.directCreate({
      productIds: selectedProducts.value.map(p => p.id),
      productQuantities: Object.fromEntries(
          selectedProducts.value.map(p => [p.id, productQuantities[p.id]])
      ),
      supplierIds: selectedSuppliers.value.map(s => s.id),
      deadline,
      validDays: config.validDays,
      supplyRequirement: config.supplyRequirement
    })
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
.info-item {
  margin-bottom: 12px;
}
.info-item .label {
  color: #8a94a6;
  margin-right: 8px;
}
.info-item .value {
  color: #1b2233;
}
</style>
