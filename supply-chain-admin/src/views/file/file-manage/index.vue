<template>
  <div class="file-manage">
    <PageHeader title="文件管理" description="管理系统中的文件资源，支持上传、下载、预览和删除操作" />

    <ContentCard>
      <FilterBar>
        <el-input v-model="filter.originalFilename" placeholder="文件名/原文件名" clearable style="width:220px" @keyup.enter="fetchData" />
        <template #extra>
          <el-button type="primary" @click="fetchData">查询</el-button>
          <el-button @click="resetFilter">重置</el-button>
          <el-button type="success" @click="showUploadDialog()">上传文件</el-button>
          <el-button v-permission="'file:delete'" @click="handleBatchDelete" :disabled="selectedIds.length === 0">批量删除</el-button>
        </template>
      </FilterBar>

      <el-table 
        :data="tableData" 
        border 
        stripe 
        v-loading="loading" 
        highlight-current-row
        @selection-change="handleSelectionChange"
      >
        <el-table-column type="selection" width="50" />
        <el-table-column type="index" label="序号" width="60" align="center" />
        <el-table-column label="文件预览" width="80" align="center">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="previewFile(row)">预览</el-button>
          </template>
        </el-table-column>
        <el-table-column prop="originalFilename" label="原文件名" min-width="200" />
        <el-table-column prop="filename" label="存储文件名" min-width="200" />
        <el-table-column prop="size" label="文件大小" width="120" align="center">
          <template #default="{ row }">
            {{ formatFileSize(row.size) }}
          </template>
        </el-table-column>
        <el-table-column prop="contentType" label="文件类型" width="100" align="center" />
        <el-table-column prop="platform" label="存储平台" width="120" align="center">
          <template #default="{ row }">
            <el-tag size="small">{{  getDictLabel('file_storage_type',row.platform)  }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="createTime" label="上传时间" width="170" align="center" />
        <el-table-column label="操作" width="180" fixed="right" align="center">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="downloadFile(row)">下载</el-button>
            <el-button v-permission="'file:delete'" link type="danger" size="small" @click="handleDelete(row)">删除</el-button>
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

    <!-- 上传文件弹窗 -->
    <el-dialog v-model="uploadDialogVisible" title="上传文件" width="450px" destroy-on-close>
      <el-form ref="uploadFormRef" :model="uploadForm" label-width="100px">
        <el-form-item label="选择文件">
          <el-upload
            v-model:file-list="uploadFileList"
            :auto-upload="false"
            :on-change="handleFileChange"
            :limit="1"
            accept=".jpg,.png,.gif,.pdf,.doc,.docx,.xls,.xlsx,.txt"
            class="upload-demo"
          >
            <el-button type="primary">点击选择文件</el-button>
          </el-upload>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="uploadDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="uploading" @click="handleUpload">上传文件</el-button>
      </template>
    </el-dialog>

    <!-- 文件预览弹窗 -->
    <el-dialog v-model="previewDialogVisible" title="文件预览" width="800px" :close-on-click-modal="false">
      <div v-if="previewUrl" class="preview-container">
        <img v-if="isImageFile" :src="previewUrl" class="preview-image" />
        <div v-else class="preview-other">
          <el-icon class="file-icon"><Document /></el-icon>
          <p class="file-name">{{ previewFileName }}</p>
          <el-button type="primary" @click="downloadPreview">下载文件</el-button>
        </div>
      </div>
      <template #footer>
        <el-button @click="previewDialogVisible = false">关闭</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, onMounted, computed } from 'vue'
import { ElMessage, ElMessageBox, FormInstance } from 'element-plus'
import type { UploadUserFile } from 'element-plus'
import { Document } from '@element-plus/icons-vue'
import PageHeader from '@/components/PageHeader.vue'
import ContentCard from '@/components/ContentCard.vue'
import FilterBar from '@/components/FilterBar.vue'
import { fileApi } from '@/api'
import { useDict } from '@/utils/dict'
import { getErrorMessage } from '@/utils/error'
import type { PageParam } from '@/types'

const { getDictLabel } = useDict()
const loading = ref(false)
const uploading = ref(false)
const uploadDialogVisible = ref(false)
const previewDialogVisible = ref(false)
const previewUrl = ref('')
const previewFileName = ref('')
const currentFile = ref<FileInfo | null>(null)
const uploadFormRef = ref<FormInstance>()
const uploadFileList = ref<UploadUserFile[]>([])
const selectedIds = ref<number[]>([])
const total = ref(0)

interface FileInfo {
  id: number
  originalFilename: string
  filename: string
  size: number
  ext: string
  platform: string
  objectType: string
  objectId: string
  url: string
  // 后端返回的签名预览地址与下载地址，优先使用
  previewPath?: string
  downloadPath?: string
  createTime: string
}

interface UploadForm {
}

/** 列表接口返回体：历史版本返回 list，新版本返回 records */
interface FilePageResult {
  list?: FileInfo[]
  records?: FileInfo[]
  total?: number
}

