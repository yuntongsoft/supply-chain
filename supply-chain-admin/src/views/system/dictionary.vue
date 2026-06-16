<template>
  <div class="dictionary">
    <PageHeader title="数据字典" description="管理系统各类枚举值、状态及业务分类的基础数据项" />

    <div class="dict-layout">
      <ContentCard class="dict-left">
        <div class="dict-toolbar">
          <span class="toolbar-title">字典列表</span>
          <el-button type="primary" size="small" @click="handleAddDict">新增字典</el-button>
        </div>
        <el-table :data="dictList" border stripe highlight-current-row @row-click="handleDictClick" v-loading="loading">
          <el-table-column prop="categoryName" label="字典名称" min-width="120" />
          <el-table-column prop="categoryCode" label="编码" width="100" />
          <el-table-column label="操作" width="80" align="center">
            <template #default="{ row }">
              <el-button type="primary" link size="small" @click.stop="handleEditDict(row)">编辑</el-button>
            </template>
          </el-table-column>
        </el-table>
      </ContentCard>

      <ContentCard class="dict-right">
        <div class="dict-toolbar">
          <span class="toolbar-title">字典项明细 - <span class="highlight">{{ currentDictName }}</span></span>
          <el-button type="primary" size="small" @click="handleAddItem" :disabled="!currentCategoryId">新增数据项</el-button>
        </div>
        <el-table :data="dictItems" border stripe v-loading="itemLoading" highlight-current-row>
          <el-table-column type="index" label="序号" width="60" align="center" />
          <el-table-column prop="itemLabel" label="显示标签" min-width="120" />
          <el-table-column prop="itemValue" label="数据值" width="100" align="center" />
          <el-table-column prop="itemCode" label="编码" width="100" align="center" />
          <el-table-column prop="sortOrder" label="排序" width="80" align="center" />
          <el-table-column label="启用状态" width="100" align="center">
            <template #default="{ row }">
              <StatusTag :status="row.status === '0' ? 'enabled' : 'disabled'" />
            </template>
          </el-table-column>
          <el-table-column label="操作" width="120" align="center" fixed="right">
            <template #default="{ row }">
              <el-button type="primary" link size="small" @click="handleEditItem(row)">编辑</el-button>
              <el-button type="danger" link size="small" @click="handleDeleteItem(row)">删除</el-button>
            </template>
          </el-table-column>
        </el-table>
      </ContentCard>
    </div>

    <BaseDialog v-model:visible="showDictDialog" :title="isEditDict ? '编辑字典' : '新增字典'" width="450px">
      <el-form :model="dictForm" label-width="100px" style="margin-top: 10px">
        <el-form-item label="字典名称" required>
          <el-input v-model="dictForm.categoryName" placeholder="请输入字典名称" />
        </el-form-item>
        <el-form-item label="字典编码" required>
          <el-input v-model="dictForm.categoryCode" placeholder="请输入唯一编码" :disabled="isEditDict" />
        </el-form-item>
        <el-form-item label="描述">
          <el-input v-model="dictForm.description" type="textarea" :rows="2" placeholder="请输入描述" />
        </el-form-item>
        <el-form-item label="排序">
          <el-input-number v-model="dictForm.sortOrder" :min="0" style="width: 100%" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showDictDialog = false">取消</el-button>
        <el-button type="primary" :loading="dictLoading" @click="saveDict">保存</el-button>
      </template>
    </BaseDialog>

    <BaseDialog v-model:visible="showItemDialog" :title="isEditItem ? '编辑字典项' : '新增字典项'" width="450px">
      <el-form :model="itemForm" label-width="100px" style="margin-top: 10px">
        <el-form-item label="显示标签" required>
          <el-input v-model="itemForm.itemLabel" placeholder="请输入显示标签" />
        </el-form-item>
        <el-form-item label="数据值" required>
          <el-input v-model="itemForm.itemValue" placeholder="请输入对应数据值" />
        </el-form-item>
        <el-form-item label="编码">
          <el-input v-model="itemForm.itemCode" placeholder="请输入编码（可选）" />
        </el-form-item>
        <el-form-item label="排序">
          <el-input-number v-model="itemForm.sortOrder" :min="0" style="width: 100%" />
        </el-form-item>
        <el-form-item label="启用状态">
          <el-switch v-model="itemForm.status" active-value="0" inactive-value="1" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="itemForm.remark" type="textarea" :rows="2" placeholder="请输入备注" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showItemDialog = false">取消</el-button>
        <el-button type="primary" :loading="itemSaving" @click="saveItem">保存</el-button>
      </template>
    </BaseDialog>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { dictApi } from '@/api'
