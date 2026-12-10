<template>
  <div class="product">
    <PageHeader title="商品主数据" description="维护商品档案、分类归属与供应商供货关系" />

    <div class="product-layout">
      <ContentCard class="category-tree">
        <div class="tree-title">商品分类</div>
        <el-input v-model="treeFilter" placeholder="搜索分类" size="small" style="margin-bottom:12px" clearable />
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

      <ContentCard class="product-table">
        <FilterBar>
          <el-input v-model="search" placeholder="搜索商品名称/编码" clearable style="width:240px" @keyup.enter="fetchData()" />
          <el-select v-model="statusFilter" placeholder="状态" clearable style="width:120px">
            <el-option label="全部" value="" />
            <el-option
                v-for="item in getDictItems('common_status')"
                :key="item.itemCode"
                :label="item.itemLabel"
                :value="item.itemValue"
            />
          </el-select>
          <el-button type="primary" :loading="loading" @click="fetchData()">查询</el-button>
          <el-button @click="resetFilters">重置</el-button>
          <template #extra>
            <el-button v-permission="'product:edit'" type="primary" @click="handleCreate">新增商品</el-button>
          </template>
        </FilterBar>

        <el-table 
          :data="tableData" 
          border 
          stripe 
          v-loading="loading"
          highlight-current-row
        >
          <el-table-column type="index" label="序号" width="60" align="center" />
          <el-table-column prop="productCode" label="商品编码" width="120" />
          <el-table-column prop="productName" label="商品名称" min-width="150" />
          <el-table-column prop="brand" label="品牌" width="100" />
          <el-table-column prop="specification" label="规格" width="120" />
          <el-table-column prop="unit" label="单位" width="80" align="center">
            <template #default="{ row }">{{ getDictLabel('product_unit', row.unit) }}</template>
          </el-table-column>
          <el-table-column prop="categoryName" label="品类" width="100" />
          <el-table-column prop="referencePrice" label="参考价(元)" width="100" align="right">
            <template #default="{ row }">{{ formatUnitPrice(row.referencePrice) }}</template>
          </el-table-column>
          <el-table-column prop="supplierCount" label="供应商数" width="100" align="center" />
          <el-table-column label="状态" width="100" align="center">
            <template #default="{ row }">
              <StatusTag :status="row.status === '0' ? 'enabled' : 'disabled'" />
            </template>
          </el-table-column>
          <el-table-column label="操作" width="200" fixed="right">
            <template #default="{ row }">
              <el-button v-permission="'product:edit'" type="primary" link size="small" @click="handleEdit(row)">编辑</el-button>
              <el-button 
                v-permission="'product:edit'"
                :type="row.status === '0' ? 'warning' : 'success'"
                link 
                size="small" 
                @click="toggleStatus(row)"
              >
                {{ row.status === '0' ? '禁用' : '启用' }}
              </el-button>
              <el-button v-permission="'product:edit'" type="danger" link size="small" @click="handleDelete(row)">删除</el-button>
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

    <ProductFormDialog 
      v-model:visible="showFormDialog" 
      :is-edit="isEdit" 
      :product="currentProduct" 
      :category-tree="categoryTree"
      @success="fetchData()" 
    />
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, onMounted, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import type { ElTree } from 'element-plus'
import PageHeader from '@/components/PageHeader.vue'
import ContentCard from '@/components/ContentCard.vue'
import FilterBar from '@/components/FilterBar.vue'
import StatusTag from '@/components/StatusTag.vue'
import ProductFormDialog from './components/ProductFormDialog.vue'
import { productApi } from '@/api'
import type { PageResult } from '@/types'
import { useDict } from '@/utils/dict'
import { formatUnitPrice } from '@/utils/format'

const { getDictLabel,getDictItems } = useDict()

interface ProductItem {
  id: number
  productCode: string
  productName: string
  brand: string
  specification: string
  unit: string
  categoryId: number
  categoryName: string
  referencePrice: number
  supplierCount: number
  status: string
}

/** 分类树节点：props 用 label，节点点击用 id/categoryCode */
interface CategoryNode {
  id: number
  label: string
  categoryCode?: string
  children?: CategoryNode[]
}

