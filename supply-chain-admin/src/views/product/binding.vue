<template>
  <div class="binding">
    <PageHeader title="供应商绑定" description="维护商品与供应商的供货绑定关系" />

    <div class="binding-layout">
      <ContentCard class="category-tree">
        <div class="tree-title">商品分类</div>
        <el-input v-model="treeFilter" placeholder="搜索分类" size="small" style="margin-bottom: 12px" clearable />
        <el-tree
          ref="treeRef"
          :data="categoryTree"
          :props="{ label: 'label', children: 'children' }"
          :filter-node-method="filterNode"
          node-key="id"
          default-expand-all
          highlight-current
          @node-click="handleNodeClick"
        />
      </ContentCard>

      <ContentCard class="binding-table">
        <FilterBar>
          <el-input v-model="search" placeholder="搜索商品名称/编码" clearable style="width: 240px" @keyup.enter="fetchData()" />
          <el-button type="primary" :loading="loading" @click="fetchData()">查询</el-button>
        </FilterBar>

        <el-table :data="tableData" border stripe highlight-current-row v-loading="loading">
          <el-table-column type="index" label="序号" width="60" align="center" />
          <el-table-column prop="productCode" label="商品编码" width="140" />
          <el-table-column prop="productName" label="商品名称" min-width="180" />
          <el-table-column prop="brand" label="品牌" width="100" />
          <el-table-column prop="specification" label="规格" width="120" />
          <el-table-column prop="categoryName" label="品类" width="100" />
          <el-table-column prop="bindCount" label="绑定供应商数" width="120" align="center" />
          <el-table-column prop="mainSuppliers" label="主供供应商" min-width="180" show-overflow-tooltip />
          <el-table-column prop="backupSuppliers" label="备选供应商" min-width="180" show-overflow-tooltip />
          <el-table-column label="操作" width="200" fixed="right">
            <template #default="{ row }">
              <el-button v-permission="'product:binding:edit'" type="primary" link size="small" @click="handleEdit(row)">编辑绑定</el-button>
              <el-button v-permission="'product:binding:edit'" type="danger" link size="small" @click="handleUnbind(row)" :disabled="row.bindCount === 0">解绑</el-button>
            </template>
          </el-table-column>
        </el-table>

        <div class="pagination-bar">
          <el-pagination
            layout="total, prev, pager, next"
            :total="total"
            :current-page="pageNum"
            :page-size="pageSize"
            @current-change="handlePageChange"
          />
        </div>
      </ContentCard>
    </div>

    <BaseDialog v-model="showDialog" :title="isEdit ? '编辑供应商绑定' : '新增供应商绑定'" width="900px">
      <div class="product-info" v-if="currentProduct">
        <el-descriptions :column="4" border>
          <el-descriptions-item label="商品编码">{{ currentProduct.productCode }}</el-descriptions-item>
          <el-descriptions-item label="商品名称">{{ currentProduct.productName }}</el-descriptions-item>
          <el-descriptions-item label="品牌">{{ currentProduct.brand || '-' }}</el-descriptions-item>
          <el-descriptions-item label="规格">{{ currentProduct.specification || '-' }}</el-descriptions-item>
        </el-descriptions>
      </div>

      <div class="supplier-select">
        <div class="section-title">选择供应商</div>
        <div class="search-bar">
          <el-input v-model="supplierSearch" placeholder="搜索供应商" clearable class="search-input" @keyup.enter="handleSupplierSearch()" />
          <el-button type="primary" @click="handleSupplierSearch()">搜索</el-button>
          <el-button @click="handleSupplierReset()">重置</el-button>
        </div>

        <el-table ref="supplierTableRef" :data="supplierList" row-key="id" border stripe height="300" @selection-change="handleSupplierSelect" class="supplier-table">
          <el-table-column type="selection" width="50" reserve-selection />
          <el-table-column prop="supplierCode" label="供应商编码" width="140" />
          <el-table-column prop="supplierName" label="供应商名称" min-width="200" />
          <el-table-column prop="contactName" label="联系人" width="100" />
          <el-table-column prop="contactPhone" label="联系电话" width="130" />
          <el-table-column prop="level" label="等级" width="80" align="center">
            <template #default="{ row }">
              <el-tag v-if="row.level === 'A'" type="success" size="small">{{getDictLabel('level', row.level)}}</el-tag>
              <el-tag v-else-if="row.level === 'B'" type="warning" size="small">{{getDictLabel('level', row.level)}}</el-tag>
              <el-tag v-else-if="row.level === 'C'" type="danger" size="small">{{getDictLabel('level', row.level)}}</el-tag>
              <span v-else>{{ row.level || '-' }}</span>
            </template>
          </el-table-column>
        </el-table>
        <el-pagination
          v-if="supplierTotal > 0"
          v-model:current-page="supplierPageNum"
          v-model:page-size="supplierPageSize"
          :total="supplierTotal"
          layout="prev, pager, next, jumper, ->, total"
          @size-change="handleSupplierSizeChange"
          @current-change="fetchSuppliers"
          class="supplier-pagination"
        />
      </div>

      <div class="binding-edit" v-if="selectedSuppliers.length > 0 || currentBindings.length > 0">
        <div class="section-title">绑定设置</div>
        <el-table :data="bindingEditList" border stripe max-height="300" class="binding-edit-table">
          <el-table-column prop="supplierName" label="供应商名称" min-width="200" />
          <el-table-column prop="supplierType" label="类型" width="200" align="center">
            <template #default="{ row }">
              <el-radio-group v-model="row.supplierType" size="small">
                <el-radio-button v-for="item in getDictItems('supplier_type')" :key="item.itemCode" :value="item.itemValue" >{{item.itemLabel}}</el-radio-button>
              </el-radio-group>
            </template>
          </el-table-column>
          <el-table-column prop="supplyPrice" label="供货价(元)" width="120">
            <template #default="{ row }">
              <el-input-number v-model="row.supplyPrice" :precision="2" :step="0.1" :min="0" size="small" style="width: 100%" />
            </template>
          </el-table-column>
          <el-table-column prop="supplyCycle" label="供货周期(天)" width="130">
            <template #default="{ row }">
              <el-input-number v-model="row.supplyCycle" :min="1" size="small" style="width: 100%" />
            </template>
          </el-table-column>
          <el-table-column prop="remark" label="备注" min-width="150">
            <template #default="{ row }">
              <el-input v-model="row.remark" placeholder="备注" size="small" />
            </template>
          </el-table-column>
          <el-table-column label="操作" width="70" align="center">
            <template #default="{ row }">
              <el-button v-permission="'product:binding:edit'" type="danger" link size="small" @click="removeBinding(row)">移除</el-button>
            </template>
          </el-table-column>
        </el-table>
      </div>

      <div class="empty-tip" v-else style="text-align: center; padding: 40px; color: #909399">
        请先在上方选择供应商
      </div>

      <template #footer>
        <el-button @click="showDialog = false">取消</el-button>
        <el-button type="primary" :loading="submitLoading" @click="handleSave">保存</el-button>
      </template>
    </BaseDialog>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, onMounted, watch, nextTick } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import type { ElTree, TableInstance } from 'element-plus'