const pageParam = reactive({
  pageNum: 1,
  pageSize: 10
})

const filter = reactive({
  originalFilename: ''
})

const uploadForm = reactive<UploadForm>({
})

const tableData = ref<FileInfo[]>([])

const isImageFile = computed(() => {
  const imageExts = ['jpg', 'jpeg', 'png', 'gif', 'bmp', 'webp']
  const ext = previewFileName.value.split('.').pop()?.toLowerCase()
  return imageExts.includes(ext || '')
})

const formatFileSize = (bytes?: number) => {
  if (!bytes) return '0 B'
  const k = 1024
  const sizes = ['B', 'KB', 'MB', 'GB']
  const i = Math.floor(Math.log(bytes) / Math.log(k))
  return parseFloat((bytes / Math.pow(k, i)).toFixed(2)) + ' ' + sizes[i]
}

/** 切换每页条数时回到第一页重新查询 */
const handleSizeChange = () => {
  pageParam.pageNum = 1
  fetchData()
}

const fetchData = async () => {
  loading.value = true
  try {
    const params: PageParam & { originalFilename?: string } = { ...pageParam }
    if (filter.originalFilename) params.originalFilename = filter.originalFilename
    const res = await fileApi.getFileList(params) as FilePageResult
    tableData.value = res.list || res.records || []
    total.value = res.total || 0
  } catch (error) {
    console.error('获取文件列表失败:', error)
  } finally {
    loading.value = false
  }
}

const resetFilter = () => {
  Object.assign(filter, { originalFilename: '' })
  pageParam.pageNum = 1
  fetchData()
}

const showUploadDialog = () => {
  uploadFileList.value = []
  uploadDialogVisible.value = true
}

const handleFileChange = (file: UploadUserFile) => {
  uploadFileList.value = [file]
}

const handleUpload = async () => {
  if (uploadFileList.value.length === 0) {
    ElMessage.warning('请先选择文件')
    return
  }

  uploading.value = true
  try {
    const file = uploadFileList.value[0].raw
    if (!file) return
    await fileApi.uploadFile(file)
    ElMessage.success('文件上传成功')
    uploadDialogVisible.value = false
    fetchData()
  } catch {
    // 错误提示由 request 拦截器统一弹出，页面不再重复 toast
  } finally {
    uploading.value = false
  }
}

const handleSelectionChange = (val: FileInfo[]) => {
  selectedIds.value = val.map(item => item.id)
}

const handleBatchDelete = () => {
  ElMessageBox.confirm(`确认要删除选中的 ${selectedIds.value.length} 个文件吗？`, '警告', {
    type: 'error'
  }).then(async () => {
    try {
      await fileApi.deleteFiles(selectedIds.value)
      ElMessage.success('文件已删除')
      selectedIds.value = []
      fetchData()
    } catch {
      // 错误提示由 request 拦截器统一弹出，页面不再重复 toast
    }
  }).catch(() => {})
}

const handleDelete = (row: FileInfo) => {
  ElMessageBox.confirm(`确认要删除文件【${row.originalFilename}】吗？`, '警告', {
    type: 'error'
  }).then(async () => {
    try {
      await fileApi.deleteFiles([row.id!])
      ElMessage.success('文件已删除')
      fetchData()
    } catch {
      // 错误提示由 request 拦截器统一弹出，页面不再重复 toast
    }
  }).catch(() => {})
}

const previewFile = async (row: FileInfo) => {
  try {
    // 优先使用后端签名预览地址（免登录 <img> 可读），存储直链仅作兜底
    previewUrl.value = row.previewPath || row.url
    currentFile.value = row
    previewFileName.value = row.originalFilename
    previewDialogVisible.value = true
  } catch (error) {
    console.error('预览文件失败:', error)
    ElMessage.error('预览文件失败')
  }
}

const downloadFile = async (row: FileInfo) => {
  try {
    // 下载接口强制验签，未带签名的直链返回 403；签名地址在列表数据里已生成
    const url = row.downloadPath || await fileApi.getFileDownloadUrl(row.id) as string
    const link = document.createElement('a')
    link.href = url
    document.body.appendChild(link)
    link.click()
    document.body.removeChild(link)
  } catch (error) {
    ElMessage.error(getErrorMessage(error, '下载失败'))
  }
}

const downloadPreview = () => {
  if (currentFile.value) {
    downloadFile(currentFile.value)
  }
}

onMounted(() => {
  fetchData()
})
</script>

<style scoped lang="scss">
.preview-container {
  padding: 20px;
  text-align: center;
}

.preview-image {
  max-width: 100%;
  max-height: 500px;
  border-radius: 8px;
}

.preview-other {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 60px 20px;
}

.file-icon {
  font-size: 80px;
  color: #8a94a6;
  margin-bottom: 16px;
}

.file-name {
  font-size: 16px;
  color: #5c6679;
  margin-bottom: 20px;
}
</style>