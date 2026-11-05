<template>
  <div class="file-config-management">
    <PageHeader title="文件存储配置" description="管理文件存储平台配置，支持本地存储、云存储等多种存储方式" />

    <ContentCard>
      <FilterBar>
        <el-input v-model="filter.keyword" placeholder="配置名称" clearable style="width:180px" @keyup.enter="fetchData" />
        <el-select v-model="filter.storage" placeholder="存储类型" clearable style="width:140px">
          <el-option v-for="item in getDictItems('file_storage_type')" :key="item.itemCode"
                     :label="item.itemLabel"
                     :value="item.itemValue" />
        </el-select>
        <template #extra>
          <el-button type="primary" @click="fetchData">查询</el-button>
          <el-button @click="resetFilter">重置</el-button>
          <el-button v-permission="'file:config:edit'" type="success" @click="showDialog()">新增配置</el-button>
        </template>
      </FilterBar>

      <el-table :data="tableData" border stripe v-loading="loading" highlight-current-row>
        <el-table-column type="index" label="序号" width="60" align="center" />
        <el-table-column prop="name" label="配置名称" min-width="180" />
        <el-table-column prop="storage" label="存储类型" width="120" align="center">
          <template #default="{ row }">
            <el-tag :type="getStorageTagType(row.storage)" size="small">
              {{ getDictLabel('file_storage_type',row.storage) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="code" label="存储编号" width="150" />
        <el-table-column prop="master" label="主配置" width="80" align="center">
          <template #default="{ row }">
            <el-tag v-if="row.master" type="success" size="small">是</el-tag>
            <el-tag v-else type="info" size="small">否</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="remark" label="备注说明" min-width="200" show-overflow-tooltip />
        <el-table-column prop="createTime" label="创建时间" width="170" align="center" />
        <el-table-column label="操作" width="200" fixed="right" align="center">
          <template #default="{ row }">
            <el-button v-permission="'file:config:edit'" link type="primary" size="small" @click="showDialog(row)">编辑</el-button>
            <el-button v-if="!row.master" v-permission="'file:config:edit'" link type="primary" size="small" @click="setMaster(row)">设为主配置</el-button>
            <el-button v-if="!row.master" v-permission="'file:config:edit'" link type="danger" size="small" @click="handleDelete(row)">删除</el-button>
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
          @current-change="fetchData"
        />
      </div>
    </ContentCard>

    <el-dialog v-model="dialogVisible" :title="isEdit ? '编辑配置' : '新增配置'" width="600px" destroy-on-close>
      <el-form ref="formRef" :model="formData" :rules="formRules" label-width="120px">
        <el-row :gutter="20">
          <el-col :span="12">
            <el-form-item label="配置名称" prop="name">
              <el-input v-model="formData.name" placeholder="请输入配置名称" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="存储类型" prop="storage">
              <el-select v-model="formData.storage" placeholder="选择存储类型" style="width: 100%">
                <el-option v-for="item in getDictItems('file_storage_type')" :key="item.itemCode"
                           :label="item.itemLabel"
                           :value="item.itemValue"/>
              </el-select>
            </el-form-item>
          </el-col>
        </el-row>
        <el-row :gutter="20">
          <el-col :span="12">
            <el-form-item label="设为主配置">
              <el-switch v-model="formData.master" active-text="是" inactive-text="否" />
            </el-form-item>
          </el-col>
        </el-row>
        <el-form-item label="存储配置(JSON)" prop="configText">
          <el-input v-model="formData.configText" type="textarea" :rows="6" :placeholder="configPlaceholder" />
        </el-form-item>
        <el-form-item label="备注说明">
          <el-input v-model="formData.remark" type="textarea" :rows="2" placeholder="请输入备注说明" />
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
import { ref, reactive, onMounted } from 'vue'
import { ElMessage, ElMessageBox, FormInstance, FormRules } from 'element-plus'
import PageHeader from '@/components/PageHeader.vue'
import ContentCard from '@/components/ContentCard.vue'
import FilterBar from '@/components/FilterBar.vue'
import { fileApi } from '@/api'
import { useDict } from '@/utils/dict'
import type { PageParam } from '@/types'

const { getDictLabel,getDictItems } = useDict()
const loading = ref(false)
const submitLoading = ref(false)
const dialogVisible = ref(false)
const isEdit = ref(false)
const formRef = ref<FormInstance>()
const total = ref(0)

interface FileConfig {
  id?: number
  name: string
  storage: string
  code?: string
  config: Record<string, unknown>
  configText: string  // JSON 字符串，用于表单输入
  remark: string
  master: boolean
  createTime?: string
  updateTime?: string
}

/** 列表行：后端不返回 configText，JSON 由 config 序列化 */
interface FileConfigRow {
  id?: number
  name: string
  storage: string
  code?: string
  config?: Record<string, unknown>
  remark?: string
  master: boolean
  createTime?: string
  updateTime?: string
}

/** 列表接口返回体：历史版本返回 list，新版本返回 records */
interface FileConfigPageResult {
  list?: FileConfigRow[]
  records?: FileConfigRow[]
  total?: number
}

const pageParam = reactive({
  pageNum: 1,
  pageSize: 10
})

const filter = reactive({
  keyword: '',
  storage: ''
})

const initFormData = (): FileConfig => ({
  name: '',
  storage: 'LOCAL',
  code: '',
  config: {},
  configText: '',
  remark: '',
  master: false
})

const formData = reactive<FileConfig>(initFormData())

// 模板里直接写含花括号的 JSON 会让 Volar 误解析后续绑定，放到脚本常量里
const configPlaceholder = '如：{"basePath":"/uploads","urlPrefix":"http://localhost:8080/file/"}'

const formRules: FormRules = {
  name: [{ required: true, message: '请输入配置名称', trigger: 'blur' }],
  storage: [{ required: true, message: '请选择存储类型', trigger: 'change' }],
  configText: [{ required: true, message: '请输入存储配置', trigger: 'blur' }]
}

const tableData = ref<FileConfigRow[]>([])

const storageMap: Record<string, string> = {
  LOCAL: '本地存储',
  ALIYUN_OSS: '阿里云OSS',
  HUAWEI_OBS: '华为云OBS',
  QINIU_KODO: '七牛云Kodo',
  TENCENT_COS: '腾讯云COS',
  BAIDU_BOS: '百度云BOS',
  UPYUN_USS: '又拍云USS',
  MINIO: 'MinIO',
  AMAZON_S3: 'Amazon S3',
  FTP: 'FTP',
  SFTP: 'SFTP',
  WEBDAV: 'WebDAV',
  GOOGLE_CLOUD_STORAGE: 'GoogleCloud Storage'
}

const storageTagTypeMap: Record<string, string> = {
  LOCAL: '',
  ALIYUN_OSS: 'success',
  HUAWEI_OBS: 'success',
  QINIU_KODO: 'success',
  TENCENT_COS: 'success',
  BAIDU_BOS: 'success',
  UPYUN_USS: 'success',
  MINIO: 'warning',
  AMAZON_S3: 'success',
  FTP: 'info',
  SFTP: 'info',
  WEBDAV: 'info',
  GOOGLE_CLOUD_STORAGE: 'success'
}

const getStorageLabel = (storage?: string) => {
  return storageMap[storage || ''] || storage || '-'
}

const getStorageTagType = (storage?: string) => {
  return storageTagTypeMap[storage || ''] || 'info'
}

/** 切换每页条数时回到第一页重新查询 */
const handleSizeChange = () => {
  pageParam.pageNum = 1
  fetchData()
}

const fetchData = async () => {
  loading.value = true
  try {
    const params: PageParam & { keyword?: string; storage?: string } = { ...pageParam }
    if (filter.keyword) params.keyword = filter.keyword
    if (filter.storage) params.storage = filter.storage
    const res = await fileApi.getConfigList(params) as FileConfigPageResult
    tableData.value = res.list || res.records || []
    total.value = res.total || 0
  } catch (error) {
    console.error('获取文件配置列表失败:', error)
  } finally {
    loading.value = false
  }
}

const resetFilter = () => {
  Object.assign(filter, { keyword: '', storage: '' })
  pageParam.pageNum = 1
  fetchData()
}

const showDialog = (row?: FileConfigRow) => {
  if (row) {
    isEdit.value = true
    Object.assign(formData, {
      id: row.id,
      name: row.name,
      storage: row.storage,
      code: row.code || '',
      config: row.config || {},
      configText: row.config ? JSON.stringify(row.config, null, 2) : '',
      remark: row.remark || '',
      master: row.master || false
    })
  } else {
    isEdit.value = false
    Object.assign(formData, initFormData())
  }
  dialogVisible.value = true
}

const handleSubmit = async () => {
  if (!formRef.value) return
  await formRef.value.validate(async (valid) => {
    if (!valid) return
    submitLoading.value = true
    try {
      // 将 JSON 字符串转换为对象
      let configObj: Record<string, unknown> = {}
      if (formData.configText) {
        try {
          configObj = JSON.parse(formData.configText)
        } catch (e) {
          ElMessage.error('存储配置 JSON 格式不正确')
          submitLoading.value = false
          return
        }
      }
      if (isEdit.value) {
        await fileApi.updateConfig({
          id: formData.id!,
          name: formData.name,
          storage: formData.storage,
          config: configObj,
          remark: formData.remark,
          master: formData.master
        })
        ElMessage.success('文件配置已更新')
      } else {
        await fileApi.createConfig({
          name: formData.name,
          storage: formData.storage,
          config: configObj,
          remark: formData.remark,
          master: formData.master
        })
        ElMessage.success('文件配置已新增')
      }
      dialogVisible.value = false
      fetchData()
    } catch {
      // 错误提示由 request 拦截器统一弹出，页面不再重复 toast
    } finally {
      submitLoading.value = false
    }
  })
}

const setMaster = async (row: FileConfigRow) => {
  try {
    await fileApi.setMasterConfig(row.id!)
    ElMessage.success('已设为主配置')
    fetchData()
  } catch {
    // 错误提示由 request 拦截器统一弹出，页面不再重复 toast
  }
}

const handleDelete = (row: FileConfigRow) => {
  ElMessageBox.confirm(`确认要删除配置【${row.name}】吗？`, '警告', {
    type: 'error'
  }).then(async () => {
    try {
      await fileApi.deleteConfig(row.id!)
      ElMessage.success('配置已删除')
      fetchData()
    } catch {
      // 错误提示由 request 拦截器统一弹出，页面不再重复 toast
    }
  }).catch(() => {})
}

onMounted(() => {
  fetchData()
})
</script>

<style scoped lang="scss">
</style>