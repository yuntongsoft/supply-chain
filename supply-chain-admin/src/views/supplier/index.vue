<template>
  <div class="supplier">
    <PageHeader title="供应商管理" description="管理合作供应商档案、资质、评分及历史中标情况" />

    <ContentCard>
      <FilterBar>
        <el-select v-model="filter.level" placeholder="供应商等级" clearable style="width:160px">
          <el-option label="全部" value="" />
          <el-option
              v-for="item in getDictItems('level')"
              :key="item.itemCode"
              :label="item.itemLabel"
              :value="item.itemValue"
          />
        </el-select>
        <el-select v-model="filter.status" placeholder="状态" clearable style="width:160px">
          <el-option label="全部" value="" />
          <el-option
              v-for="item in getDictItems('common_status')"
              :key="item.itemCode"
              :label="item.itemLabel"
              :value="item.itemValue"
          />
        </el-select>
        <el-input v-model="filter.keyword" placeholder="搜索供应商名称" clearable style="width:240px" />
        <el-button type="primary" :loading="loading" @click="fetchData">查询</el-button>
        <el-button @click="resetFilters">重置</el-button>
        <template #extra>
          <el-button v-permission="'supplier:edit'" type="primary" @click="showDialog()">新增供应商</el-button>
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
        <el-table-column prop="supplierCode" label="供应商编码" width="140" />
        <el-table-column prop="supplierName" label="供应商名称" min-width="200" />
        <el-table-column prop="contactName" label="联系人" width="100" />
        <el-table-column prop="contactPhone" label="联系电话" width="140" />
        <el-table-column prop="level" label="等级" width="100" align="center">
          <template #default="{ row }">
            <el-tag :type="row.level === 'A' ? 'success' : row.level === 'B' ? 'warning' : 'info'" size="small">{{ row.level }}级</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="performanceScore" label="评分" width="80" align="center">
          <template #default="{ row }">{{ row.performanceScore }}</template>
        </el-table-column>
        <el-table-column prop="quoteCount" label="报价数" width="80" align="center" />
        <el-table-column prop="winRate" label="中标率" width="100" align="center">
          <template #default="{ row }">
            <el-progress :percentage="Number(row.winRate)" :stroke-width="6" :color="Number(row.winRate) > 70 ? '#065f46' : '#3a6da0'" />
          </template>
        </el-table-column>
        <el-table-column label="状态" width="100" align="center">
          <template #default="{ row }">
            <el-switch
              v-model="row.status"
              :disabled="!userStore.hasPermission('supplier:edit')"
              active-value="0"
              inactive-value="1"
              @change="handleToggleStatus(row)"
            />
          </template>
        </el-table-column>
        <el-table-column label="操作" width="220" fixed="right">
          <template #default="{ row }">
            <el-button type="primary" link size="small" @click="router.push('/supplier/detail/' + row.id)">详情</el-button>
            <el-button v-permission="'supplier:edit'" link size="small" @click="showDialog(row)">编辑</el-button>
            <el-button v-permission="'supplier:edit'" type="danger" link size="small" @click="handleDelete(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>

      <div class="pagination-bar">
        <el-pagination 
          v-model:current-page="pageParam.pageNum" 
          v-model:page-size="pageParam.pageSize"
          layout="total, sizes, prev, pager, next" 
          :total="total" 
          :page-sizes="[10, 20, 50, 100]"
          @size-change="handleSizeChange"
          @current-change="fetchData"
        />
      </div>
    </ContentCard>

    <el-dialog v-model="dialogVisible" :title="isEdit ? '编辑供应商' : '新增供应商'" width="600px" destroy-on-close>
      <el-form ref="formRef" :model="formData" :rules="formRules" label-width="120px">
        <el-form-item label="供应商编码" prop="supplierCode">
          <el-input v-model="formData.supplierCode" :disabled="isEdit" placeholder="自动生成或手动输入" />
        </el-form-item>
        <el-form-item label="供应商名称" prop="supplierName">
          <el-input v-model="formData.supplierName" placeholder="请输入供应商名称" />
        </el-form-item>
        <el-form-item label="供应商简称" prop="shortName">
          <el-input v-model="formData.shortName" placeholder="请输入供应商简称" />
        </el-form-item>
        <el-form-item label="联系人" prop="contactName">
          <el-input v-model="formData.contactName" placeholder="请输入联系人" />
        </el-form-item>
        <el-form-item label="联系电话" prop="contactPhone">
          <el-input v-model="formData.contactPhone" placeholder="请输入联系电话" />
        </el-form-item>
        <el-form-item label="供应商等级" prop="level">
          <el-select v-model="formData.level" placeholder="请选择等级" style="width:100%">
            <el-option
                v-for="item in getDictItems('level')"
                :key="item.itemCode"
                :label="item.itemLabel"
                :value="item.itemValue"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="结算账期" prop="paymentTermDays">
          <el-input-number
            v-model="formData.paymentTermDays"
            :min="0"
            :max="365"
            :step="1"
            step-strictly
            controls-position="right"
            style="width: 140px"
          />
          <span class="form-tip">天，0 为现结；收货行到期日 = 业务日期 + 账期，改这里不回溯已入账的历史行</span>
        </el-form-item>
        <el-form-item label="联系地址" prop="address">
          <el-input v-model="formData.address" placeholder="请输入联系地址" />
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
import { ref, reactive, onMounted, nextTick } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox, FormInstance, FormRules } from 'element-plus'
import { supplierApi } from '@/api'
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
const submitLoading = ref(false)
const dialogVisible = ref(false)
const isEdit = ref(false)
const formRef = ref<FormInstance>()

