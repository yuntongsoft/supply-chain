<template>
  <div class="store">
    <PageHeader title="门店管理" description="管理系统内所有门店的基本信息、等级及要货状态" />

    <ContentCard>
      <FilterBar>
        <el-select v-model="filter.region" placeholder="所在区域" clearable style="width:140px">
          <el-option label="全部" value="" />
          <el-option
              v-for="item in getDictItems('region')"
              :key="item.itemCode"
              :label="item.itemLabel"
              :value="item.itemValue"
          />
        </el-select>
        <el-select v-model="filter.level" placeholder="门店等级" clearable style="width:140px">
          <el-option label="全部" value="" />
          <el-option
              v-for="item in getDictItems('level')"
              :key="item.itemCode"
              :label="item.itemLabel"
              :value="item.itemValue"
          />
        </el-select>
        <el-select v-model="filter.status" placeholder="状态" clearable style="width:120px">
          <el-option label="全部" value="" />
          <el-option
              v-for="item in getDictItems('common_status')"
              :key="item.itemCode"
              :label="item.itemLabel"
              :value="item.itemValue"
          />
        </el-select>
        <el-input v-model="filter.keyword" placeholder="搜索门店名称" clearable style="width:200px" @keyup.enter="fetchData" />
        <el-button type="primary" :loading="loading" @click="fetchData">查询</el-button>
        <el-button @click="resetFilters">重置</el-button>
        <template #extra>
          <el-button v-permission="'store:edit'" type="primary" @click="showAddDialog">新增门店</el-button>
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
        <el-table-column prop="storeCode" label="门店编码" width="140" />
        <el-table-column prop="storeName" label="门店名称" min-width="160" />
        <el-table-column prop="region" label="区域" width="100" align="center">
          <template #default="{ row }">
            <el-tag>{{ getDictLabel('region', row.region) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="level" label="等级" width="100" align="center">
          <template #default="{ row }">
            <el-tag :type="row.level === 'A' ? 'success' : row.level === 'B' ? 'warning' : 'info'" size="small">{{ row.level }}级</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="contactName" label="联系人" width="120" />
        <el-table-column prop="contactPhone" label="联系电话" width="140" />
        <el-table-column label="状态" width="100" align="center">
          <template #default="{ row }">
            <el-switch
              v-model="row.status"
              :disabled="!userStore.hasPermission('store:edit')"
              active-value="0"
              inactive-value="1"
              @change="handleStatusChange(row)"
            />
          </template>
        </el-table-column>
        <el-table-column prop="requestCount" label="本月要货数" width="120" align="center" />
        <el-table-column label="操作" width="180" fixed="right">
          <template #default="{ row }">
            <el-button type="primary" link size="small" @click="goDetail(row.id)">详情</el-button>
            <el-button v-permission="'store:edit'" type="primary" link size="small" @click="showEditDialog(row)">编辑</el-button>
            <el-button v-permission="'store:edit'" type="danger" link size="small" @click="handleDelete(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>

      <el-empty v-if="!loading && tableData.length === 0" description="暂无门店数据" />

      <div class="pagination-bar" v-if="total > 0">
        <el-pagination
          v-model:current-page="pageNum"
          v-model:page-size="pageSize"
          :page-sizes="[10, 20, 50]"
          layout="total, sizes, prev, pager, next, jumper"
          :total="total"
          @size-change="handleSizeChange"
          @current-change="fetchData"
        />
      </div>
    </ContentCard>

    <el-dialog v-model="dialogVisible" :title="isEdit ? '编辑门店' : '新增门店'" width="600px" destroy-on-close>
      <el-form ref="formRef" :model="formData" :rules="formRules" label-width="100px">
        <el-row :gutter="20">
          <el-col :span="12">
            <el-form-item label="门店编码" prop="storeCode">
              <el-input v-model="formData.storeCode" placeholder="请输入门店编码" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="门店名称" prop="storeName">
              <el-input v-model="formData.storeName" placeholder="请输入门店名称" />
            </el-form-item>
          </el-col>
        </el-row>
        <el-row :gutter="20">
          <el-col :span="12">
            <el-form-item label="所在区域" prop="region">
              <el-select v-model="formData.region" placeholder="请选择区域" style="width:100%">
                <el-option
                    v-for="item in getDictItems('region')"
                    :key="item.itemCode"
                    :label="item.itemLabel"
                    :value="item.itemValue"
                />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="门店等级" prop="level">
              <el-select v-model="formData.level" placeholder="请选择等级" style="width:100%">
                <el-option
                    v-for="item in getDictItems('level')"
                    :key="item.itemCode"
                    :label="item.itemLabel"
                    :value="item.itemValue"
                />
              </el-select>
            </el-form-item>
          </el-col>
        </el-row>
        <el-row :gutter="20">
          <el-col :span="12">
            <el-form-item label="联系人" prop="contactName">
              <el-input v-model="formData.contactName" placeholder="请输入联系人" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="联系电话" prop="contactPhone">
              <el-input v-model="formData.contactPhone" placeholder="请输入联系电话" />
            </el-form-item>
          </el-col>
        </el-row>
        <el-form-item label="门店地址" prop="address">
          <el-input v-model="formData.address" placeholder="请输入门店地址" />
        </el-form-item>
        <el-form-item label="备注" prop="remark">
          <el-input v-model="formData.remark" type="textarea" :rows="3" placeholder="请输入备注" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitLoading" @click="handleSubmit">确定</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox, FormInstance, FormRules } from 'element-plus'
import { storeApi } from '@/api'
import PageHeader from '@/components/PageHeader.vue'
import ContentCard from '@/components/ContentCard.vue'
import FilterBar from '@/components/FilterBar.vue'
import { useDict } from '@/utils/dict'
import { useUserStore } from '@/store/user'
import type { PageResult } from '@/types'
import { getErrorMessage } from '@/utils/error'

const { getDictLabel,getDictItems } = useDict()
const userStore = useUserStore()
const router = useRouter()
const loading = ref(false)
const filter = reactive({ region: '', level: '', status: undefined as number | undefined, keyword: '' })

interface StoreItem {
  id: number
  storeCode: string
  storeName: string
  region: string
  level: string
  contactName: string
  contactPhone: string
  address: string
  status: string
  requestCount: number
  remark: string
}

const tableData = ref<StoreItem[]>([])
const total = ref(0)
const pageNum = ref(1)
const pageSize = ref(10)

const dialogVisible = ref(false)
const isEdit = ref(false)
const submitLoading = ref(false)
const formRef = ref<FormInstance>()

const initFormData = (): StoreItem => ({
  id: 0,
  storeCode: '',
  storeName: '',
  region: '',
  level: '',
  contactName: '',
  contactPhone: '',
  address: '',
  status: '0',
  requestCount: 0,
  remark: ''
})

const formData = ref<StoreItem>(initFormData())

const formRules: FormRules = {
  storeCode: [{ required: true, message: '请输入门店编码', trigger: 'blur' }],
  storeName: [{ required: true, message: '请输入门店名称', trigger: 'blur' }],
  region: [{ required: true, message: '请选择所在区域', trigger: 'change' }],
  level: [{ required: true, message: '请选择门店等级', trigger: 'change' }],
  contactName: [{ required: true, message: '请输入联系人', trigger: 'blur' }],
  contactPhone: [
    { required: true, message: '请输入联系电话', trigger: 'blur' },
    { pattern: /^1[3-9]\d{9}$/, message: '请输入正确的手机号码', trigger: 'blur' }
  ]
}

/** 切换每页条数时回到第一页重新查询 */
const handleSizeChange = () => {
  pageNum.value = 1
  fetchData()
}

const fetchData = async () => {
  loading.value = true
  try {
    const params: { pageNum: number; pageSize: number; region?: string; level?: string; status?: number; keyword?: string } = {
      pageNum: pageNum.value,
      pageSize: pageSize.value
    }
    if (filter.region) params.region = filter.region
    if (filter.level) params.level = filter.level
    if (filter.status !== undefined) params.status = filter.status
    if (filter.keyword) params.keyword = filter.keyword

    const res = await storeApi.getList(params) as PageResult<StoreItem>
    tableData.value = res.records || []
    total.value = res.total || 0
  } catch (error) {
    console.error('获取门店列表失败:', error)
    ElMessage.error('获取门店列表失败')
  } finally {
    loading.value = false
  }
}

const resetFilters = () => {
  filter.region = ''
  filter.level = ''
  filter.status = undefined
  filter.keyword = ''
  pageNum.value = 1
  fetchData()
}

const goDetail = (id: number) => {
  router.push(`/store/detail/${id}`)
}

const showAddDialog = () => {
  isEdit.value = false
  formData.value = initFormData()
  dialogVisible.value = true
}

const showEditDialog = (row: StoreItem) => {
  isEdit.value = true
  formData.value = { ...row }
  dialogVisible.value = true
}

const handleSubmit = async () => {
  if (!formRef.value) return
  await formRef.value.validate(async (valid) => {
    if (!valid) return
    submitLoading.value = true
    try {
      if (isEdit.value) {
        await storeApi.update(formData.value)
        ElMessage.success('门店信息已更新')
      } else {
        await storeApi.save(formData.value)
        ElMessage.success('门店已新增')
      }
      dialogVisible.value = false
      fetchData()
    } catch (error) {
      ElMessage.error(getErrorMessage(error, '操作失败'))
    } finally {
      submitLoading.value = false
    }
  })
}

const handleStatusChange = async (row: StoreItem) => {
  try {
    await storeApi.toggleStatus(row.id, row.status)
    ElMessage.success(`门店已${row.status === '0' ? '启用' : '禁用'}`)
  } catch (error) {
    row.status = row.status === '0' ? '1' : '0'
    ElMessage.error(getErrorMessage(error, '状态更新失败'))
  }
}

const handleDelete = async (row: StoreItem) => {
  try {
    await ElMessageBox.confirm(`确认要删除门店【${row.storeName}】吗？`, '删除确认', {
      type: 'warning'
    })
    await storeApi.delete(row.id)
    ElMessage.success('门店已删除')
    fetchData()
  } catch (error) {
    if (error !== 'cancel') {
      ElMessage.error(getErrorMessage(error, '删除失败'))
    }
  }
}

onMounted(fetchData)
</script>

<style scoped lang="scss">
.pagination-bar {
  margin-top: 20px;
  display: flex;
  justify-content: flex-end;
}
</style>