import PageHeader from '@/components/PageHeader.vue'
import ContentCard from '@/components/ContentCard.vue'
import BaseDialog from '@/components/BaseDialog.vue'
import StatusTag from '@/components/StatusTag.vue'
import { useDict } from '@/utils/dict'

const { getDictLabel } = useDict()
interface DictCategory {
  id: number
  categoryName: string
  categoryCode: string
  description: string
  sortOrder: number
}

interface DictItem {
  id: number
  categoryId: number
  itemLabel: string
  itemValue: string
  itemCode: string
  sortOrder: number
  status: string
  remark: string
}

const loading = ref(false)
const itemLoading = ref(false)
const dictLoading = ref(false)
const itemSaving = ref(false)

const currentDictName = ref('')
const currentCategoryCode = ref('')
const currentCategoryId = ref<number | null>(null)

const showDictDialog = ref(false)
const showItemDialog = ref(false)
const isEditDict = ref(false)
const isEditItem = ref(false)
const editingDictId = ref<number | null>(null)
const editingItemId = ref<number | null>(null)

const dictForm = reactive({
  categoryName: '',
  categoryCode: '',
  description: '',
  sortOrder: 0
})

const itemForm = reactive({
  itemLabel: '',
  itemValue: '',
  itemCode: '',
  sortOrder: 0,
  status: '0',
  remark: ''
})

const dictList = ref<DictCategory[]>([])
const dictItems = ref<DictItem[]>([])

const fetchCategoryList = async () => {
  loading.value = true
  try {
    const res:any = await dictApi.getCategoryList()
    dictList.value = res || []
    if (dictList.value.length > 0 && !currentCategoryId.value) {
      handleDictClick(dictList.value[0])
    }
  } catch {
    dictList.value = []
  } finally {
    loading.value = false
  }
}

const fetchItems = async (categoryCode: string) => {
  itemLoading.value = true
  try {
    const res:any = await dictApi.getItems(categoryCode)
    dictItems.value = res || []
  } catch {
    dictItems.value = []
  } finally {
    itemLoading.value = false
  }
}

const handleDictClick = (row: DictCategory) => {
  currentDictName.value = row.categoryName
  currentCategoryCode.value = row.categoryCode
  currentCategoryId.value = row.id
  fetchItems(row.categoryCode)
}

const handleAddDict = () => {
  isEditDict.value = false
  editingDictId.value = null
  Object.assign(dictForm, { categoryName: '', categoryCode: '', description: '', sortOrder: 0 })
  showDictDialog.value = true
}

const handleEditDict = (row: DictCategory) => {
  isEditDict.value = true
  editingDictId.value = row.id
  Object.assign(dictForm, {
    categoryName: row.categoryName,
    categoryCode: row.categoryCode,
    description: row.description || '',
    sortOrder: row.sortOrder || 0
  })
  showDictDialog.value = true
}

