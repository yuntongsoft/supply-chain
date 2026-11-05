<template>
  <div class="category">
    <PageHeader title="商品分类" description="维护商品分类树，作为商品归属与报表统计维度" />

    <ContentCard>
      <FilterBar>
        <el-input v-model="search" placeholder="搜索分类名称或编码" clearable style="width:240px" />
        <el-button type="primary" :loading="loading" @click="fetchData()">查询</el-button>
        <template #extra>
          <el-button v-permission="'product:category:edit'" type="primary" @click="handleCreate">新增分类</el-button>
        </template>
      </FilterBar>

      <el-table :data="tableData" border stripe highlight-current-row v-loading="loading">
        <el-table-column type="index" label="序号" width="60" align="center" />
        <el-table-column prop="categoryName" label="分类名称" min-width="180" />
        <el-table-column prop="categoryCode" label="分类编码" width="150" />
        <el-table-column prop="parentName" label="上级分类" width="150" />
        <el-table-column prop="sortOrder" label="排序" width="80" align="center" />
        <el-table-column label="状态" width="100" align="center">
          <template #default="{ row }">
            <StatusTag :status="row.status === '0' ? 'enabled' : 'disabled'" />
          </template>
        </el-table-column>
        <el-table-column label="操作" width="160" fixed="right">
          <template #default="{ row }">
            <el-button v-permission="'product:category:edit'" type="primary" link size="small" @click="handleEdit(row)">编辑</el-button>
            <el-button v-permission="'product:category:edit'" type="danger" link size="small" @click="handleDelete(row)">删除</el-button>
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

    <BaseDialog v-model="showDialog" :title="isEdit ? '编辑分类' : '新增分类'" width="500px">
      <el-form :model="form" label-width="100px" style="margin-top: 10px">
        <el-form-item label="分类名称" required>
          <el-input v-model="form.categoryName" placeholder="请输入分类名称" />
        </el-form-item>
        <el-form-item label="分类编码" required>
          <el-input v-model="form.categoryCode" placeholder="请输入分类编码" />
        </el-form-item>
        <el-form-item label="上级分类">
          <el-tree-select
            v-model="form.parentId"
            :data="treeCategories"
            :props="{ label: 'categoryName', value: 'id', children: 'children' }"
            placeholder="请选择上级分类"
            :disabled="isEdit && editingId !== null"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="排序">
          <el-input-number v-model="form.sortOrder" :min="0" style="width:100%" />
        </el-form-item>
        <el-form-item label="状态">
          <el-switch v-model="form.status" active-value="0" inactive-value="1" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showDialog = false">取消</el-button>
        <el-button type="primary" :loading="submitLoading" @click="handleSave">保存</el-button>
      </template>
    </BaseDialog>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import PageHeader from '@/components/PageHeader.vue'
import ContentCard from '@/components/ContentCard.vue'
import FilterBar from '@/components/FilterBar.vue'
import BaseDialog from '@/components/BaseDialog.vue'
import StatusTag from '@/components/StatusTag.vue'
import { productApi } from '@/api'
import type { PageResult } from '@/types'
import { useDict } from '@/utils/dict'

const { getDictLabel } = useDict()
const loading = ref(false)
const submitLoading = ref(false)
const showDialog = ref(false)
const isEdit = ref(false)
const search = ref('')
const pageNum = ref(1)
const pageSize = ref(10)
const total = ref(0)

interface CategoryRow {
  id: number
  categoryName: string
  categoryCode: string
  parentId?: number
  parentName: string
  sortOrder: number
  status: string
}

/** 分类树节点（tree-select 用 categoryName 作为 label） */
interface CategoryNode {
  id: number
  categoryName: string
  children?: CategoryNode[]
}

/** 分类列表查询条件，pageSize 由分页组件双向绑定 */
interface CategoryFilter {
  pageNum: number
  pageSize: number
  keyword?: string
}

const mockCategories: CategoryRow[] = []

const treeCategories = ref<CategoryNode[]>([])
const tableData = ref<CategoryRow[]>([])

const fetchData = async (page = 1) => {
  loading.value = true
  try {
    const params: CategoryFilter = {
      pageNum: page,
      pageSize: pageSize.value
    }
    if (search.value) {
      params.keyword = search.value
    }
    const res = await productApi.getCategoryList(params) as PageResult<CategoryRow>
    if (res) {
      tableData.value = res.records || []
      total.value = res.total || 0
      pageNum.value = page
    } else {
      tableData.value = []
      total.value = mockCategories.length
    }
  } catch {
    tableData.value = []
    total.value = mockCategories.length
  } finally {
    loading.value = false
  }
}

const handlePageChange = (page: number) => {
  fetchData(page)
}

// Also populate categories for tree-select dropdown
const fetchCategories = async () => {
  try {
    const tree = await productApi.getCategoryTree() as CategoryNode[]
    treeCategories.value = tree
  } catch {
    treeCategories.value = []
  }
}

const form = reactive({ categoryName: '', categoryCode: '', parentId: 0, sortOrder: 0, status: '0' })
const editingId = ref<number | null>(null)

const handleCreate = () => {
  isEdit.value = false
  editingId.value = null
  Object.assign(form, { categoryName: '', categoryCode: '', parentId: 0, sortOrder: 0, status: '0' })
  showDialog.value = true
}

const handleEdit = (row: CategoryRow) => {
  Object.assign(form, { categoryName: row.categoryName, categoryCode: row.categoryCode, parentId: row.parentId || 0, sortOrder: row.sortOrder, status: row.status })
  isEdit.value = true
  editingId.value = row.id
  showDialog.value = true
}

const handleSave = async () => {
  if (!form.categoryName || !form.categoryCode) {
    return ElMessage.warning('请填写分类名称和编码')
  }
  submitLoading.value = true
  try {
    if (isEdit.value) {
      await productApi.updateCategory({ id: editingId.value!, ...form })
      ElMessage.success('分类已更新')
    } else {
      await productApi.saveCategory(form)
      ElMessage.success('分类已创建')
    }
    showDialog.value = false
    fetchData()
    fetchCategories()
  } catch {
    // 失败提示由请求拦截器统一给出，弹窗保留以便修改后重试
  } finally {
    submitLoading.value = false
  }
}

const handleDelete = async (row: CategoryRow) => {
  try {
    await ElMessageBox.confirm(`确认要删除分类【${row.categoryName}】吗？此操作不可恢复。`, '危险操作', {
      type: 'error',
      confirmButtonText: '确认删除',
      cancelButtonText: '取消',
      confirmButtonClass: 'el-button--danger'
    })
    await productApi.deleteCategory(row.id)
    ElMessage.success('分类已删除')
    fetchData()
  } catch {
    // 取消删除与请求失败均由 ElMessageBox / 请求拦截器提示
  }
}

onMounted(() => {
  fetchData()
  fetchCategories()
})
</script>

<style scoped>
</style>
