<template>
  <BaseDialog 
    :model-value="visible" 
    @update:model-value="$emit('update:visible', $event)" 
    title="采购单详情" 
    width="900px"
  >
    <div v-if="orderDetail" class="order-detail">
      <el-descriptions :column="2" border size="small">
        <el-descriptions-item label="采购单号" :span="2">
          <span class="order-no">{{ orderDetail.orderNo }}</span>
        </el-descriptions-item>
        <el-descriptions-item label="供应商">
          {{ orderDetail.supplierName }}
        </el-descriptions-item>
        <el-descriptions-item label="状态">
          <el-tag :type="getStatusTag(orderDetail.status)" size="small">{{ getDictLabel('purchase_order_status', orderDetail.status || '') }}</el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="配送模式">
          <el-tag v-if="orderDetail.deliveryMode === 1" :icon="OfficeBuilding" type="primary" size="small">集采集配</el-tag>
          <el-tag v-else :icon="Van" type="warning" size="small">直配</el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="总金额">
          <span class="amount">¥{{ orderDetail.totalAmount?.toLocaleString(undefined, { minimumFractionDigits: 2 }) || '0.00' }}</span>
        </el-descriptions-item>
        <el-descriptions-item label="创建时间">
          {{ orderDetail.createTime }}
        </el-descriptions-item>
      </el-descriptions>

      <!-- 制单人与审核结论只有人工新建的单据才有，定标自动生成的单不摊这一排空值 -->
      <el-descriptions
        v-if="showAuditInfo"
        :column="2"
        border
        size="small"
        class="audit-block"
      >
        <el-descriptions-item label="制单人">{{ orderDetail.operatorName || '-' }}</el-descriptions-item>
        <el-descriptions-item label="审核人">{{ orderDetail.auditName || '-' }}</el-descriptions-item>
        <el-descriptions-item label="审核时间">{{ orderDetail.auditTime || '-' }}</el-descriptions-item>
        <el-descriptions-item label="审核意见">{{ orderDetail.auditRemark || '-' }}</el-descriptions-item>
      </el-descriptions>

      <ApprovalRiskPanel doc-type="purchase_order" :doc-id="order?.id" />

      <el-divider content-position="left">商品明细</el-divider>
      <el-table :data="orderDetail.items" border stripe highlight-current-row size="small" v-loading="loading">
        <el-table-column type="index" label="序号" width="60" align="center" />
        <el-table-column v-if="orderDetail.deliveryMode !== 1" prop="storeName" label="门店" width="120" />
        <el-table-column v-else label="配送目标" width="120">
          <template #default>
            <el-tag :icon="OfficeBuilding" type="info" size="small">总部仓</el-tag>
          </template>
        </el-table-column>
        <!-- 配货状态与收货状态拆成两列，避免「未配货」被错读成「待收货」 -->
         <el-table-column prop="pickingStatus" label="配货状态" width="80" align="center">
          <template #default="{ row }">{{ getDictLabel('picking_status', row.pickingStatus) }}</template>
        </el-table-column>
         <el-table-column prop="receivingStatus" label="收货状态" width="80" align="center">
          <template #default="{ row }">
            {{ getReceivingStatusText(row) }}
          </template>
        </el-table-column>
        <el-table-column prop="productName" label="商品名称" min-width="150" />
        <el-table-column prop="productCode" label="商品编码" width="120" />
        <el-table-column prop="specification" label="规格" width="100" />
        <el-table-column prop="unit" label="单位" width="70" align="center">
          <template #default="{ row }">{{ getDictLabel('product_unit', row.unit) }}</template>
        </el-table-column>
        <el-table-column prop="quantity" label="数量" width="90" align="right" />
        <el-table-column prop="unitPrice" label="单价(元)" width="110" align="right">
          <template #default="{ row }">¥{{ row.unitPrice?.toLocaleString(undefined, { minimumFractionDigits: 2 }) || '0.00' }}</template>
        </el-table-column>
        <el-table-column prop="subtotal" label="小计(元)" width="120" align="right">
          <template #default="{ row }">¥{{ ((row.unitPrice || 0) * (row.quantity || 0)).toLocaleString(undefined, { minimumFractionDigits: 2 }) }}</template>
        </el-table-column>
      </el-table>

      <!-- 待审核/已驳回/已作废没有履约过程，铺进度条会把「一步没走」显示成「停在第一步」 -->
      <template v-if="auditTip">
        <el-divider content-position="left">审核结论</el-divider>
        <el-alert
          :type="auditTip.type"
          :title="auditTip.title"
          :description="auditTip.description"
          show-icon
          :closable="false"
        />
      </template>
      <template v-else>
        <el-divider content-position="left">履约进度</el-divider>
        <el-steps :active="currentStep" finish-status="success" align-center>
          <el-step title="创建采购单" :description="stepDescriptions[0]" />
          <el-step title="配货中" :description="stepDescriptions[1]" />
          <el-step title="已发货" :description="stepDescriptions[2]" />
          <el-step :title="orderDetail?.deliveryMode === 1 ? '总部收货' : '门店收货'" :description="stepDescriptions[3]" />
          <el-step title="已完结" :description="stepDescriptions[4]" />
        </el-steps>
      </template>
      
      <!-- 部分收货/部分异常状态提示 -->
      <div v-if="showPartialStatus" class="partial-status-tip">
        <el-alert 
          :type="partialStatusType" 
          :title="partialStatusTitle" 
          :description="partialStatusDesc"
          show-icon
          :closable="false"
          :center="true"
        />
      </div>
      
      <!-- 作废前已生成过履约记录，但单据已终止，再摊一遍门店收货信息会让人以为还在送 -->
      <div v-if="!auditTip && fulfillmentByStore && fulfillmentByStore.length > 0" class="progress-detail">
        <el-divider :content-position="orderDetail?.deliveryMode === 1 ? 'left' : 'left'">{{ orderDetail?.deliveryMode === 1 ? '总部收货信息' : '门店收货信息' }}</el-divider>
        <el-row :gutter="16">
          <el-col :span="12" v-for="(storeFulfillment, index) in fulfillmentByStore" :key="index">
            <div class="store-fulfillment-card">
              <div class="store-header">
                <el-icon><Shop /></el-icon>
                <span class="store-name">{{ orderDetail?.deliveryMode === 1 ? '总部仓' : storeFulfillment.storeName }}</span>
              </div>
              <div class="fulfillment-info">
                <div class="info-item">
                  <span class="label">配送方式:</span>
                  <span>{{ getDictLabel('delivery_mode', storeFulfillment.deliveryType || '') }}</span>
                </div>
                <div class="info-item" v-if="storeFulfillment.trackingNo">
                  <span class="label">物流单号：</span>
                  <span>{{ storeFulfillment.trackingNo }}</span>
                </div>
                <div class="info-item" v-if="storeFulfillment.courierCompany">
                  <span class="label">快递公司：</span>
                  <span>{{ storeFulfillment.courierCompany }}</span>
                </div>
                <div class="info-item" v-if="storeFulfillment.deliveryTime">
                  <span class="label">发货时间：</span>
                  <span>{{ storeFulfillment.deliveryTime }}</span>
                </div>
                <div class="info-item" v-if="storeFulfillment.stage !== undefined">
                  <span class="label">当前状态：</span>
                  <el-tag :type="getStageTag(storeFulfillment.stage)" size="small">
                    {{ getDictLabel('fulfillment_stage', String(storeFulfillment.stage)) }}
                  </el-tag>
                </div>
              </div>
            </div>
          </el-col>
        </el-row>
      </div>
    </div>
    <div v-else class="loading-container">
      <el-skeleton :rows="10" animated />
    </div>
  </BaseDialog>