/** 商品列表查询条件，pageSize 由分页组件双向绑定 */
interface ProductFilter {
  pageNum: number
  pageSize: number
  keyword?: string
  categoryId?: number
  status?: string
}

const loading = ref(false)
const treeFilter = ref('')
const search = ref('')
const statusFilter = ref<string>('')
const showFormDialog = ref(false)
const isEdit = ref(false)
const currentProduct = ref<ProductItem | null>(null)
const selectedCategoryId = ref<number | null>(null)
const pageNum = ref(1)
const pageSize = ref(10)
const total = ref(0)

const treeRef = ref<InstanceType<typeof ElTree>>()
const categoryTree = ref<CategoryNode[]>([])

const tableData = ref<ProductItem[]>([])

const fetchData = async (page = 1) => {
  loading.value = true
  try {
    const params: ProductFilter = {
      pageNum: page,
      pageSize: pageSize.value
    }
    if (search.value) {
      params.keyword = search.value
    }
    if (selectedCategoryId.value) {
      params.categoryId = selectedCategoryId.value
    }
    if (statusFilter.value !== '') {
      params.status = statusFilter.value
    }
    const res = await productApi.getList(params) as PageResult<ProductItem>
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

const handlePageChange = (page: number) => {
  fetchData(page)
}

const fetchCategoryTree = async () => {
  try {
    const res = await productApi.getCategoryTree() as CategoryNode[]
    categoryTree.value = res || []
  } catch {
    categoryTree.value = []
  }
}

const filterNode = (value: string, data: CategoryNode) => {
  if (!value) return true
  return data.label.includes(value)
}

watch(treeFilter, (val) => {
  treeRef.value?.filter(val)
})

const handleNodeClick = (data: CategoryNode) => {
  if (data.categoryCode === 'ALL') {
    selectedCategoryId.value = null
  } else {
    selectedCategoryId.value = data.id
  }
  fetchData()
}

const handleCreate = () => {
  isEdit.value = false
  currentProduct.value = null
  showFormDialog.value = true
}

const handleEdit = (row: ProductItem) => {
  isEdit.value = true
  currentProduct.value = { ...row }
  showFormDialog.value = true
}

const toggleStatus = async (row: ProductItem) => {
  const action = row.status === '0' ? '禁用' : '启用'
  try {
    await ElMessageBox.confirm(`确认要${action}商品【${row.productName}】吗？`, '提示', {
      type: row.status === '0' ? 'warning' : 'info'
    })
    await productApi.toggleStatus(row.id)
    ElMessage.success(`商品已${action}`)
    fetchData()
  } catch {
    // 取消与失败都不改本地状态，失败提示由请求拦截器统一给出
  }
}

const handleDelete = async (row: ProductItem) => {
  try {
    await ElMessageBox.confirm(`确认要删除商品【${row.productName}】吗？此操作不可恢复。`, '危险操作', {
      type: 'error',
      confirmButtonText: '确认删除',
      cancelButtonText: '取消',
      confirmButtonClass: 'el-button--danger'
    })
    await productApi.delete(row.id)
    ElMessage.success('商品已删除')
    fetchData()
  } catch {
    // 取消与失败都不刷新列表，失败提示由请求拦截器统一给出
  }
}

const resetFilters = () => {
  search.value = ''
  statusFilter.value = ''
  selectedCategoryId.value = null
  treeFilter.value = ''
  pageNum.value = 1
  // 展开树形菜单到根节点
  treeRef.value?.setCurrentKey(1)
  fetchData()
}

onMounted(() => {
  fetchData()
  fetchCategoryTree()
})
</script>

<style scoped lang="scss">
.product-layout {
  display: flex;
  gap: 20px;
  height: calc(100vh - 160px);
  
  .category-tree {
    width: 260px;
    flex-shrink: 0;
    overflow-y: auto;
    
    .tree-title {
      font-size: 15px;
      font-weight: 600;
      color: #374151;
      margin-bottom: 16px;
      padding-bottom: 8px;
      border-bottom: 1px solid #f3f4f6;
    }
  }
  
  .product-table {
    flex: 1;
    overflow-y: auto;
  }
}

.pagination-bar {
  margin-top: 16px;
  display: flex;
  justify-content: flex-end;
}
</style>
