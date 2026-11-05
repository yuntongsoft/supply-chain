<template>
  <BaseDialog
    :model-value="visible"
    @update:model-value="$emit('update:visible', $event)"
    title="异常详情"
    width="900px"
  >
    <div v-if="abnormal" class="abnormal-detail">
      <!-- 基本信息 -->
      <el-descriptions :column="2" border>
        <el-descriptions-item label="采购单号">{{ abnormal.orderNo }}</el-descriptions-item>
        <el-descriptions-item label="供应商">{{ abnormal.supplierName }}</el-descriptions-item>
        <el-descriptions-item label="异常类型">
          <el-tag :type="getAbnormalTypeTag(abnormal.abnormalType)">
            {{getDictLabel("abnormal_type",abnormal.abnormalType) }}
          </el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="处理状态">
          <el-tag :type="getStatusTag(abnormal.abnormalStatus)">
            {{ getDictLabel("abnormal_status",abnormal.abnormalStatus)}}
          </el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="提交人">{{ abnormal.operatorName }}</el-descriptions-item>
        <el-descriptions-item label="创建时间">{{ abnormal.createTime }}</el-descriptions-item>
      </el-descriptions>

      <!-- 异常描述 -->
      <el-divider content-position="left">异常描述</el-divider>
      <div class="description-box">
        {{ abnormal.description || '无' }}
      </div>

      <!-- 证据图片 -->
      <el-divider content-position="left" v-if="evidenceImageUrls.length > 0">证据图片</el-divider>
      <div v-if="evidenceImageUrls.length > 0" class="evidence-images">
        <el-image
          v-for="(img, index) in evidenceImageUrls"
          :key="index"
          :src="img"
          :preview-src-list="evidenceImageUrls"
          fit="cover"
          style="width: 100px; height: 100px; margin-right: 10px"
        />
      </div>

      <!-- 供应商回复 -->
      <el-divider content-position="left" v-if="abnormal.supplierResponse">供应商回复</el-divider>
      <div v-if="abnormal.supplierResponse" class="response-box">
        <div class="response-content">{{ abnormal.supplierResponse }}</div>
        <div class="response-time">回复时间：{{ abnormal.supplierResponseTime }}</div>
      </div>

      <!-- 管理员处理信息 -->
      <el-divider content-position="left" v-if="abnormal.adminRemark">管理员处理</el-divider>
      <el-descriptions v-if="abnormal.adminRemark" :column="2" border>
        <el-descriptions-item label="处理方式">
          {{ abnormal.resolveMethod || '-' }}
        </el-descriptions-item>
        <el-descriptions-item label="处理时间">{{ abnormal.adminHandleTime }}</el-descriptions-item>
        <el-descriptions-item label="退款金额" v-if="abnormal.refundAmount">
          ¥{{ abnormal.refundAmount }}
        </el-descriptions-item>
        <el-descriptions-item label="赔偿金额" v-if="abnormal.compensationAmount">
          ¥{{ abnormal.compensationAmount }}
        </el-descriptions-item>
        <el-descriptions-item label="管理员备注" :span="2">
          {{ abnormal.adminRemark }}
        </el-descriptions-item>
      </el-descriptions>

      <!-- 升级记录 -->
      <el-divider content-position="left" v-if="abnormal.escalationCount > 0">升级记录</el-divider>
      <div v-if="abnormal.escalationCount > 0" class="escalation-info">
        <el-alert type="warning" :closable="false">
          已升级 {{ abnormal.escalationCount }} 次，最后升级时间：{{ abnormal.lastEscalationTime }}
        </el-alert>
      </div>
    </div>

    <template #footer>
      <el-button @click="$emit('update:visible', false)">关闭</el-button>
      <el-button
        v-if="abnormal && abnormal.abnormalStatus === '0'"
        v-permission="'purchaseOrder:abnormal:handle'"
        type="success"
        @click="$emit('respond', abnormal)"
      >
        响应异常
      </el-button>
      <el-button
        v-if="abnormal && (abnormal.abnormalStatus === '0' || abnormal.abnormalStatus === '1')"
        v-permission="'purchaseOrder:abnormal:handle'"
        type="primary"
        @click="$emit('process', abnormal)"
      >
        处理异常
      </el-button>
      <el-button
        v-if="abnormal && ['0', '1', '4'].includes(String(abnormal.abnormalStatus))"
        v-permission="'purchaseOrder:abnormal:handle'"
        type="warning"
        @click="handleClose"
      >
        关闭工单
      </el-button>
    </template>
  </BaseDialog>
</template>

<script setup lang="ts">
/**
 * 履约异常详情弹窗：展示异常基本信息、证据图片、供应商回复与管理员处理记录。
 * 数据来源：abnormalApi.getById / fileApi.getFilePreviewUrl。
 */
import { ref, watch } from 'vue'
import BaseDialog from '@/components/BaseDialog.vue'
import { abnormalApi, fileApi } from '@/api'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useDict } from '@/utils/dict'

const { getDictLabel } = useDict()

