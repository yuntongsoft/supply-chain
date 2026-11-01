<template>
  <!--
    审核要货单弹窗：展示单据摘要与商品明细，底部选择通过/驳回。
    驳回时必须填写原因；提交成功后由父页面刷新列表。
  -->
  <el-dialog
    :model-value="visible"
    title="审核要货单"
    width="800px"
    destroy-on-close
    @update:model-value="emit('update:visible', $event)"
    @open="loadDetail"
  >
    <el-descriptions :column="2" border class="summary-block">
      <el-descriptions-item label="要货单号">{{ detail?.requestNo || '-' }}</el-descriptions-item>
      <el-descriptions-item label="门店名称">{{ detail?.storeName || '-' }}</el-descriptions-item>
      <el-descriptions-item label="期望到货时间">{{ formatDateTimeMinute(detail?.expectedArrivalTime) || '-' }}</el-descriptions-item>
      <el-descriptions-item label="紧急程度">
        <el-tag :type="urgencyTagType(detail?.urgentLevel)" size="small" effect="plain">
          {{ getDictLabel('urgency_level', detail?.urgentLevel || '') }}
        </el-tag>
      </el-descriptions-item>
      <el-descriptions-item label="备注" :span="2">{{ detail?.remark || '-' }}</el-descriptions-item>
    </el-descriptions>

    <RequestItemsTable :items="detail?.items" class="items-block" />

    <el-radio-group v-model="reviewResult" class="result-block">
      <el-radio value="pass">通过</el-radio>
      <el-radio value="reject">驳回</el-radio>
    </el-radio-group>
    <el-input
      v-if="reviewResult === 'reject'"
      v-model="rejectReason"
      type="textarea"
      :rows="3"
      placeholder="请输入驳回原因（必填）"
    />

    <template #footer>
      <el-button @click="emit('update:visible', false)">取消</el-button>
      <el-button type="primary" :loading="submitting" @click="confirmReview">
        {{ reviewResult === 'pass' ? '确认通过' : '确认驳回' }}
      </el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { ref } from 'vue'
import { ElMessage } from 'element-plus'
import { purchaseRequestApi } from '@/api'
import { useDict } from '@/utils/dict'
import { formatDateTimeMinute } from '@/utils/date'
import RequestItemsTable from './RequestItemsTable.vue'
import type { PurchaseRequest } from '../types'

const props = defineProps<{
  visible: boolean
  /** 待审核单 id；打开弹窗时拉取最新详情（列表行可能不含明细） */
  requestId?: number | null
}>()

const emit = defineEmits<{
  'update:visible': [value: boolean]
  /** 审核提交成功，父页面监听后刷新列表 */
  reviewed: []
}>()

const { getDictLabel } = useDict()

type TagType = 'success' | 'warning' | 'info' | 'danger' | 'primary'

const detail = ref<PurchaseRequest | null>(null)
const reviewResult = ref<'pass' | 'reject'>('pass')
const rejectReason = ref('')
const submitting = ref(false)

/** 紧急程度对应的标签色，与字典值同步维护 */
const URGENCY_TAGS: Record<string, TagType> = {
  LOW: 'info',
  NORMAL: 'success',
  HIGH: 'warning',
  URGENT: 'danger'
}

const urgencyTagType = (level?: string): TagType => URGENCY_TAGS[(level || '').toUpperCase()] || 'info'

/** 打开弹窗时重置表单并拉取单据详情 */
const loadDetail = async () => {
  reviewResult.value = 'pass'
  rejectReason.value = ''
  detail.value = null
  if (!props.requestId) return
  try {
    const res = (await purchaseRequestApi.getDetail(props.requestId)) as unknown as PurchaseRequest
    detail.value = res
  } catch {
    // 错误提示由 request 拦截器统一弹出，页面不再重复 toast
  }
}

const confirmReview = async () => {
  if (!detail.value?.id) return
  if (reviewResult.value === 'reject' && !rejectReason.value.trim()) {
    return ElMessage.warning('请输入驳回原因')
  }
  submitting.value = true
  try {
    await purchaseRequestApi.review({
      id: detail.value.id,
      approved: reviewResult.value === 'pass',
      remark: reviewResult.value === 'reject' ? rejectReason.value : ''
    })
    ElMessage.success(reviewResult.value === 'pass' ? '审核已通过' : '已驳回申请')
    emit('reviewed')
    emit('update:visible', false)
  } catch (error: unknown) {
    // 错误提示由 request 拦截器统一弹出，页面不再重复 toast
  } finally {
    submitting.value = false
  }
}
</script>

<style scoped>
.summary-block {
  margin-bottom: 16px;
}

.items-block {
  margin-bottom: 16px;
}

.result-block {
  margin-bottom: 12px;
}
</style>
