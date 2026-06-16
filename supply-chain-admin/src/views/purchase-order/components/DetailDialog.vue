<template>
  <BaseDialog 
    :visible="visible" 
    @update:visible="$emit('update:visible', $event)" 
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
          <el-tag :type="getStatusTag(orderDetail.status)" size="small">{{ getDictLabel('purchase_order_status', orderDetail.status)}}</el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="总金额">
          <span class="amount">¥{{ orderDetail.totalAmount?.toLocaleString(undefined, { minimumFractionDigits: 2 }) || '0.00' }}</span>
        </el-descriptions-item>
        <el-descriptions-item label="创建时间">
          {{ orderDetail.createTime }}
        </el-descriptions-item>
      </el-descriptions>

      <el-divider content-position="left">商品明细</el-divider>
      <el-table :data="orderDetail.items" border stripe highlight-current-row size="small" v-loading="loading">
        <el-table-column type="index" label="序号" width="60" align="center" />
        <el-table-column prop="storeName" label="门店" width="120" />
         <el-table-column prop="pickingStatus" label="采购状态" width="70" align="center">
          <template #default="{ row }">{{ getDictLabel('picking_status', row.pickingStatus) }}</template>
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

      <el-divider content-position="left">履约进度</el-divider>
      <el-steps :active="currentStep" finish-status="success" align-center>
        <el-step title="创建采购单" :description="stepDescriptions[0]" />
        <el-step title="配货中" :description="stepDescriptions[1]" />
        <el-step title="已发货" :description="stepDescriptions[2]" />
        <el-step title="门店收货" :description="stepDescriptions[3]" />
        <el-step title="已完结" :description="stepDescriptions[4]" />
      </el-steps>
      
      <!-- ⭐ 部分收货/部分异常状态提示 -->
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
      
      <div v-if="fulfillmentByStore && fulfillmentByStore.length > 0" class="progress-detail">
        <el-divider content-position="left">物流信息</el-divider>
        <el-row :gutter="16">
          <el-col :span="12" v-for="(storeFulfillment, index) in fulfillmentByStore" :key="index">
            <div class="store-fulfillment-card">
              <div class="store-header">
                <el-icon><Shop /></el-icon>
                <span class="store-name">{{ storeFulfillment.storeName }}</span>
              </div>
              <div class="fulfillment-info">
                <div class="info-item">
                  <span class="label">配送方式:</span>
                  <span>{{ getDictLabel('delivery_mode', storeFulfillment.deliveryType)}}</span>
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
                    {{ getDictLabel('fulfillment_stage', storeFulfillment.stage)}}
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
import { ref, watch, computed } from 'vue'
import { Shop } from '@element-plus/icons-vue'
import BaseDialog from '@/components/BaseDialog.vue'
import { purchaseOrderApi } from '@/api'
import { ElMessage } from 'element-plus'
import { useDict } from '@/utils/dict'

const { getDictLabel } = useDict()
interface OrderItem {
  id: number
  orderNo: string
  supplierName: string
  totalAmount: number
  status: string
  createTime: string
  items?: any[]
}

interface FulfillmentProgressItem {
  title: string
  description: string
  time: string
}

const props = defineProps<{ visible: boolean; order: OrderItem | null }>()

const loading = ref(false)
const orderDetail = ref<any>(null)
const fulfillmentProgress = ref<FulfillmentProgressItem[]>([])

const getStatusTag = (status?: string) => {
  const map: Record<string, string> = {
    '0': 'primary',
    '1': 'warning',
    '2': 'info',
    '3': 'info',
    '4': 'warning',
    '5': 'success',
    '6': 'danger',
    '7': 'primary',   // 部分收货
    '8': 'warning'    // 部分异常
  }
  return map[status || ''] || 'info'
}

const currentStep = computed(() => {
  if (!orderDetail.value) return 0
  const statusMap: Record<string, number> = {
    '0': 0,   // 待提交
    '1': 0,   // 待审核
    '2': 1,   // 待配货
    '3': 2,   // 已发货
    '4': 3,   // 门店待收货
    '5': 4,   // 已完结
    '6': 3,   // 履约异常（停留在门店收货步骤）
    '7': 3,   // 部分收货（停留在门店收货步骤）
    '8': 3    // 部分异常（停留在门店收货步骤）
  }
  return statusMap[orderDetail.value.status] || 0
})

const stepDescriptions = computed(() => {
  if (!orderDetail.value) return ['', '', '', '', '']
  
  const status = orderDetail.value.status
  let baseDescriptions = ['订单创建', '配货进行', '物流运输', '门店验收', '履约完成']
  
  // 根据状态动态调整描述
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

const getStageTag = (stage: number) => {
  const map: Record<number, string> = {
    '0': 'warning',
    '1': 'info',
    '2': 'success'
  }
  return map[stage] || 'info'
}

// ⭐ 部分状态提示相关计算属性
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
    // 部分收货：统计已收货和待收货的门店数量
    const receivedStores = new Set(items.filter(i => i.pickingStatus === '1').map(i => i.storeId))
    const pendingStores = new Set(items.filter(i => i.pickingStatus !== '1' && i.pickingStatus !== '3').map(i => i.storeId))
    return `已有 ${receivedStores.size} 家门店完成收货，${pendingStores.size} 家门店待收货`
  } else if (status === '8') {
    // 部分异常：统计异常和正常的门店数量
    const abnormalStores = new Set(items.filter(i => i.pickingStatus === '3').map(i => i.storeId))
    const normalStores = new Set(items.filter(i => i.pickingStatus !== '3').map(i => i.storeId))
    return `${abnormalStores.size} 家门店存在异常，${normalStores.size} 家门店正常`
  }
  return ''
})

const fulfillmentByStore = computed(() => {
  if (!fulfillmentProgress.value || fulfillmentProgress.value.length === 0) return []
  
  const storeMap = new Map<number, any>()
  
  fulfillmentProgress.value.forEach((item: any) => {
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
        if (item.stage > existing.stage) {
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
    
    orderDetail.value = detailRes
    fulfillmentProgress.value = progressRes && Array.isArray(progressRes) ? progressRes : []
  } catch (error) {
    console.error('获取采购单详情失败:', error)
    ElMessage.error('获取采购单详情失败')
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
.order-detail {
  .order-no {
    font-weight: 600;
    font-size: 16px;
    color: #1a365d;
  }
  
  .amount {
    font-weight: 600;
    color: #1a365d;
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
        font-size: 18px;
        color: #3b82f6;
        margin-right: 8px;
      }
      
      .store-name {
        font-weight: 600;
        font-size: 16px;
        color: #1f2937;
      }
    }
    
    .fulfillment-info {
      .info-item {
        display: flex;
        margin-bottom: 8px;
        font-size: 14px;
        
        .label {
          color: #6b7280;
          min-width: 80px;
        }
        
        span:last-child {
          color: #374151;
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