</template>

<script setup lang="ts">
/**
 * 采购单详情弹窗：展示采购单头信息、商品明细、履约进度与各门店收货信息。
 * 数据来源：purchaseOrderApi.getDetail / getFulfillmentProgress。
 */
import { ref, watch, computed } from 'vue'
import { Shop, OfficeBuilding, Van } from '@element-plus/icons-vue'
import BaseDialog from '@/components/BaseDialog.vue'
import ApprovalRiskPanel from '@/components/ApprovalRiskPanel.vue'
import { purchaseOrderApi } from '@/api'
import { ElMessage } from 'element-plus'
import { useDict } from '@/utils/dict'
import { PURCHASE_ORDER_STATUS_TAGS, getStatusTagType, type StatusTagType } from '@/utils/status'

const { getDictLabel } = useDict()

/** 采购单商品明细行（详情接口返回，含门店维度的拣货/收货状态） */
interface OrderItemLine {
  id?: number
  storeId?: number
  storeName?: string
  pickingStatus?: string
  receivingStatus?: string
  productName?: string
  productCode?: string
  specification?: string
  unit?: string
  quantity?: number
  unitPrice?: number
}

/** 采购单详情（订单头 + 明细） */
interface OrderDetail {
  id?: number
  orderNo?: string
  supplierName?: string
  totalAmount?: number
  status?: string
  createTime?: string
  deliveryMode?: number
  operatorName?: string
  auditName?: string
  auditTime?: string
  auditRemark?: string
  items?: OrderItemLine[]
}