const pageParam = reactive({
  pageNum: 1,
  pageSize: 10
})

const filter = reactive({
  level: '',
  status: '',
  keyword: ''
})

const total = ref(0)

interface SupplierItem {
  id: number
  supplierCode: string
  supplierName: string
  shortName: string
  contactName: string
  contactPhone: string
  level: string
  status: string
  quoteCount: number
  winCount: number
  winRate: number
  performanceScore: number
  paymentTermDays: number
  address: string
  remark: string
}

const tableData = ref<SupplierItem[]>([])

const initFormData = (): SupplierItem => ({
  id: 0,
  supplierCode: '',
  supplierName: '',
  shortName: '',
  contactName: '',
  contactPhone: '',
  level: 'B',
  status: '0',
  quoteCount: 0,
  winCount: 0,
  winRate: 0,
  performanceScore: 0,
  paymentTermDays: 30,
  address: '',
  remark: ''
})

const formData = ref<SupplierItem>(initFormData())

const formRules: FormRules = {
  supplierName: [{ required: true, message: '请输入供应商名称', trigger: 'blur' }],
  contactName: [{ required: true, message: '请输入联系人', trigger: 'blur' }],
  contactPhone: [
    { required: true, message: '请输入联系电话', trigger: 'blur' }
  ],
  level: [{ required: true, message: '请选择供应商等级', trigger: 'change' }]
}

/** 切换每页条数时回到第一页重新查询 */
const handleSizeChange = () => {
  pageParam.pageNum = 1
  fetchData()
}

const fetchData = async () => {
  loading.value = true
  try {
    const params: { pageNum: number; pageSize: number; level?: string; status?: string; keyword?: string } = { ...pageParam }
    if (filter.level) params.level = filter.level
    if (filter.status !== '') params.status = filter.status
    if (filter.keyword) params.keyword = filter.keyword
    const res = await supplierApi.getList(params) as PageResult<SupplierItem>
    tableData.value = res.records || []
    total.value = res.total || 0
  } catch (error) {
    console.error('获取供应商列表失败:', error)
    ElMessage.error('获取供应商列表失败')
  } finally {
    loading.value = false
  }
}

const resetFilters = () => {
  filter.level = ''
  filter.status = ''
  filter.keyword = ''
  pageParam.pageNum = 1
  fetchData()
}

const showDialog = (row?: SupplierItem) => {
  if (row) {
    isEdit.value = true
    formData.value = { ...row }
  } else {
    isEdit.value = false
    formData.value = initFormData()
  }
  // 使用 nextTick 确保状态更新后再显示弹框
  nextTick(() => {
    dialogVisible.value = true
  })
}

const handleSubmit = async () => {
  if (!formRef.value) return
  await formRef.value.validate(async (valid) => {
    if (!valid) return
    submitLoading.value = true
    try {
      if (isEdit.value) {
        await supplierApi.update(formData.value)
        ElMessage.success('供应商信息已更新')
      } else {
        await supplierApi.save(formData.value)
        ElMessage.success('供应商已新增')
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

const handleToggleStatus = async (row: SupplierItem) => {
  try {
    await supplierApi.toggleStatus(row.id, row.status)
    ElMessage.success(`供应商已${row.status === '0' ? '启用' : '禁用'}`)
  } catch (error) {
    row.status = row.status === '0' ? '1' : '0'
    ElMessage.error(getErrorMessage(error, '状态更新失败'))
  }
}

const handleDelete = async (row: SupplierItem) => {
  try {
    await ElMessageBox.confirm(`确认要删除供应商【${row.supplierName}】吗？`, '删除确认', {
      type: 'warning'
    })
    await supplierApi.delete(row.id)  // 调用后端删除接口
    ElMessage.success('供应商已删除')
    fetchData()
  } catch (error) {
    if (error !== 'cancel') {
      ElMessage.error(getErrorMessage(error, '删除失败'))
    }
  }
}

onMounted(fetchData)
</script>

<style scoped>
.pagination-bar {
  margin-top: 20px;
  display: flex;
  justify-content: flex-end;
}

.form-tip {
  margin-left: 8px;
  font-size: 12px;
  color: #8a94a6;
}
</style>