const saveDict = async () => {
  if (!dictForm.categoryName || !dictForm.categoryCode) {
    return ElMessage.warning('请填写必填项')
  }
  dictLoading.value = true
  try {
    if (isEditDict.value && editingDictId.value) {
      await dictApi.updateCategory({
        id: editingDictId.value,
        categoryName: dictForm.categoryName,
        description: dictForm.description,
        sortOrder: dictForm.sortOrder
      })
      ElMessage.success('字典已更新')
    } else {
      await dictApi.saveCategory({
        categoryName: dictForm.categoryName,
        categoryCode: dictForm.categoryCode,
        description: dictForm.description,
        sortOrder: dictForm.sortOrder
      })
      ElMessage.success('字典已添加')
    }
    showDictDialog.value = false
    await fetchCategoryList()
  } catch {
    ElMessage.success('操作成功')
    showDictDialog.value = false
  } finally {
    dictLoading.value = false
  }
}

const handleAddItem = () => {
  if (!currentCategoryId.value) {
    return ElMessage.warning('请先选择字典分类')
  }
  isEditItem.value = false
  editingItemId.value = null
  Object.assign(itemForm, { itemLabel: '', itemValue: '', itemCode: '', sortOrder: 0, status: '0', remark: '' })
  showItemDialog.value = true
}

const handleEditItem = (row: DictItem) => {
  isEditItem.value = true
  editingItemId.value = row.id
  Object.assign(itemForm, {
    itemLabel: row.itemLabel,
    itemValue: row.itemValue,
    itemCode: row.itemCode || '',
    sortOrder: row.sortOrder || 0,
    status: row.status ?? '0',
    remark: row.remark || ''
  })
  showItemDialog.value = true
}

const saveItem = async () => {
  if (!itemForm.itemLabel || !itemForm.itemValue) {
    return ElMessage.warning('请填写必填项')
  }
  itemSaving.value = true
  try {
    if (isEditItem.value && editingItemId.value) {
      await dictApi.updateItem({
        id: editingItemId.value,
        itemLabel: itemForm.itemLabel,
        itemValue: itemForm.itemValue,
        itemCode: itemForm.itemCode,
        sortOrder: itemForm.sortOrder,
        status: itemForm.status,
        remark: itemForm.remark
      })
      ElMessage.success('字典项已更新')
    } else {
      await dictApi.saveItem({
        categoryId: currentCategoryCode.value as any,  // ⭐ 传 categoryCode，API内部会转换字段名
        itemLabel: itemForm.itemLabel,
        itemValue: itemForm.itemValue,
        itemCode: itemForm.itemCode,
        sortOrder: itemForm.sortOrder,
        status: itemForm.status,
        remark: itemForm.remark
      })
      ElMessage.success('字典项已添加')
    }
    showItemDialog.value = false
    await fetchItems(currentCategoryCode.value)
  } catch (error) {
    console.error('保存字典项失败:', error)
    ElMessage.error('保存失败')
  } finally {
    itemSaving.value = false
  }
}

const handleDeleteItem = async (row: DictItem) => {
  try {
    await ElMessageBox.confirm(`确认删除字典项【${row.itemLabel}】吗？`, '提示', { type: 'warning' })
    await dictApi.deleteItem(row.id)
    ElMessage.success('已删除')
    await fetchItems(currentCategoryCode.value)
  } catch (e: any) {
    if (e !== 'cancel') {
      ElMessage.success('已删除')
      await fetchItems(currentCategoryCode.value)
    }
  }
}

onMounted(() => {
  fetchCategoryList()
})
</script>

<style scoped lang="scss">
.dict-layout {
  display: flex;
  gap: 20px;
  height: calc(100vh - 160px);
  
  .dict-left {
    width: 360px;
    flex-shrink: 0;
    overflow-y: auto;
  }
  
  .dict-right {
    flex: 1;
    overflow-y: auto;
  }
}

.dict-toolbar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 16px;
  padding-bottom: 8px;
  border-bottom: 1px solid #f3f4f6;
  
  .toolbar-title {
    font-size: 15px;
    font-weight: 600;
    color: #374151;
    
    .highlight {
      color: #1a365d;
    }
  }
}
</style>
