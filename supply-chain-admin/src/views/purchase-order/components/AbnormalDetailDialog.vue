<template>
  <BaseDialog
    :visible="visible"
    @update:visible="$emit('update:visible', $event)"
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
          {{ getDictLabel("handle_method",abnormal.abnormalStatus)}}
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
        type="success"
        @click="$emit('respond', abnormal)"
      >
        响应异常
      </el-button>
      <el-button
        v-if="abnormal && (abnormal.abnormalStatus === '0' || abnormal.abnormalStatus === '1')"
        type="primary"
        @click="$emit('process', abnormal)"
      >
        处理异常
      </el-button>
    </template>
  </BaseDialog>
</template>

<script setup lang="ts">
import { ref, watch } from 'vue'
import BaseDialog from '@/components/BaseDialog.vue'
import { abnormalApi, fileApi } from '@/api'
import { ElMessage } from 'element-plus'
import { useDict } from '@/utils/dict'

const { getDictLabel } = useDict()
const props = defineProps<{
  visible: boolean
  abnormalId: number
}>()

const emit = defineEmits<{
  'update:visible': [value: boolean]
  'respond': [abnormal: any]
  'process': [abnormal: any]
}>()

const abnormal = ref<any>(null)
const evidenceImageUrls = ref<string[]>([]) // ⭐ 存储处理后的图片URL

// 获取异常详情
const fetchDetail = async () => {
  if (!props.abnormalId) return
  
  try {
    const res = await abnormalApi.getById(props.abnormalId)
    // 响应拦截器已解包，res 直接是数据对象
    if (res) {
      abnormal.value = res
      // ⭐ 解析证据图片并获取预览地址
      await parseEvidenceImages()
    }
  } catch (error) {
    console.error('获取异常详情失败:', error)
    ElMessage.error('获取异常详情失败')
  }
}

// ⭐ 解析证据图片并获取预览地址
const parseEvidenceImages = async () => {
  evidenceImageUrls.value = []
  if (!abnormal.value?.evidenceImages) return
  
  try {
    const imageIds = JSON.parse(abnormal.value.evidenceImages)
    if (!Array.isArray(imageIds)) return
    
    // 批量获取图片预览地址
    const urls = await Promise.all(
      imageIds.map(async (id: number) => {
        try {
          const res = await fileApi.getFilePreviewUrl(id)
          return res.data || ''
        } catch (err) {
          console.error('获取图片预览地址失败:', err)
          return ''
        }
      })
    )
    evidenceImageUrls.value = urls.filter(url => url) // 过滤掉失败的
  } catch (err) {
    console.error('解析图片失败:', err)
  }
}

// 获取异常类型标签颜色
const getAbnormalTypeTag = (type: string) => {
  const map: Record<string, string> = {
    'QUALITY_ISSUE': 'danger',
    'QUANTITY_SHORTAGE': 'warning',
    'WRONG_PRODUCT': 'warning',
    'DELAY_DELIVERY': 'info',
    'OVERDUE_PICKING': 'danger',
    'OVERDUE_SHIPPING': 'danger',
    'PRICE_DISPUTE': 'warning',
    'OTHER': 'info'
  }
  return map[type] || 'info'
}

// 获取状态标签颜色
const getStatusTag = (status: number) => {
  const map: Record<number, string> = {
    0: 'warning',
    1: 'info',
    2: 'success',
    3: '',
    4: 'danger'
  }
  return map[status] || 'info'
}

watch(() => props.visible, (newVal) => {
  if (newVal) {
    fetchDetail()
  } else {
    abnormal.value = null
    evidenceImageUrls.value = [] // ⭐ 清空图片URL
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
  background-color: #f5f7fa;
  border-radius: 4px;
  line-height: 1.6;
}

.response-box {
  .response-content {
    margin-bottom: 8px;
  }
  
  .response-time {
    font-size: 12px;
    color: #909399;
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
