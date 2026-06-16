<template>
  <BaseDialog :visible="visible" @update:visible="$emit('update:visible', $event)" title="询价单详情" width="900px">
    <div v-if="inquiry">
      <el-tabs v-model="activeTab">
        <el-tab-pane label="基本信息" name="basic">
          <el-descriptions :column="2" border size="small">
            <el-descriptions-item label="询价单号">{{ inquiry.inquiryNo }}</el-descriptions-item>
            <el-descriptions-item label="询价方式">
              {{  getDictLabel('inquiry_mode', inquiry.inquiryMode) }}
            </el-descriptions-item>
            <el-descriptions-item label="报价截止时间">{{ formatDate(inquiry.deadline) }}</el-descriptions-item>
            <el-descriptions-item label="有效期（天）">{{ inquiry.validDays }}</el-descriptions-item>
            <el-descriptions-item label="询价状态">
              <el-tag :type="getStatusTag(inquiry.status)" size="small">{{  getDictLabel('inquiry_status', inquiry.status) }}</el-tag>
            </el-descriptions-item>
            <el-descriptions-item label="创建时间">{{ formatDate(inquiry.createTime) }}</el-descriptions-item>
            <el-descriptions-item label="供货要求" :span="2">{{ inquiry.supplyRequirement || '-' }}</el-descriptions-item>
            <el-descriptions-item label="备注" :span="2">{{ inquiry.remark || '-' }}</el-descriptions-item>
          </el-descriptions>
        </el-tab-pane>

        <el-tab-pane label="商品明细" name="products">
          <el-table :data="inquiry.items" border stripe size="small">
            <el-table-column type="index" label="序号" width="60" align="center" />
            <el-table-column prop="productName" label="商品名称" min-width="150" />
            <el-table-column prop="productCode" label="商品编码" width="120" />
            <el-table-column prop="specification" label="规格" width="120" />
            <el-table-column prop="unit" label="单位" width="60" align="center">
              <template #default="{ row }">
                <el-tag size="small">{{ getDictLabel('product_unit', row.unit) }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="quantity" label="需求数量" width="100" align="right" />
          </el-table>
        </el-tab-pane>
      </el-tabs>
    </div>
    <template #footer>
      <div class="dialog-footer">
        <el-button v-if="inquiry?.status !== 'closed'" type="danger" @click="handleClose">关闭询价</el-button>
        <el-button @click="$emit('update:visible', false)">关闭</el-button>
      </div>
    </template>
  </BaseDialog>
</template>

<script setup lang="ts">
import { ref, watch } from 'vue'
import BaseDialog from '@/components/BaseDialog.vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { inquiryApi } from '@/api'
import { useDict } from '@/utils/dict'

const { getDictLabel } = useDict()
interface InquiryOrder {
  id: number
  inquiryNo: string
  inquiryMode: string
  deadline: string
  validDays: number
  supplyRequirement: string
  remark: string
  status: string
  createTime: string
  items?: any[]
}

const props = defineProps<{ visible: boolean; inquiry: InquiryOrder | null }>()
const emit = defineEmits<{ 'update:visible': [value: boolean] }>()

const activeTab = ref('basic')

const formatDate = (dateStr: string) => {
  if (!dateStr) return '-'
  const date = new Date(dateStr)
  const year = date.getFullYear()
  const month = String(date.getMonth() + 1).padStart(2, '0')
  const day = String(date.getDate()).padStart(2, '0')
  const hours = String(date.getHours()).padStart(2, '0')
  const minutes = String(date.getMinutes()).padStart(2, '0')
  return `${year}-${month}-${day} ${hours}:${minutes}`
}

const getStatusLabel = (status?: string | number) => {
  const statusStr = String(status || '')
  const map: Record<string, string> = {
    '0': '报价中',
    '1': '部分报价',
    '2': '全部报价',
    '3': '已截止',
    '4': '已关闭'
  }
  return map[statusStr] || statusStr || '-'
}

const getStatusTag = (status?: string | number) => {
  const statusStr = String(status || '')
  const map: Record<string, string> = {
    '0': 'primary',
    '1': 'warning',
    '2': 'success',
    '3': 'info',
    '4': 'danger'
  }
  return map[statusStr] || 'info'
}

const handleClose = async () => {
  if (!props.inquiry) return
  try {
    await ElMessageBox.confirm('确认关闭此询价单？关闭后将无法再接收报价', '关闭确认', {
      type: 'warning'
    })
    await inquiryApi.close(props.inquiry.id)
    ElMessage.success('询价单已关闭')
    emit('update:visible', false)
  } catch (error: any) {
    if (error !== 'cancel') {
      ElMessage.error('关闭询价单失败')
    }
  }
}

watch(() => props.visible, (val) => {
  if (val) {
    activeTab.value = 'basic'
  }
})
</script>

<style scoped>
.dialog-footer {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
}
</style>