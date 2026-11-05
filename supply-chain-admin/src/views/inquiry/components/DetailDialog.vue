<template>
  <!-- 询价单详情：基本信息 + 商品明细两个页签，支持关闭询价 -->
  <BaseDialog
    :model-value="visible"
    @update:model-value="$emit('update:visible', $event)"
    title="询价单详情"
    width="900px"
    :show-confirm="false"
  >
    <div v-if="inquiry">
      <el-tabs v-model="activeTab">
        <el-tab-pane label="基本信息" name="basic">
          <el-descriptions :column="2" border size="small">
            <el-descriptions-item label="询价单号">{{ inquiry.inquiryNo }}</el-descriptions-item>
            <el-descriptions-item label="询价方式">
              {{ getDictLabel('inquiry_mode', inquiry.inquiryMode) || '-' }}
            </el-descriptions-item>
            <el-descriptions-item label="报价截止时间">{{ formatDateTimeMinute(inquiry.deadline) || '-' }}</el-descriptions-item>
            <el-descriptions-item label="有效期（天）">{{ inquiry.validDays ?? '-' }}</el-descriptions-item>
            <el-descriptions-item label="询价状态">
              <el-tag :type="statusTagType(inquiry.status)" size="small">
                {{ getDictLabel('inquiry_status', inquiry.status) }}
              </el-tag>
            </el-descriptions-item>
            <el-descriptions-item label="创建时间">{{ formatDateTimeMinute(inquiry.createTime) || '-' }}</el-descriptions-item>
            <el-descriptions-item label="供货要求" :span="2">{{ inquiry.supplyRequirement || '-' }}</el-descriptions-item>
            <el-descriptions-item label="备注" :span="2">{{ inquiry.remark || '-' }}</el-descriptions-item>
          </el-descriptions>
        </el-tab-pane>

        <el-tab-pane label="商品明细" name="products">
          <el-table :data="inquiry.items" border size="small" max-height="400">
            <el-table-column type="index" label="序号" width="60" align="center" />
            <el-table-column prop="productName" label="商品名称" min-width="150" />
            <el-table-column prop="productCode" label="商品编码" width="120" />
            <el-table-column prop="specification" label="规格" width="120" />
            <el-table-column label="单位" width="80" align="center">
              <template #default="{ row }">{{ getDictLabel('product_unit', row.unit) }}</template>
            </el-table-column>
            <el-table-column prop="quantity" label="需求数量" width="100" align="right" />
            <template #empty>
              <el-empty :image-size="80" description="暂无商品明细" />
            </template>
          </el-table>
        </el-tab-pane>
      </el-tabs>
    </div>
    <template #footer>
      <div class="dialog-footer">
        <el-button v-if="canClose" v-permission="'inquiry:award'" type="danger" @click="handleClose">关闭询价</el-button>
        <el-button @click="$emit('update:visible', false)">关闭</el-button>
      </div>
    </template>
  </BaseDialog>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import BaseDialog from '@/components/BaseDialog.vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { inquiryApi } from '@/api'
import { useDict } from '@/utils/dict'
import { formatDateTimeMinute } from '@/utils/date'
import type { InquiryItem } from '../types'

const { getDictLabel } = useDict()

const props = defineProps<{ visible: boolean; inquiry: InquiryItem | null }>()
const emit = defineEmits<{
  'update:visible': [value: boolean]
  /** 询价单已被关闭，父页面刷新列表 */
  closed: []
}>()

const activeTab = ref('basic')

/** 仅进行中的询价单（待报价/已报价/评标中）允许手动关闭 */
const canClose = computed(() => ['0', '1', '2'].includes(String(props.inquiry?.status ?? '')))

/** 询价状态对应的标签色，与列表页保持一致 */
const statusTagType = (status?: string) => {
  const map: Record<string, 'primary' | 'success' | 'warning' | 'info' | 'danger'> = {
    '0': 'warning',
    '1': 'primary',
    '2': 'info',
    '3': 'success',
    '4': 'danger',
    '5': 'danger'
  }
  return map[status || ''] || 'info'
}

/** 确认后关闭询价单，成功后关闭弹窗并通知父页面刷新 */
const handleClose = async () => {
  if (!props.inquiry) return
  try {
    await ElMessageBox.confirm('确认关闭此询价单？关闭后将无法再接收报价', '关闭确认', { type: 'warning' })
  } catch {
    return
  }
  try {
    await inquiryApi.close(props.inquiry.id)
    ElMessage.success('询价单已关闭')
    emit('closed')
    emit('update:visible', false)
  } catch {
    // 错误提示由 request 拦截器统一弹出，页面不再重复 toast
  }
}

watch(
  () => props.visible,
  (val) => {
    if (val) activeTab.value = 'basic'
  }
)
</script>

<style scoped>
.dialog-footer {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
}
</style>
