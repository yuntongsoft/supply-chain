<template>
  <!--
    要货单详情弹窗：单据摘要 + 商品明细 + 审核日志。
    审核日志单独接口拉取，空日志展示带图标的空态而非空白表格。
  -->
  <el-dialog
    :model-value="visible"
    title="要货单详情"
    width="760px"
    destroy-on-close
    @update:model-value="emit('update:visible', $event)"
    @open="loadDetail"
  >
    <el-descriptions :column="2" border class="summary-block">
      <el-descriptions-item label="要货单号">{{ detail?.requestNo || '-' }}</el-descriptions-item>
      <el-descriptions-item label="门店名称">{{ detail?.storeName || '-' }}</el-descriptions-item>
      <el-descriptions-item label="期望到货">{{ formatDateTimeMinute(detail?.expectedArrivalTime) || '-' }}</el-descriptions-item>
      <el-descriptions-item label="紧急程度">
        <el-tag :type="urgencyTagType(detail?.urgentLevel)" size="small">
          {{ getDictLabel('urgency_level', detail?.urgentLevel || '') }}
        </el-tag>
      </el-descriptions-item>
      <el-descriptions-item label="单据状态">
        <el-tag :type="statusTagType(detail?.status)" size="small">
          {{ getDictLabel('audit_status', detail?.status || '') }}
        </el-tag>
      </el-descriptions-item>
      <el-descriptions-item label="提交时间">{{ formatDateTimeMinute(detail?.createTime) || '-' }}</el-descriptions-item>
      <el-descriptions-item label="备注说明" :span="2">{{ detail?.remark || '-' }}</el-descriptions-item>
    </el-descriptions>

    <div class="section-title">要货明细</div>
    <RequestItemsTable :items="detail?.items" quantity-label="要货数量" />

    <div class="section-title">审核日志</div>
    <el-table :data="reviewLogs" border size="small" v-loading="logLoading">
      <el-table-column prop="reviewerName" label="审核人" width="100" align="center" />
      <el-table-column label="审核结果" width="100" align="center">
        <template #default="{ row }">
          <el-tag :type="isApproved(row.reviewResult) ? 'success' : 'danger'" size="small">
            {{ isApproved(row.reviewResult) ? '通过' : '驳回' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="审核意见" min-width="200" show-overflow-tooltip>
        <template #default="{ row }">{{ row.rejectReason || row.remark || '-' }}</template>
      </el-table-column>
      <el-table-column label="审核时间" width="160" align="center">
        <template #default="{ row }">{{ formatDateTimeMinute(row.createTime) || '-' }}</template>
      </el-table-column>
      <template #empty>
        <el-empty :image-size="64" description="暂无审核记录" />
      </template>
    </el-table>

    <template #footer>
      <el-button @click="emit('update:visible', false)">关闭</el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { ref } from 'vue'
import { purchaseRequestApi } from '@/api'
import { useDict } from '@/utils/dict'
import { formatDateTimeMinute } from '@/utils/date'
import RequestItemsTable from './RequestItemsTable.vue'
import type { PurchaseRequest, ReviewLog } from '../types'

const props = defineProps<{
  visible: boolean
  requestId?: number | null
}>()

const emit = defineEmits<{
  'update:visible': [value: boolean]
}>()

const { getDictLabel } = useDict()

type TagType = 'success' | 'warning' | 'info' | 'danger' | 'primary'

const detail = ref<PurchaseRequest | null>(null)
const reviewLogs = ref<ReviewLog[]>([])
const logLoading = ref(false)

/** 后端审核结果兼容 0/1 数字与字符串两种历史格式 */
const isApproved = (result: number | string) => result === 0 || result === '0' || result === 'pass'

/** 紧急程度对应的标签色，与字典值同步维护 */
const URGENCY_TAGS: Record<string, TagType> = {
  LOW: 'info',
  NORMAL: 'success',
  HIGH: 'warning',
  URGENT: 'danger'
}

const urgencyTagType = (level?: string): TagType => URGENCY_TAGS[(level || '').toUpperCase()] || 'info'

/** 单据状态对应的标签色：0 待审核 / 1 通过 / 2 驳回 */
const STATUS_TAGS: Record<string, TagType> = {
  '0': 'warning',
  '1': 'success',
  '2': 'danger'
}

const statusTagType = (status?: string): TagType => STATUS_TAGS[status || ''] || 'warning'

/** 详情与日志并行拉取，减少弹窗打开等待 */
const loadDetail = async () => {
  detail.value = null
  reviewLogs.value = []
  if (!props.requestId) return
  logLoading.value = true
  try {
    const [detailRes, logRes] = await Promise.all([
      purchaseRequestApi.getDetail(props.requestId),
      purchaseRequestApi.getReviewLog({ requestId: props.requestId })
    ])
    detail.value = detailRes as unknown as PurchaseRequest
    reviewLogs.value = (logRes as unknown as ReviewLog[]) || []
  } catch {
    reviewLogs.value = []
  } finally {
    logLoading.value = false
  }
}
</script>

<style scoped>
.summary-block {
  margin-bottom: 16px;
}

.section-title {
  font-size: 13px;
  font-weight: 600;
  color: #1b2233;
  margin: 16px 0 8px;
}

.section-title:first-of-type {
  margin-top: 0;
}
</style>