/** 门店履约记录（进度接口返回的单条记录） */
interface FulfillmentRecord {
  storeId?: number
  storeName?: string
  stage?: number
  trackingNo?: string
  courierCompany?: string
  deliveryTime?: string
  deliveryType?: string
}

/** 按门店聚合后的收货信息卡 */
interface StoreFulfillment {
  storeId?: number
  storeName: string
  stage?: number
  trackingNo?: string
  courierCompany?: string
  deliveryTime?: string
  deliveryType?: string
}

/** 列表行（父组件传入的最小字段集） */
interface OrderItem {
  id: number
  orderNo: string
  supplierName: string
  totalAmount: number
  status: string
  createTime: string
  deliveryMode?: number
}

const props = defineProps<{ visible: boolean; order: OrderItem | null }>()

/** 明细行收货状态：接口未返回时按订单状态推断，避免已完结的单据仍显示「待配货」 */
const NOT_FULFILLED = ['9', '10', '11']
const getReceivingStatusText = (row: OrderItemLine) => {
  if (row.receivingStatus) return getDictLabel('receiving_status', row.receivingStatus)
  // 待审核/已驳回/已作废根本没开始履约，兜底成「待配货」会让门店看着像已在配
  if (orderDetail.value?.status && NOT_FULFILLED.includes(orderDetail.value.status)) return '—'
  switch (orderDetail.value?.status) {
    case '5':
      return '已收货'
    case '7':
      return '部分收货'
    case '3':
    case '4':
      return '待收货'
    default:
      return '待配货'
  }
}

const loading = ref(false)
const orderDetail = ref<OrderDetail | null>(null)
const fulfillmentProgress = ref<FulfillmentRecord[]>([])

/** 履约状态 → 标签色（与采购单列表共用同一份映射） */
const getStatusTag = (status?: string) => getStatusTagType(PURCHASE_ORDER_STATUS_TAGS, status)

/** 只有人工新建的单带制单人与审核结论 */
const showAuditInfo = computed(() => {
  const detail = orderDetail.value
  if (!detail) return false
  return NOT_FULFILLED.includes(detail.status || '') || !!detail.operatorName || !!detail.auditName
})

type AlertType = 'info' | 'success' | 'warning' | 'error'

/**
 * 未生效与已终止单据的说明：把「下一步做什么」写在结论里，
 * 而不是让审核人对着一排空白的履约进度猜这张单为什么不往下走。
 */
