<template>
  <!-- 导入思迅要货明细：上传 Excel → 后端聚合，成功/失败均展示结果 -->
  <BaseDialog
    :model-value="visible"
    @update:model-value="$emit('update:visible', $event)"
    title="导入思迅要货明细"
    width="650px"
    :show-confirm="false"
    @open="resetState"
  >
    <el-alert type="info" :closable="false" show-icon class="import-tip">
      <template #title>
        支持 .xls / .xlsx 格式，列顺序：要货门店编码、要货门店名称、货号、商品名称、数量
      </template>
    </el-alert>

    <el-upload
      ref="uploadRef"
      :auto-upload="false"
      :limit="1"
      accept=".xls,.xlsx"
      :on-change="handleFileChange"
      :on-remove="handleFileRemove"
      drag
    >
      <el-icon class="upload-icon"><Upload /></el-icon>
      <div class="upload-text">将文件拖到此处，或<em>点击上传</em></div>
      <template #tip>
        <div class="upload-hint">仅支持 .xls、.xlsx 格式文件</div>
      </template>
    </el-upload>

    <!-- 导入结果：成功展示汇总编号，失败展示逐行错误 -->
    <div v-if="importResult" class="import-result">
      <el-divider />
      <el-result
        v-if="importResult.success"
        icon="success"
        :title="`导入成功！共导入 ${importResult.importedRows} 条明细`"
      >
        <template #sub-title>汇总编号：{{ importResult.aggregateNo }}</template>
      </el-result>
      <template v-else>
        <el-alert
          :title="`导入失败，发现 ${importResult.errors?.length || 0} 处错误`"
          type="error"
          show-icon
          :closable="false"
          class="import-tip"
        />
        <el-table :data="importResult.errors" border size="small" max-height="300">
          <el-table-column prop="rowNum" label="行号" width="70" align="center" />
          <el-table-column prop="storeCode" label="门店编码" width="100" />
          <el-table-column prop="productCode" label="商品编码" width="100" />
          <el-table-column prop="message" label="错误信息" min-width="200" />
        </el-table>
      </template>
    </div>

    <template #footer>
      <el-button @click="$emit('update:visible', false)">取消</el-button>
      <el-button type="primary" :loading="importLoading" :disabled="!importFile" @click="handleSubmit">
        开始导入
      </el-button>
    </template>
  </BaseDialog>
</template>

<script setup lang="ts">
import { ref } from 'vue'
import { ElMessage } from 'element-plus'
import { Upload } from '@element-plus/icons-vue'
import type { UploadInstance, UploadFile, UploadFiles } from 'element-plus'
import BaseDialog from '@/components/BaseDialog.vue'
import { purchaseRequestApi } from '@/api'
import type { ImportResult } from '../types'

defineProps<{ visible: boolean }>()
const emit = defineEmits<{
  'update:visible': [value: boolean]
  /** 导入成功，父页面刷新列表 */
  success: []
}>()

const uploadRef = ref<UploadInstance>()
const importFile = ref<File | null>(null)
const importLoading = ref(false)
const importResult = ref<ImportResult | null>(null)

/** 打开弹窗时清空上一次的上传与结果状态 */
const resetState = () => {
  importFile.value = null
  importLoading.value = false
  importResult.value = null
  uploadRef.value?.clearFiles()
}

const handleFileChange = (file: UploadFile, _files: UploadFiles) => {
  importFile.value = file.raw ?? null
}

const handleFileRemove = () => {
  importFile.value = null
}

/** 提交上传；失败时保留错误明细供用户核对，成功后通知父页面刷新 */
const handleSubmit = async () => {
  if (!importFile.value) return ElMessage.warning('请先选择文件')
  importLoading.value = true
  importResult.value = null
  try {
    const res = (await purchaseRequestApi.importAggregate(importFile.value)) as unknown as ImportResult
    importResult.value = res
    if (res?.success) {
      ElMessage.success(`导入成功！共导入 ${res.importedRows} 条明细`)
      emit('success')
    } else {
      ElMessage.error(`导入失败，发现 ${res?.errors?.length || 0} 处错误，请查看详情`)
    }
  } catch (error) {
    // 错误提示由 request 拦截器统一弹出，页面不再重复 toast
  } finally {
    importLoading.value = false
  }
}
</script>

<style scoped lang="scss">
.import-tip {
  margin-bottom: 16px;
}
.upload-icon {
  font-size: 48px;
  color: #8a94a6;
}
.upload-text {
  margin-top: 8px;
}
.upload-hint {
  color: #8a94a6;
  font-size: 12px;
  margin-top: 4px;
}
.import-result {
  margin-top: 4px;
}
</style>