type TagType = 'success' | 'warning' | 'info' | 'danger' | 'primary'

/** 履约异常记录（详情接口返回） */
interface AbnormalRecord {
  id?: number
  orderNo?: string
  supplierName?: string
  abnormalType?: string
  abnormalStatus?: string
  operatorName?: string
  createTime?: string
  description?: string
  /** JSON 字符串：证据图片文件 ID 数组 */
  evidenceImages?: string
  supplierResponse?: string
  supplierResponseTime?: string
  adminRemark?: string
  adminHandleTime?: string
  resolveMethod?: string
  refundAmount?: number
  compensationAmount?: number
  escalationCount?: number
  lastEscalationTime?: string
}

const props = defineProps<{
  visible: boolean
  abnormalId: number
}>()

const emit = defineEmits<{
  'update:visible': [value: boolean]
  'respond': [abnormal: AbnormalRecord]
  'process': [abnormal: AbnormalRecord]
  'closed': []
}>()

const abnormal = ref<AbnormalRecord | null>(null)
const evidenceImageUrls = ref<string[]>([])

/** 拉取异常详情并解析证据图片预览地址 */
const fetchDetail = async () => {
  if (!props.abnormalId) return

  try {
    const res = (await abnormalApi.getById(props.abnormalId)) as AbnormalRecord | null
    // 响应拦截器已解包，res 直接是数据对象
    if (res) {
      abnormal.value = res
      await parseEvidenceImages()
    }
  } catch {
    // 错误提示由 request 拦截器统一弹出，页面不再重复 toast
  }
}

/** 解析 evidenceImages 中的文件 ID 列表，批量换取图片预览地址 */
const parseEvidenceImages = async () => {
  evidenceImageUrls.value = []
  if (!abnormal.value?.evidenceImages) return

  try {
    const imageIds: unknown = JSON.parse(abnormal.value.evidenceImages)
    if (!Array.isArray(imageIds)) return

    // 批量获取图片预览地址，单张失败返回空串
    const urls = await Promise.all(
      (imageIds as number[]).map(async (id) => {
        try {
          // 响应拦截器已解包 AjaxJson，这里拿到的就是签名后的 URL 字符串
          const res = await fileApi.getFilePreviewUrl(id)
          return (res as unknown as string) || ''
        } catch {
          return ''
        }
      })
    )
    evidenceImageUrls.value = urls.filter((url) => url)
  } catch {
    // JSON 解析失败视为无证据图片
  }
}

/** 异常类型 → 标签色 */
const ABNORMAL_TYPE_TAGS: Record<string, TagType> = {
  'QUALITY_ISSUE': 'danger',
  'QUANTITY_SHORTAGE': 'warning',
  'WRONG_PRODUCT': 'warning',
  'DELAY_DELIVERY': 'info',
  'OVERDUE_PICKING': 'danger',
  'OVERDUE_SHIPPING': 'danger',
  'PRICE_DISPUTE': 'warning',
  'OTHER': 'info'
}

const getAbnormalTypeTag = (type?: string): TagType => ABNORMAL_TYPE_TAGS[type || ''] || 'info'

/** 处理状态 → 标签色：0 待处理 / 1 处理中 / 2 已处理 / 3 已关闭 / 4 已升级 */
const ABNORMAL_STATUS_TAGS: Record<string, TagType> = {
  '0': 'warning',
  '1': 'info',
  '2': 'success',
  '3': 'info',
  '4': 'danger'
}

const getStatusTag = (status?: string | number): TagType =>
  status !== undefined ? ABNORMAL_STATUS_TAGS[String(status)] || 'info' : 'info'

/** 关闭工单：记录关闭原因并通知父页面刷新列表 */
const handleClose = async () => {
  if (!abnormal.value?.id) return

  try {
    const { value } = await ElMessageBox.prompt('请填写关闭原因（选填）', '关闭异常工单', {
      confirmButtonText: '确认关闭',
      cancelButtonText: '取消',
      inputPlaceholder: '例如：门店已与供应商私下协商解决'
    })
    await abnormalApi.close(abnormal.value.id, value || undefined)
    ElMessage.success('异常工单已关闭')
    emit('closed')
    emit('update:visible', false)
  } catch {
    // 用户取消或接口报错：接口错误已由拦截器提示
  }
}

watch(() => props.visible, (newVal) => {
  if (newVal) {
    fetchDetail()
  } else {
    abnormal.value = null
    evidenceImageUrls.value = []
  }
})
</script>

<style scoped lang="scss">
.abnormal-detail {
  max-height: 600px;
  overflow-y: auto;
}

.description-box,
.response-box {
  padding: 12px;
  background-color: #f4f5f7;
  border-radius: 4px;
  line-height: 1.6;
}

.response-box {
  .response-content {
    margin-bottom: 8px;
  }
  
  .response-time {
    font-size: 12px;
    color: #8a94a6;
  }
}

.evidence-images {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
}

.escalation-info {
  margin-top: 10px;
}
</style>