const auditTip = computed<{ type: AlertType; title: string; description: string } | null>(() => {
  const detail = orderDetail.value
  if (!detail) return null
  switch (detail.status) {
    case '9':
      return {
        type: 'warning',
        title: '待审核，供应商还看不到这张单',
        description: '审核通过后系统才会生成履约记录并通知供应商配货发货。'
      }
    case '10':
      return {
        type: 'error',
        title: '审核未通过，单据没有进入履约',
        description: `${detail.auditRemark ? `驳回意见：${detail.auditRemark}；` : ''}占用的需求数量已退回要货汇总，可重新建单。`
      }
    case '11':
      return {
        type: 'info',
        title: '该单已作废，不再执行',
        description: '占用的需求数量已退回要货汇总，历史明细保留可查。'
      }
    default:
      return null
  }
})

/** 履约步骤索引：0 创建 / 1 配货中 / 2 已发货 / 3 收货中 / 4 已完结 */
const STEP_MAP: Record<string, number> = {
  '0': 0,
  '1': 0,
  '2': 1,
  '3': 2,
  '4': 3,
  '5': 4,
  '6': 3,
  '7': 3,
  '8': 3
}

const currentStep = computed(() => {
  if (!orderDetail.value) return 0
  return STEP_MAP[orderDetail.value.status || ''] || 0
})

const stepDescriptions = computed(() => {
  if (!orderDetail.value) return ['', '', '', '', '']

  const status = orderDetail.value.status
  const baseDescriptions = ['订单创建', '配货进行', '物流运输', '门店验收', '履约完成']

  switch (status) {
    case '7': // 部分收货
      baseDescriptions[3] = '部分门店已收货'
      baseDescriptions[4] = '等待其他门店收货'
      break
    case '8': // 部分异常
      baseDescriptions[3] = '部分门店异常'
      baseDescriptions[4] = '等待处理'
      break
    case '6': // 履约异常
      baseDescriptions[3] = '履约异常'
      baseDescriptions[4] = '待处理'
      break
  }

  return baseDescriptions
})

/** 履约阶段 → 标签色：0 待发货 / 1 运输中 / 2 已送达 */
const STAGE_TAGS: Record<number, StatusTagType> = {
  0: 'warning',
  1: 'info',
  2: 'success'
}

const getStageTag = (stage?: number): StatusTagType => (stage !== undefined ? STAGE_TAGS[stage] || 'info' : 'info')

// 部分状态提示相关计算属性
const showPartialStatus = computed(() => {
  if (!orderDetail.value) return false
  const status = orderDetail.value.status
  return status === '7' || status === '8'
})

const partialStatusType = computed(() => {
  if (!orderDetail.value) return 'info'
  return orderDetail.value.status === '8' ? 'warning' : 'primary'
})

const partialStatusTitle = computed(() => {
  if (!orderDetail.value) return ''
  const status = orderDetail.value.status
  return status === '7' ? '部分收货' : '部分异常'
})

const partialStatusDesc = computed(() => {
  if (!orderDetail.value) return ''
  const status = orderDetail.value.status
  const items = orderDetail.value.items || []
  
  if (status === '7') {
    // 部分收货：统计已收货和待收货的门店数量（按收货状态 receivingStatus 统计）
    const receivedStores = new Set(items.filter(i => i.receivingStatus === '1').map(i => i.storeId))
    const pendingStores = new Set(items.filter(i => i.receivingStatus !== '1' && i.receivingStatus !== '3').map(i => i.storeId))
    return `已有 ${receivedStores.size} 家门店完成收货，${pendingStores.size} 家门店待收货`
  } else if (status === '8') {
    // 部分异常：统计异常和正常的门店数量
    const abnormalStores = new Set(items.filter(i => i.receivingStatus === '3').map(i => i.storeId))
    const normalStores = new Set(items.filter(i => i.receivingStatus !== '3').map(i => i.storeId))
    return `${abnormalStores.size} 家门店存在异常，${normalStores.size} 家门店正常`
  }
  return ''
})