import PageHeader from '@/components/PageHeader.vue'
import ContentCard from '@/components/ContentCard.vue'
import FilterBar from '@/components/FilterBar.vue'
import BaseDialog from '@/components/BaseDialog.vue'
import { productApi, supplierApi } from '@/api'
import type { PageResult } from '@/types'
import { useDict } from '@/utils/dict'

interface CategoryNode {
  id: number
  label: string
  categoryCode?: string
  children?: CategoryNode[]
}

/** 绑定列表行：商品 + 已绑定供应商汇总 */
interface BindingProductRow {
  productId: number
  productCode: string
  productName: string
  brand: string
  specification: string
  categoryName: string
  bindCount: number
  mainSuppliers: string
  backupSuppliers: string
}

/** 可选供应商（来自供应商列表接口） */
interface SupplierOption {
  id: number
  supplierCode: string
  supplierName: string
  contactName: string
  contactPhone: string
  level: string
}

/** 单个商品的供应商绑定项，也是编辑行和保存入参 */
interface SupplierBindingRow {
  supplierId: number
  supplierName: string
  supplierType: string
  supplyPrice: number | null
  supplyCycle: number | null
  remark: string
}

/** 绑定列表查询条件，pageSize 取当前分页设置 */
interface BindingFilter {
  pageNum: number
  pageSize: number
  keyword?: string
  categoryId?: number
}

