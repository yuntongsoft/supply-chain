<template>
  <div class="config-management">
    <PageHeader title="系统参数配置" description="维护系统全局运行参数、业务规则阈值及超时提醒配置" />

    <ContentCard>
      <FilterBar>
        <el-input v-model="filter.keyword" placeholder="参数名称/键名" clearable style="width:180px" @keyup.enter="handleSearch" />
        <el-select v-model="filter.configGroup" placeholder="选择分组" clearable style="width:140px">
          <el-option
              v-for="item in getDictItems('config_group')"
              :key="item.itemCode"
              :label="item.itemLabel"
              :value="item.itemValue"
          />
        </el-select>
        <el-select v-model="filter.status" placeholder="状态" clearable style="width:100px">
          <el-option
              v-for="item in getDictItems('common_status')"
              :key="item.itemCode"
              :label="item.itemLabel"
              :value="item.itemValue"
          />
        </el-select>
        <template #extra>
          <el-button type="primary" @click="handleSearch">查询</el-button>
          <el-button @click="resetFilter">重置</el-button>
          <el-button v-permission="'system:config:edit'" type="success" @click="showDialog()">新增参数</el-button>
        </template>
      </FilterBar>

      <el-table :data="tableData" border stripe v-loading="loading" highlight-current-row>
        <el-table-column type="index" label="序号" width="60" align="center" />
        <el-table-column prop="configName" label="参数名称" min-width="180" />
        <el-table-column prop="configKey" label="参数键名" width="200">
          <template #default="{ row }">
            <code class="config-key">{{ row.configKey }}</code>
          </template>
        </el-table-column>
        <el-table-column prop="configValue" label="参数值" width="150" align="center">
          <template #default="{ row }">
            <el-tag effect="plain">{{ row.configValue }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="configGroup" label="分组" width="100" align="center">
          <template #default="{ row }">
            <el-tag :type="getGroupTagType(row.configGroup)" size="small">
              {{ getDictLabel('config_group',row.configGroup) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="80" align="center">
          <template #default="{ row }">
            <el-tag :type="row.status === '0' ? 'success' : 'danger'" size="small">
              {{getDictLabel('common_status',row.status)  }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="remark" label="备注说明" min-width="200" show-overflow-tooltip />
        <el-table-column prop="updateTime" label="更新时间" width="170" align="center" />
        <el-table-column label="操作" width="150" fixed="right" align="center">
          <template #default="{ row }">
            <el-button v-permission="'system:config:edit'" link type="primary" size="small" @click="showDialog(row)">编辑</el-button>
            <el-button v-permission="'system:config:edit'" link type="danger" size="small" @click="handleDelete(row)">删除</el-button>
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
          @size-change="handleSizeChange"
          @current-change="handlePageChange"
        />
      </div>
    </ContentCard>

    <el-dialog v-model="dialogVisible" :title="isEdit ? '编辑参数' : '新增参数'" width="550px" destroy-on-close>
      <el-form ref="formRef" :model="formData" :rules="formRules" label-width="110px">
        <el-row :gutter="20">
          <el-col :span="12">
            <el-form-item label="参数名称" prop="configName">
              <el-input v-model="formData.configName" placeholder="请输入参数名称" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="参数键名" prop="configKey">
              <el-input v-model="formData.configKey" placeholder="如：MAX_QTY" :disabled="isEdit" />
            </el-form-item>
          </el-col>
        </el-row>
        <el-row :gutter="20">
          <el-col :span="12">
            <el-form-item label="参数值" prop="configValue">
              <el-input v-model="formData.configValue" placeholder="请输入参数值" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="参数分组">
              <el-select v-model="formData.configGroup" placeholder="选择分组" style="width: 100%">
                <el-option
                    v-for="item in getDictItems('config_group')"
                    :key="item.itemCode"
                    :label="item.itemLabel"
                    :value="item.itemValue"
                />
              </el-select>
            </el-form-item>
          </el-col>
        </el-row>
        <el-form-item label="备注说明">
          <el-input v-model="formData.remark" type="textarea" :rows="3" placeholder="请输入备注说明" />
        </el-form-item>
        <el-form-item label="启用状态">
          <el-radio-group v-model="formData.status">
            <el-radio  v-for="item in getDictItems('common_status')"  :key="item.itemCode" :value="item.itemValue">{{item.itemLabel}}</el-radio>
          </el-radio-group>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitLoading" @click="handleSubmit">保存配置</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
/**
 * 系统参数配置页：全局运行参数的新增/编辑/删除，系统内置参数禁止删除。
 * 数据来源：systemApi.getConfigList / saveConfig / updateConfig / deleteConfig。
 */
import { ref, reactive, onMounted } from 'vue'
import { ElMessage, ElMessageBox, FormInstance, FormRules } from 'element-plus'
import { systemApi } from '@/api'
import PageHeader from '@/components/PageHeader.vue'
import ContentCard from '@/components/ContentCard.vue'
import FilterBar from '@/components/FilterBar.vue'
import { useDict } from '@/utils/dict'

type TagType = 'success' | 'warning' | 'info' | 'danger' | 'primary'

const { getDictLabel,getDictItems } = useDict()
const loading = ref(false)
const submitLoading = ref(false)
const dialogVisible = ref(false)
const isEdit = ref(false)
const formRef = ref<FormInstance>()
const total = ref(0)

interface SysConfig {
  id?: number
  configKey: string
  configValue: string
  configName: string
  configGroup: string
  isSystem: string
  remark: string
  status: string
  createTime?: string
  updateTime?: string
}

/** 参数列表查询参数 */
interface ConfigQuery {
  pageNum: number
  pageSize: number
  keyword?: string
  configGroup?: string
  status?: number | null
}

/** 分页响应 */
interface PageResult<T> {
  records?: T[]
  total?: number
}

const pageParam = reactive({
  pageNum: 1,
  pageSize: 10
})

const filter = reactive({
  keyword: '',
  configGroup: '',
  status: null as number | null
})

const initFormData = (): SysConfig => ({
  configKey: '',
  configValue: '',
  configName: '',
  configGroup: 'system',
  isSystem: '0',
  remark: '',
  status: '0'
})

const formData = reactive<SysConfig>(initFormData())

const formRules: FormRules = {
  configName: [{ required: true, message: '请输入参数名称', trigger: 'blur' }],
  configKey: [{ required: true, message: '请输入参数键名', trigger: 'blur' }],
  configValue: [{ required: true, message: '请输入参数值', trigger: 'blur' }]
}

const tableData = ref<SysConfig[]>([])

const GROUP_TAGS: Record<string, TagType> = {
  business: 'warning',
  system: 'info',
  inventory: 'success',
  price: 'danger'
}

/** 参数分组 → 标签色 */
const getGroupTagType = (group?: string): TagType => GROUP_TAGS[group || ''] || 'info'

/** 组合筛选与分页条件拉取系统参数列表 */
const fetchData = async () => {
  loading.value = true
  try {
    const params: ConfigQuery = { ...pageParam }
    if (filter.keyword) params.keyword = filter.keyword
    if (filter.configGroup) params.configGroup = filter.configGroup
    if (filter.status !== null) params.status = filter.status
    const res = (await systemApi.getConfigList(params)) as PageResult<SysConfig> | null
    tableData.value = res?.records || []
    total.value = res?.total || 0
  } catch {
    // 错误提示由 request 拦截器统一弹出，页面不再重复 toast
  } finally {
    loading.value = false
  }
}

/** 查询按钮统一把页码归到第一页 */
const handleSearch = () => {
  pageParam.pageNum = 1
  fetchData()
}

/** 翻页：按所选页码重新拉取 */
const handlePageChange = (page: number) => {
  pageParam.pageNum = page
  fetchData()
}

/** 改变每页条数：回到第一页重新拉取 */
const handleSizeChange = (size: number) => {
  pageParam.pageSize = size
  pageParam.pageNum = 1
  fetchData()
}

/** 重置筛选条件并重新查询 */
const resetFilter = () => {
  Object.assign(filter, { keyword: '', configGroup: '', status: null })
  pageParam.pageNum = 1
  fetchData()
}

/** 打开新增/编辑弹窗（传 row 为编辑回填） */
const showDialog = (row?: SysConfig) => {
  if (row) {
    isEdit.value = true
    Object.assign(formData, {
      id: row.id,
      configKey: row.configKey,
      configValue: row.configValue,
      configName: row.configName,
      configGroup: row.configGroup || 'system',
      isSystem: row.isSystem,
      remark: row.remark || '',
      status: row.status
    })
  } else {
    isEdit.value = false
    Object.assign(formData, initFormData())
  }
  dialogVisible.value = true
}

/** 校验并提交参数新增/编辑 */
const handleSubmit = async () => {
  if (!formRef.value) return
  await formRef.value.validate(async (valid) => {
    if (!valid) return
    submitLoading.value = true
    try {
      if (isEdit.value) {
        await systemApi.updateConfig({
          id: formData.id!,
          configName: formData.configName,
          configValue: formData.configValue,
          configGroup: formData.configGroup,
          remark: formData.remark,
          status: formData.status
        })
        ElMessage.success('系统参数已更新')
      } else {
        await systemApi.saveConfig({
          configKey: formData.configKey,
          configName: formData.configName,
          configValue: formData.configValue,
          configGroup: formData.configGroup,
          remark: formData.remark,
          status: formData.status
        })
        ElMessage.success('系统参数已新增')
      }
      dialogVisible.value = false
      fetchData()
    } catch (error) {
      // 错误提示由 request 拦截器统一弹出，页面不再重复 toast
    } finally {
      submitLoading.value = false
    }
  })
}

/** 删除参数（系统内置参数拦截，确认后调接口） */
const handleDelete = (row: SysConfig) => {
  if (row.isSystem === '1') {
    ElMessage.warning('系统内置参数不允许删除')
    return
  }
  ElMessageBox.confirm(`确认要删除参数【${row.configName}】吗？`, '警告', {
    type: 'error'
  }).then(async () => {
    try {
      await systemApi.deleteConfig(row.id!)
      ElMessage.success('参数已删除')
      fetchData()
    } catch (error) {
      // 错误提示由 request 拦截器统一弹出，页面不再重复 toast
    }
  }).catch(() => {})
}

onMounted(() => {
  fetchData()
})
</script>

<style scoped lang="scss">
.config-key {
  background: #f1f5f9;
  padding: 2px 6px;
  border-radius: 4px;
  color: #5c6679;
  font-family: monospace;
  font-size: 13px;
}
</style>