const fulfillmentByStore = computed<StoreFulfillment[]>(() => {
  if (!fulfillmentProgress.value || fulfillmentProgress.value.length === 0) return []

  const storeMap = new Map<number, StoreFulfillment>()

  fulfillmentProgress.value.forEach((item) => {
    if (item.storeId) {
      if (!storeMap.has(item.storeId)) {
        storeMap.set(item.storeId, {
          storeId: item.storeId,
          storeName: item.storeName || `门店${item.storeId}`,
          stage: item.stage,
          trackingNo: item.trackingNo,
          courierCompany: item.courierCompany,
          deliveryTime: item.deliveryTime,
          deliveryType: item.deliveryType
        })
      } else {
        const existing = storeMap.get(item.storeId)
        // 仅当两侧 stage 都是数字时比较，取最新阶段覆盖物流信息
        if (
          existing &&
          typeof item.stage === 'number' &&
          typeof existing.stage === 'number' &&
          item.stage > existing.stage
        ) {
          existing.stage = item.stage
          existing.trackingNo = item.trackingNo
          existing.courierCompany = item.courierCompany
          existing.deliveryTime = item.deliveryTime
          existing.deliveryType = item.deliveryType
        }
      }
    }
  })

  return Array.from(storeMap.values())
})

/** 拉取采购单详情与门店履约进度，弹窗打开时触发 */
const fetchOrderDetail = async () => {
  if (!props.order?.id) {
    return
  }

  loading.value = true
  try {
    const [detailRes, progressRes] = await Promise.all([
      purchaseOrderApi.getDetail(props.order.id),
      purchaseOrderApi.getFulfillmentProgress(props.order.id)
    ])

    orderDetail.value = (detailRes as OrderDetail) || null
    fulfillmentProgress.value = progressRes && Array.isArray(progressRes) ? (progressRes as FulfillmentRecord[]) : []
  } catch {
    // 错误提示由 request 拦截器统一弹出，页面不再重复 toast
  } finally {
    loading.value = false
  }
}

watch(() => props.visible, (newVal) => {
  if (newVal && props.order) {
    fetchOrderDetail()
  } else {
    orderDetail.value = null
    fulfillmentProgress.value = []
  }
})
</script>

<style scoped lang="scss">
.audit-block {
  margin-bottom: 16px;
}

.order-detail {
  .order-no {
    font-weight: 600;
    font-size: 16px;
    color: #006be6;
  }
  
  .amount {
    font-weight: 600;
    color: #006be6;
    font-size: 16px;
  }
  
  .progress-detail {
    margin-top: 20px;
    padding: 16px;
    background: #f9fafb;
    border-radius: 8px;
  }
  
  .partial-status-tip {
    margin-top: 16px;
    margin-bottom: 8px;
  }
  
  .store-fulfillment-card {
    background: white;
    border-radius: 8px;
    padding: 16px;
    margin-bottom: 16px;
    border: 1px solid #e5e7eb;
    transition: box-shadow 0.3s;
    
    &:hover {
      box-shadow: 0 4px 12px rgba(0, 0, 0, 0.1);
    }
    
    .store-header {
      display: flex;
      align-items: center;
      margin-bottom: 12px;
      padding-bottom: 8px;
      border-bottom: 1px solid #e5e7eb;
      
      .el-icon {
        font-size: 16px;
        color: #006be6;
        margin-right: 8px;
      }
      
      .store-name {
        font-weight: 600;
        font-size: 16px;
        color: #1b2233;
      }
    }
    
    .fulfillment-info {
      .info-item {
        display: flex;
        margin-bottom: 8px;
        font-size: 13px;
        
        .label {
          color: #8a94a6;
          min-width: 80px;
        }
        
        span:last-child {
          color: #5c6679;
          flex: 1;
        }
      }
    }
  }
}

.loading-container {
  padding: 20px;
}
</style>