/** 供应商下拉查询条件，pageSize 取当前分页设置 */
interface SupplierFilter {
  pageNum: number
  pageSize: number
  keyword?: string
}

const { getDictLabel,getDictItems } = useDict()
const loading = ref(false)
const submitLoading = ref(false)
const showDialog = ref(false)
const isEdit = ref(false)
const treeFilter = ref('')
const search = ref('')
const supplierSearch = ref('')
const selectedCategoryId = ref<number | null>(null)
const pageNum = ref(1)
const pageSize = ref(10)
const total = ref(0)

const treeRef = ref<InstanceType<typeof ElTree>>()
const supplierTableRef = ref<TableInstance>()
const categoryTree = ref<CategoryNode[]>([])
const tableData = ref<BindingProductRow[]>([])

const currentProduct = ref<BindingProductRow | null>(null)
const supplierList = ref<SupplierOption[]>([])
const supplierPageNum = ref(1)
const supplierPageSize = ref(10)
const supplierTotal = ref(0)
const selectedSuppliers = ref<SupplierOption[]>([])
const currentBindings = ref<SupplierBindingRow[]>([])
const bindingEditList = ref<SupplierBindingRow[]>([])  // 独立的响应式数组，保存行内编辑状态

const fetchData = async (page = 1) => {
  loading.value = true
  try {
    const params: BindingFilter = {
      pageNum: page,
      pageSize: pageSize.value,
    }
    if (search.value) {
      params.keyword = search.value
    }
    if (selectedCategoryId.value) {
      params.categoryId = selectedCategoryId.value
    }
    const res = await productApi.getBindingList(params) as PageResult<BindingProductRow>
    if (res) {
      tableData.value = res.records || []
      total.value = res.total || 0
      pageNum.value = page
    }
  } catch {
    tableData.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

const fetchCategoryTree = async () => {
  try {
    const res = await productApi.getCategoryTree() as CategoryNode[]
    categoryTree.value = res || []
  } catch {
    categoryTree.value = []
  }
}

/** 切换每页条数时回到第一页重新查询 */
const handleSupplierSizeChange = () => {
  supplierPageNum.value = 1
  fetchSuppliers()
}

const fetchSuppliers = async () => {
  try {
    const params: SupplierFilter = {
      pageNum: supplierPageNum.value,
      pageSize: supplierPageSize.value
    }
    if (supplierSearch.value) {
      params.keyword = supplierSearch.value
    }
    const res = await supplierApi.getList(params) as PageResult<SupplierOption>
    supplierList.value = res.records || []
    supplierTotal.value = res.total || 0

    // 如果是编辑状态，等待 DOM 更新后自动勾选已绑定的供应商
    if (isEdit.value && currentBindings.value.length > 0) {
      await nextTick()
      const bindingIds = currentBindings.value.map((b) => b.supplierId)
      supplierList.value.forEach((supplier) => {
        if (bindingIds.includes(supplier.id)) {
          supplierTableRef.value?.toggleRowSelection(supplier, true)
        }
      })
    }
  } catch {
    supplierList.value = []
    supplierTotal.value = 0
  }
}

const handleSupplierSearch = () => {
  supplierPageNum.value = 1
  fetchSuppliers()
}

const handleSupplierReset = () => {
  supplierSearch.value = ''
  supplierPageNum.value = 1
  fetchSuppliers()
}

const filterNode = (value: string, data: CategoryNode) => {
  if (!value) return true
  return data.label.includes(value)
}

const handleNodeClick = (data: CategoryNode) => {
  if (data.categoryCode === 'ALL') {
    selectedCategoryId.value = null
  } else {
    selectedCategoryId.value = data.id
  }
  pageNum.value = 1
  fetchData(1)
}

const handlePageChange = (page: number) => {
  fetchData(page)
}

const handleEdit = async (row: BindingProductRow) => {
  isEdit.value = true
  currentProduct.value = row
  // 每次打开都从干净状态开始，避免沿用上一个商品的分页、搜索和勾选
  selectedSuppliers.value = []
  currentBindings.value = []
  bindingEditList.value = []
  supplierList.value = []
  supplierSearch.value = ''
  supplierPageNum.value = 1
  supplierTableRef.value?.clearSelection()
  try {
    const res = await productApi.getSupplierBindings(row.productId) as SupplierBindingRow[]
    currentBindings.value = res || []
    // 初始化编辑列表为现有绑定
    bindingEditList.value = currentBindings.value.map((b) => ({ ...b }))
  } catch {
    currentBindings.value = []
    bindingEditList.value = []
  }
  // 先显示弹框，再加载供应商列表
  showDialog.value = true
  await fetchSuppliers()
}

const handleSupplierSelect = (selection: SupplierOption[]) => {
  selectedSuppliers.value = selection
  
  // 将新选择的供应商添加到编辑列表中（如果尚未存在）
  for (const supplier of selection) {
    const exists = bindingEditList.value.find((b) => b.supplierId === supplier.id)
    if (!exists) {
      bindingEditList.value.push({
        supplierId: supplier.id,
        supplierName: supplier.supplierName,
        supplierType: '1',
        supplyPrice: null,
        supplyCycle: null,
        remark: '',
      })
    }
  }
  
  // 从编辑列表中移除取消选择的供应商（仅针对新选择的，不影响已有的绑定）
  const selectedIds = selection.map((s) => s.id)
  bindingEditList.value = bindingEditList.value.filter((b) => 
    selectedIds.includes(b.supplierId) || currentBindings.value.find((cb) => cb.supplierId === b.supplierId)
  )
  
  // 去重：确保同一个供应商只出现一次
  const seen = new Set<number>()
  bindingEditList.value = bindingEditList.value.filter((b) => {
    if (seen.has(b.supplierId)) {
      return false
    }
    seen.add(b.supplierId)
    return true
  })
}

const removeBinding = (row: SupplierBindingRow) => {
  // 从编辑列表中移除
  bindingEditList.value = bindingEditList.value.filter((b) => b.supplierId !== row.supplierId)
  
  // 从选中列表中移除
  selectedSuppliers.value = selectedSuppliers.value.filter((s) => s.id !== row.supplierId)
  
  // 同步取消供应商表格中的选中状态
  if (supplierTableRef.value) {
    const supplier = supplierList.value.find((s) => s.id === row.supplierId)
    if (supplier) {
      supplierTableRef.value.toggleRowSelection(supplier, false)
    }
  }
}

const handleSave = async () => {
  if (bindingEditList.value.length === 0) {
    ElMessage.warning('请至少选择一个供应商')
    return
  }
  const product = currentProduct.value
  if (!product) return
  submitLoading.value = true
  try {
    await productApi.saveSupplierBinding({
      productId: product.productId,
      bindings: bindingEditList.value,
    })
    ElMessage.success('保存成功')
    showDialog.value = false
    fetchData()
  } catch {
    ElMessage.error('保存失败')
  } finally {
    submitLoading.value = false
  }
}

const handleUnbind = async (row: BindingProductRow) => {
  try {
    await ElMessageBox.confirm(`确认要解除商品【${row.productName}】与所有供应商的绑定关系吗？`, '提示', {
      type: 'warning',
      confirmButtonText: '确认解绑',
      cancelButtonText: '取消',
    })
    await productApi.unbindAllSuppliers(row.productId)
    ElMessage.success('解绑成功')
    fetchData()
  } catch {
    // cancelled
  }
}

watch(treeFilter, (val) => {
  treeRef.value?.filter(val)
})

onMounted(() => {
  fetchData()
  fetchCategoryTree()
})
</script>

<style scoped lang="scss">
.binding-layout {
  display: flex;
  gap: 16px;
}

.category-tree {
  width: 260px;
  flex-shrink: 0;
}

.binding-table {
  flex: 1;
}

.tree-title {
  font-size: 14px;
  font-weight: 600;
  color: #303133;
  margin-bottom: 12px;
}

.pagination-bar {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}

.section-title {
  font-size: 14px;
  font-weight: 600;
  color: #303133;
  margin-bottom: 12px;
}

.supplier-select {
  margin-top: 20px;
}

.search-bar {
  margin-bottom: 12px;
  display: flex;
  align-items: center;
  gap: 12px;
}

.search-input {
  width: 300px;
}

.supplier-table {
  margin-top: 12px;
}

.supplier-pagination {
  margin-top: 12px;
  text-align: right;
}

.binding-edit {
  margin-top: 20px;
}

.binding-edit-table {
  margin-top: 12px;
}
</style>
