<template>
  <BaseDialog :visible="visible" @update:visible="$emit('update:visible', $event)" title="报价对比" width="1200px">
    <div v-if="inquiry && quoteList.length > 0">
      <!-- 顶部信息栏 -->
      <div class="info-bar">
        <span class="info-icon">📋</span>
        <span>询价批次：{{ formatDate(inquiry.deadline) }} 共涉及 {{ quoteList.length }} 家供应商、{{ productList.length }} 个商品</span>
      </div>

      <!-- 商品标签 -->
      <div class="product-tabs">
        <el-button
            v-for="product in productList"
            :key="product.id"
            :class="['product-tab', { active: currentProductId === product.id }]"
            @click="currentProductId = product.id"
        >
          {{ product.name }}
        </el-button>
      </div>

      <!-- 当前商品信息 -->
      <div class="product-info">
        <span class="product-icon">📦</span>
        <span>{{ currentProduct?.name }}，需求总量 {{ currentProduct?.totalQuantity }}{{ getDictLabel('product_unit',currentProduct?.unit)  }}</span>
        <span v-if="getProductPurchasedQuantity(currentProductId) > 0" class="purchased-hint">
          已采购 {{ getProductPurchasedQuantity(currentProductId) }}{{  getDictLabel('product_unit',currentProduct?.unit) }}，剩余 {{ currentProduct?.totalQuantity - getProductPurchasedQuantity(currentProductId) }}{{ currentProduct?.unit }}
        </span>
      </div>

      <!-- 报价对比表格 -->
      <div class="compare-table-wrapper">
        <table class="compare-table">
          <thead>
          <tr>
            <th class="compare-item">对比项</th>
            <th v-for="quote in getCurrentProductQuotes()" :key="quote.id" :class="['supplier-column', { selected: isQuoteSelected(quote.id) }]">
              <div class="supplier-header">
                <span class="supplier-name">{{ quote.supplierName }}</span>
                <span class="supplier-score">评分 {{ getSupplierScore(quote.supplierId) }}</span>
                <span v-if="isQuoteSelected(quote.id)" class="selected-badge">已选</span>
              </div>
            </th>
          </tr>
          </thead>
          <tbody>
          <tr>
            <td class="compare-item">报价单价</td>
            <td v-for="quote in getCurrentProductQuotes()" :key="quote.id" :class="['supplier-column', { selected: isQuoteSelected(quote.id) }]">
              <span class="price">¥{{ getProductPrice(quote.id, currentProductId)?.toFixed(2) || '-' }}</span>
            </td>
          </tr>
          <tr>
            <td class="compare-item">报价总价</td>
            <td v-for="quote in getCurrentProductQuotes()" :key="quote.id" :class="['supplier-column', { selected: isQuoteSelected(quote.id) }]">
              <span class="total">¥{{ getProductTotal(quote.id, currentProductId)?.toFixed(2) || '-' }}</span>
            </td>
          </tr>
          <tr>
            <td class="compare-item">供货周期</td>
            <td v-for="quote in getCurrentProductQuotes()" :key="quote.id" :class="['supplier-column', { selected: isQuoteSelected(quote.id) }]">
              {{ getDictLabel('supply_cycle', quote.supplyCycle)}}
            </td>
          </tr>
          <tr>
            <td class="compare-item">配送方式</td>
            <td v-for="quote in getCurrentProductQuotes()" :key="quote.id" :class="['supplier-column', { selected: isQuoteSelected(quote.id) }]">
              {{ getDictLabel('delivery_mode', quote.deliveryMode)}}
            </td>
          </tr>
          <tr>
            <td class="compare-item">质保方案</td>
            <td v-for="quote in getCurrentProductQuotes()" :key="quote.id" :class="['supplier-column', { selected: isQuoteSelected(quote.id) }]">
              {{ getProductWarranty(quote.id, currentProductId) || '-' }}
            </td>
          </tr>
          <tr>
            <td class="compare-item">售后说明</td>
            <td v-for="quote in getCurrentProductQuotes()" :key="quote.id" :class="['supplier-column', { selected: isQuoteSelected(quote.id) }]">
              {{ quote.afterSaleDesc || '-' }}
            </td>
          </tr>
          <tr>
            <td class="compare-item">历史履约评分</td>
            <td v-for="quote in getCurrentProductQuotes()" :key="quote.id" :class="['supplier-column', { selected: isQuoteSelected(quote.id) }]">
              <div class="star-rating">
                <span v-for="i in 5" :key="i" :class="['star', { filled: i <= Math.floor(getSupplierScore(quote.supplierId)) }]">★</span>
                <span class="score-value">{{ getSupplierScore(quote.supplierId) }}</span>
              </div>
            </td>
          </tr>
          <tr>
            <td class="compare-item">⭐ 最大供货量</td>
            <td v-for="quote in getCurrentProductQuotes()" :key="quote.id" :class="['supplier-column', { selected: isQuoteSelected(quote.id) }]">
                <span v-if="hasProductInQuote(quote.id, currentProductId)" class="max-supply">
                  {{ getMaxSupplyQuantity(quote.id, currentProductId!) }}{{ getProductUnit(currentProductId!) }}
                </span>
              <span v-else class="no-product">-</span>
            </td>
          </tr>
          <tr>
            <td class="compare-item">⭐ 门店分配</td>
            <td v-for="quote in getCurrentProductQuotes()" :key="quote.id" :class="['supplier-column', { selected: isQuoteSelected(quote.id) }]">
              <div v-if="hasProductInQuote(quote.id, currentProductId)" class="store-allocation-cell">
                <!-- ⭐ 如果有门店分配数据，显示汇总信息 -->
                <div v-if="hasStoreAllocation(quote.id, currentProductId!)" class="allocation-summary">
                  <span class="allocation-count">{{ getStoreAllocationCount(quote.id, currentProductId!) }}家门店</span>
                  <span class="allocated-total">共 {{ getAllocatedTotalFromStores(quote.id, currentProductId!) }}{{ getProductUnit(currentProductId!) }}</span>
                </div>

                <!-- ⭐ 非只读模式且已报价时才显示编辑/自动分配按钮 -->
                <el-button
                    v-if="!isReadOnly && hasSupplierQuoted(quote.id, currentProductId!)"
                    type="primary"
                    size="small"
                    @click="showStoreAllocationDialog(quote.id, currentProductId!)"
                >
                  {{ hasStoreAllocation(quote.id, currentProductId!) ? '编辑分配' : '自动分配' }}
                </el-button>

                <!-- ⭐ 没有门店分配且只读模式或未报价时显示横杠 -->
                <span v-if="(!hasStoreAllocation(quote.id, currentProductId!) && isReadOnly) || !hasSupplierQuoted(quote.id, currentProductId!)" class="no-product">-</span>
              </div>
              <span v-else class="no-product">-</span>
            </td>
          </tr>
          <tr>
            <td class="compare-item">商品图片</td>
            <td v-for="quote in getCurrentProductQuotes()" :key="quote.id" :class="['supplier-column', { selected: isQuoteSelected(quote.id) }]">
              <div v-if="hasProductInQuote(quote.id, currentProductId)" class="materials-cell">
                <template v-if="getProductImages(quote.id, currentProductId!)">
                    <span
                        class="material-tag image-tag"
                        @click="previewMedia('image', getProductImages(quote.id, currentProductId!)!)"
                    >
                      📷 {{ getProductImages(quote.id, currentProductId!)!.length }}张图片
                    </span>
                </template>
                <span v-else class="no-product">-</span>
              </div>
              <span v-else class="no-product">-</span>
            </td>
          </tr>
          <tr>
            <td class="compare-item">商品视频</td>
            <td v-for="quote in getCurrentProductQuotes()" :key="quote.id" :class="['supplier-column', { selected: isQuoteSelected(quote.id) }]">
              <div v-if="hasProductInQuote(quote.id, currentProductId)" class="materials-cell">
                <template v-if="getProductVideos(quote.id, currentProductId!)">
                    <span
                        class="material-tag video-tag"
                        @click="previewMedia('video', getProductVideos(quote.id, currentProductId!)!)"
                    >
                      🎬 {{ getProductVideos(quote.id, currentProductId!)!.length }}个视频
                    </span>
                </template>
                <span v-else class="no-product">-</span>
              </div>
              <span v-else class="no-product">-</span>
            </td>
          </tr>
          <tr>
            <td class="compare-item">小计金额</td>
            <td v-for="quote in getCurrentProductQuotes()" :key="quote.id" :class="['supplier-column', { selected: isQuoteSelected(quote.id) }]">
              <span class="subtotal">¥{{ getProductSubtotal(quote.id, currentProductId)?.toFixed(2) || '-' }}</span>
            </td>
          </tr>
          <tr>
            <td class="compare-item">操作</td>
            <td v-for="quote in getCurrentProductQuotes()" :key="quote.id" :class="['supplier-column', { selected: isQuoteSelected(quote.id) }]">
              <template v-if="!isReadOnly">
                <el-button
                    v-if="!isQuoteSelected(quote.id)"
                    type="primary"
                    size="small"
                    @click="selectQuote(quote.id)"
                    :disabled="!hasProductInQuote(quote.id, currentProductId) || !hasSupplierQuoted(quote.id, currentProductId!) || getPurchaseQuantity(quote.id, currentProductId!) <= 0"
                >
                  选中下单
                </el-button>
                <el-button
                    v-else-if="isProductWon(quote.id, currentProductId)"
                    type="danger"
                    size="small"
                    @click="cancelWonQuote(quote.id)"
                >
                  取消中标
                </el-button>
                <el-button
                    v-else
                    type="danger"
                    size="small"
                    @click="removeQuoteSelection(quote.id)"
                >
                  取消选择
                </el-button>
              </template>
              <span v-else class="no-action">-</span>
            </td>
          </tr>
          </tbody>
        </table>
      </div>

      <!-- 底部操作栏 -->
      <div class="bottom-bar">
        <div class="selected-summary">
          已选 {{ selectedItems.length }}/{{ productList.length }} 个商品，涉及 {{ selectedSuppliers.length }} 家供应商，合计采购 {{ totalPurchasedQuantity }} 件
        </div>
        <div class="actions" v-if="!isReadOnly">
          <el-button @click="showSelectedSummary = true">查看已选汇总</el-button>
          <el-button type="primary" @click="showConfirmDialog = true" :disabled="selectedItems.length === 0">
            确认生成采购单
          </el-button>
        </div>
      </div>
    </div>

    <!-- 已选汇总弹窗 -->
    <el-dialog v-model="showSelectedSummary" title="已选商品汇总" width="800px">
      <table class="summary-table">
        <thead>
        <tr>
          <th>商品名称</th>
          <th>供应商</th>
          <th>单价</th>
          <th>采购数量</th>
          <th>小计</th>
          <th>操作</th>
        </tr>
        </thead>
        <tbody>
        <tr v-for="item in selectedItems" :key="`${item.quoteId}-${item.productId}`">
          <td>{{ getProductName(item.productId) }}</td>
          <td>{{ getSupplierName(item.quoteId) }}</td>
          <td>¥{{ item.unitPrice?.toFixed(2) }}</td>
          <td>{{ item.purchaseQuantity || item.quantity }}{{ getProductUnit(item.productId) }}</td>
          <td>¥{{ item.subtotal?.toFixed(2) }}</td>
          <td v-if="!isReadOnly">
            <el-button type="text" @click="removeSelectedItem(item.quoteId, item.productId)">移除</el-button>
          </td>
        </tr>
        <tr class="total-row">
          <td colspan="3" align="right">合计</td>
          <td>{{ totalPurchasedQuantity }} 件</td>
          <td class="total-amount">¥{{ totalAmount.toFixed(2) }}</td>
          <td></td>
        </tr>
        </tbody>
      </table>
    </el-dialog>

    <!-- 确认下单弹窗 -->
    <el-dialog v-model="showConfirmDialog" title="确认生成采购单" width="600px">
      <div class="confirm-content">
        <p>将生成以下采购单：</p>
        <div v-for="(group, supplierId) in groupedOrders" :key="supplierId" class="order-group">
          <div class="order-header">采购单：{{ getSupplierNameByQuoteId(group[0].quoteId) }}</div>
          <div v-for="item in group" :key="item.productId" class="order-item">
            {{ getProductName(item.productId) }} {{ item.purchaseQuantity || item.quantity }}{{ getProductUnit(item.productId) }} × ¥{{ item.unitPrice?.toFixed(2) }}
            <span class="item-total">= ¥{{ item.subtotal?.toFixed(2) }}</span>
          </div>
          <div class="order-subtotal">
            小计：¥{{ group.reduce((sum, item) => sum + (item.subtotal || 0), 0).toFixed(2) }}
          </div>
        </div>
        <div class="final-total">
          合计：¥{{ totalAmount.toFixed(2) }}
        </div>
      </div>
      <template #footer>
        <el-button @click="showConfirmDialog = false">取消</el-button>
        <el-button type="primary" @click="confirmOrder">确认下单</el-button>
      </template>
    </el-dialog>

    <!-- ⭐ 门店分配弹窗 -->
    <el-dialog
        v-model="showStoreAllocationDialogVisible"
        :title="`门店分配 - ${currentAllocationProductName}`"
        width="700px"
        @close="resetStoreAllocation"
    >
      <div class="store-allocation-dialog">
        <div class="allocation-info">
          <p><strong>供应商：</strong>{{ currentAllocationSupplierName }}</p>
          <p><strong>最大供货量：</strong>{{ getMaxSupplyQuantity(currentAllocationQuoteId!, currentAllocationProductId!) }}{{ currentAllocationUnit }}</p>
          <p><strong>门店总需求：</strong>{{ getTotalDemand() }}{{ currentAllocationUnit }}</p>
          <p v-if="getCurrentSupplierQuota > 0" class="quota-info">
            <strong>其他供应商已分配：</strong>{{ (getProductTotalDemand(currentAllocationProductId) - getCurrentSupplierQuota).toFixed(2) }}{{ currentAllocationUnit }}
          </p>
          <p class="quota-highlight">
            <strong>当前可用配额：</strong>{{ getCurrentSupplierQuota.toFixed(2) }}{{ currentAllocationUnit }}（剩余可分配量）
          </p>
          <p><strong>目标分配量：</strong>{{ getTargetAllocationQuantity() }}{{ currentAllocationUnit }}（取三者最小值）</p>
          <p class="allocation-tip">💡 系统已按目标分配量比例自动分配，您可以手动调整各门店的数量</p>
        </div>

        <el-table :data="currentStoreAllocations" border style="width: 100%; margin-top: 16px;">
          <el-table-column prop="storeName" label="门店名称" width="150" />
          <el-table-column prop="demandQuantity" label="门店要货数量" width="150">
            <template #default="{ row }">
              {{ row.demandQuantity.toFixed(2) }}{{ currentAllocationUnit }}
            </template>
          </el-table-column>
          <el-table-column label="分配数量" min-width="200">
            <template #default="{ row }">
              <el-input-number
                  v-model="row.quantity"
                  :min="0"
                  :precision="2"
                  size="small"
                  style="width: 100%"
                  @change="validateStoreAllocationTotal"
              />
            </template>
          </el-table-column>
          <el-table-column label="占比" width="100">
            <template #default="{ row }">
              {{ ((row.quantity / getTargetAllocationQuantity()) * 100).toFixed(1) }}%
            </template>
          </el-table-column>
        </el-table>

        <div class="allocation-validation" :class="{ error: allocationValidationError, success: !allocationValidationError }">
          <p><strong>已分配总量：</strong>{{ currentAllocatedTotal }}{{ currentAllocationUnit }}</p>
          <p><strong>目标分配量：</strong>{{ getTargetAllocationQuantity() }}{{ currentAllocationUnit }}（最大供货量: {{ getMaxSupplyQuantity(currentAllocationQuoteId!, currentAllocationProductId!) }}, 可用配额: {{ getCurrentSupplierQuota.toFixed(2) }}, 门店总需求: {{ getTotalDemand() }}）</p>
          <p v-if="allocationValidationError" class="error-message">❌ {{ allocationValidationError }}</p>
          <p v-else class="success-message">✅ 分配数量正确</p>
        </div>
      </div>

      <template #footer>
        <el-button @click="showStoreAllocationDialogVisible = false">取消</el-button>
        <el-button type="primary" @click="autoAllocateStores" :loading="autoAllocateLoading">自动分配</el-button>
        <el-button type="success" @click="saveStoreAllocation" :disabled="!!allocationValidationError">保存分配</el-button>
      </template>
    </el-dialog>

    <!-- ⭐ 媒体预览弹窗 -->
    <el-dialog
        v-model="showMediaPreview"
        :title="currentMediaType === 'image' ? '图片预览' : '视频预览'"
        width="900px"
        :close-on-click-modal="false"
    >
      <div class="media-preview-container">
        <template v-if="currentMediaList.length > 0">
          <!-- 图片预览 - 使用走马灯 -->
          <template v-if="currentMediaType === 'image'">
            <el-carousel
                ref="carouselRef"
                height="550px"
                :initial-index="currentMediaIndex"
                trigger="click"
                indicator-position="none"
                @change="onCarouselChange"
            >
              <el-carousel-item v-for="(url, index) in currentMediaList" :key="index">
                <div class="carousel-image-wrapper">
                  <img
                      :src="url"
                      class="preview-image"
                      alt="图片预览"
                  />
                </div>
              </el-carousel-item>
            </el-carousel>

            <!-- 图片索引指示 -->
            <div v-if="currentMediaList.length > 1" class="image-indicator">
              <span class="index-info">{{ currentMediaIndex + 1 }} / {{ currentMediaList.length }}</span>
              <div class="indicator-dots">
                <span
                    v-for="(_, index) in currentMediaList"
                    :key="index"
                    :class="['dot', { active: index === currentMediaIndex }]"
                    @click="currentMediaIndex = index"
                ></span>
              </div>
            </div>

            <!-- 切换按钮 -->
            <div v-if="currentMediaList.length > 1" class="carousel-controls">
              <el-button
                  type="primary"
                  icon="ArrowLeft"
                  @click="prevImage"
                  circle
              />
              <el-button
                  type="primary"
                  icon="ArrowRight"
                  @click="nextImage"
                  circle
              />
            </div>
          </template>

          <!-- 视频预览 -->
          <template v-else>
            <video
                :src="currentMediaList[currentMediaIndex]"
                controls
                class="preview-video"
            />
            <div v-if="currentMediaList.length > 1" class="image-indicator">
              <span class="index-info">{{ currentMediaIndex + 1 }} / {{ currentMediaList.length }}</span>
            </div>
          </template>
        </template>
        <p v-else class="no-media">暂无媒体文件</p>
      </div>
    </el-dialog>
  </BaseDialog>
</template>

<script setup lang="ts">
import { ref, computed, watch } from 'vue'
import BaseDialog from '@/components/BaseDialog.vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { inquiryApi, purchaseOrderApi, fileApi } from '@/api'
import { useDict } from '@/utils/dict'

const { getDictLabel } = useDict()
interface InquiryItem {
  id: number
  inquiryNo: string
  deadline: string
  status: string
}

interface Quote {
  id: number
  supplierId: number
  supplierName: string
  totalAmount: number
  supplyCycle: string
  deliveryMode: string
  warranty: string
  afterSaleDesc: string
  status: string
  performanceScore?: number
  items?: QuoteItem[]
}

interface QuoteItem {
  id: number
  quoteId: number
  productId: number
  productName: string
  productCode: string
  specification: string
  unit: string
  quantity: number
  maxSupplyQuantity?: number
  unitPrice: number
  subtotal: number
  purchaseQuantity?: number
  status?: string
  storeAllocations?: Array<{ storeId: number; storeName: string; quantity: number }>
  productImage?: number[]
  productVideo?: number[]
}

interface ProductInfo {
  id: number
  name: string
  totalQuantity: number
  unit: string
}

const props = defineProps<{ visible: boolean; inquiry: InquiryItem | null }>()
const emit = defineEmits<{ 'update:visible': [value: boolean]; 'success': [] }>()

const loading = ref(false)
const quoteList = ref<Quote[]>([])
const currentProductId = ref<number | null>(null)
const selectedItems = ref<QuoteItem[]>([])
const showSelectedSummary = ref(false)
const showConfirmDialog = ref(false)

// ⭐ 门店分配相关状态
const showStoreAllocationDialogVisible = ref(false)
const currentAllocationQuoteId = ref<number | null>(null)
const currentAllocationProductId = ref<number | null>(null)
const currentStoreAllocations = ref<Array<{
  storeId: number;
  storeName: string;
  demandQuantity: number;
  quantity: number
}>>([])
const autoAllocateLoading = ref(false)
const allocationValidationError = ref<string>('')

const purchaseQuantities = ref<Record<string, number>>({})

const productList = computed<ProductInfo[]>(() => {
  const products = new Map<number, ProductInfo>()
  quoteList.value.forEach(quote => {
    quote.items?.forEach(item => {
      const existing = products.get(item.productId)
      if (existing) {
        existing.totalQuantity += item.quantity
      } else {
        products.set(item.productId, {
          id: item.productId,
          name: item.productName,
          totalQuantity: item.quantity,
          unit: item.unit
        })
      }
    })
  })
  return Array.from(products.values())
})

const currentProduct = computed(() => {
  return productList.value.find(p => p.id === currentProductId.value) || productList.value[0]
})

const selectedSuppliers = computed(() => {
  const supplierIds = new Set(selectedItems.value.map(item => item.quoteId))
  return Array.from(supplierIds).map(id => quoteList.value.find(q => q.id === id)).filter(Boolean)
})

const totalAmount = computed(() => {
  return selectedItems.value.reduce((sum, item) => sum + (item.subtotal || 0), 0)
})

const totalPurchasedQuantity = computed(() => {
  return selectedItems.value.reduce((sum, item) => sum + (item.purchaseQuantity || item.quantity || 0), 0)
})

const isReadOnly = computed(() => {
  const status = String(props.inquiry?.status || '')
  return status === '3' || status === '4'
})

const groupedOrders = computed(() => {
  const groups: Record<number, QuoteItem[]> = {}
  selectedItems.value.forEach(item => {
    if (!groups[item.quoteId]) {
      groups[item.quoteId] = []
    }
    groups[item.quoteId].push(item)
  })
  return groups
})

// ⭐ 核心修改1：获取当前商品有记录的供应商列表（包含未报价的）
const getCurrentProductQuotes = () => {
  if (!currentProductId.value) return []
  return quoteList.value.filter(quote =>
      quote.items?.some(item => item.productId === currentProductId.value)
  )
}

// ⭐ 核心修改2：只要有该商品的记录就返回true（不要求unitPrice不为null）
const hasProductInQuote = (quoteId: number, productId: number | null) => {
  const quote = quoteList.value.find(q => q.id === quoteId)
  return quote?.items?.some(item => item.productId === productId)
}

// ⭐ 判断供应商是否已报价（有单价才算报价）
const hasSupplierQuoted = (quoteId: number, productId: number) => {
  const quote = quoteList.value.find(q => q.id === quoteId)
  const item = quote?.items?.find(i => i.productId === productId)
  return item?.unitPrice != null && item.unitPrice > 0
}

// 获取最大供货数量
// ⭐ 核心修改：计算某商品的总需求量（从询价明细中获取）
const getProductTotalDemand = (productId: number | null) => {
  if (!productId) return 0
  // 从询价单的原始需求中获取，这里使用productList中的totalQuantity
  const product = productList.value.find(p => p.id === productId)
  return product?.totalQuantity || 0
}

// ⭐ 计算某商品已被其他供应商占用的分配量
const getAllocatedByOtherSuppliers = (productId: number | null, excludeQuoteId?: number) => {
  if (!productId) return 0
  return selectedItems.value
    .filter(item => 
      item.productId === productId && 
      (!excludeQuoteId || item.quoteId !== excludeQuoteId)
    )
    .reduce((sum, item) => sum + (item.purchaseQuantity || item.quantity || 0), 0)
}

// ⭐ 计算某商品的剩余可分配量
const getRemainingAllocatableQuantity = (productId: number | null, excludeQuoteId?: number) => {
  const totalDemand = getProductTotalDemand(productId)
  const allocatedByOthers = getAllocatedByOtherSuppliers(productId, excludeQuoteId)
  return Math.max(0, totalDemand - allocatedByOthers)
}

const getMaxSupplyQuantity = (quoteId: number, productId: number) => {
  const quote = quoteList.value.find(q => q.id === quoteId)
  const item = quote?.items?.find(i => i.productId === productId)
  return item?.maxSupplyQuantity || 0
}

// 从门店分配汇总得到采购数量
const getAllocatedTotalFromStores = (quoteId: number, productId: number) => {
  const quote = quoteList.value.find(q => q.id === quoteId)
  const item = quote?.items?.find(i => i.productId === productId)
  if (!item || !item.storeAllocations) return 0

  let storeAllocations = item.storeAllocations
  if (typeof storeAllocations === 'string' && storeAllocations) {
    try {
      storeAllocations = JSON.parse(storeAllocations)
    } catch (e) {
      console.error('解析门店分配JSON失败:', e)
      return 0
    }
  }

  if (!Array.isArray(storeAllocations)) return 0

  const merged = mergeStoreAllocationsByStore(storeAllocations)
  return merged.reduce((sum, alloc) => sum + alloc.quantity, 0)
}

const getPurchaseQuantity = (quoteId: number, productId: number) => {
  const allocatedTotal = getAllocatedTotalFromStores(quoteId, productId)
  if (allocatedTotal > 0) return allocatedTotal

  const key = `${quoteId}-${productId}`
  if (purchaseQuantities.value[key] === undefined) {
    const quote = quoteList.value.find(q => q.id === quoteId)
    const item = quote?.items?.find(i => i.productId === productId)
    purchaseQuantities.value[key] = item?.quantity || 0
  }
  return purchaseQuantities.value[key]
}

const getProductPurchasedQuantity = (productId: number | null) => {
  if (!productId) return 0
  return selectedItems.value
      .filter(item => item.productId === productId)
      .reduce((sum, item) => sum + (item.purchaseQuantity || item.quantity || 0), 0)
}

const getProductSubtotal = (quoteId: number, productId: number | null) => {
  const qty = getPurchaseQuantity(quoteId, productId!)
  const price = getProductPrice(quoteId, productId)
  return qty * (price || 0)
}

const formatDate = (dateStr: string) => {
  if (!dateStr) return '-'
  const date = new Date(dateStr)
  return `${date.getFullYear()}年${date.getMonth() + 1}月`
}

const getSupplierScore = (supplierId?: number) => {
  const quote = quoteList.value.find(q => q.supplierId === supplierId)
  return quote?.performanceScore || 0
}

const getProductPrice = (quoteId: number, productId: number | null) => {
  const quote = quoteList.value.find(q => q.id === quoteId)
  return quote?.items?.find(item => item.productId === productId)?.unitPrice
}

const getProductWarranty = (quoteId: number, productId: number | null) => {
  const quote = quoteList.value.find(q => q.id === quoteId)
  const item:any = quote?.items?.find(item => item.productId === productId)
  if (!item?.warranty) return undefined
  return  getDictLabel('warranty_plan', item.warranty)
}

const getProductTotal = (quoteId: number, productId: number | null) => {
  const quote = quoteList.value.find(q => q.id === quoteId)
  return quote?.items?.find(item => item.productId === productId)?.subtotal
}

const isProductWon = (quoteId: number, productId: number | null) => {
  const quote = quoteList.value.find(q => q.id === quoteId)
  return quote?.items?.some(item =>
      item.productId === productId && item.status === '1'
  )
}

const isQuoteSelected = (quoteId: number) => {
  return selectedItems.value.some(item => item.quoteId === quoteId && item.productId === currentProductId.value) ||
      isProductWon(quoteId, currentProductId.value)
}

const getProductName = (productId: number) => {
  return productList.value.find(p => p.id === productId)?.name || '未知商品'
}

const getProductUnit = (productId: number) => {
  return getDictLabel('product_unit',productList.value.find(p => p.id === productId)?.unit || '')
}

const getProductImages = (quoteId: number, productId: number): number[] | undefined => {
  const quote = quoteList.value.find(q => q.id === quoteId)
  const item = quote?.items?.find(i => i.productId === productId)
  return item?.productImage
}

const getProductVideos = (quoteId: number, productId: number): number[] | undefined => {
  const quote = quoteList.value.find(q => q.id === quoteId)
  const item = quote?.items?.find(i => i.productId === productId)
  return item?.productVideo
}

// 媒体预览相关
const showMediaPreview = ref(false)
const currentMediaList = ref<string[]>([])
const currentMediaType = ref<'image' | 'video'>('image')
const currentMediaIndex = ref(0)
const carouselRef = ref()

const previewMedia = async (type: 'image' | 'video', fileIds: number[]) => {
  currentMediaType.value = type
  currentMediaIndex.value = 0
  currentMediaList.value = []

  try {
    for (const fileId of fileIds) {
      const res:any = await fileApi.getFilePreviewUrl(fileId)
      currentMediaList.value.push(res)
    }

    if (currentMediaList.value.length > 0) {
      showMediaPreview.value = true
    } else {
      ElMessage.warning('未找到可预览的媒体文件')
    }
  } catch (error) {
    console.error('获取媒体预览地址失败:', error)
    ElMessage.error('获取媒体预览地址失败')
  }
}

const onCarouselChange = (index: number) => {
  currentMediaIndex.value = index
}

const prevImage = () => {
  if (currentMediaIndex.value > 0) {
    currentMediaIndex.value--
  } else {
    currentMediaIndex.value = currentMediaList.value.length - 1
  }
}

const nextImage = () => {
  if (currentMediaIndex.value < currentMediaList.value.length - 1) {
    currentMediaIndex.value++
  } else {
    currentMediaIndex.value = 0
  }
}

const getSupplierName = (quoteId: number) => {
  return quoteList.value.find(q => q.id === quoteId)?.supplierName || '未知供应商'
}

const getSupplierNameByQuoteId = (quoteId: number) => {
  return quoteList.value.find(q => q.id === quoteId)?.supplierName || '未知供应商'
}

// 门店分配相关方法
const hasStoreAllocation = (quoteId: number, productId: number) => {
  const quote = quoteList.value.find(q => q.id === quoteId)
  const item = quote?.items?.find(i => i.productId === productId)
  if (!item || !item.storeAllocations) return false

  let storeAllocations = item.storeAllocations
  if (typeof storeAllocations === 'string' && storeAllocations) {
    try {
      storeAllocations = JSON.parse(storeAllocations)
    } catch (e) {
      return false
    }
  }

  return Array.isArray(storeAllocations) && storeAllocations.length > 0
}

const getStoreAllocationCount = (quoteId: number, productId: number) => {
  const quote = quoteList.value.find(q => q.id === quoteId)
  const item = quote?.items?.find(i => i.productId === productId)
  if (!item || !item.storeAllocations) return 0

  let storeAllocations = item.storeAllocations
  if (typeof storeAllocations === 'string' && storeAllocations) {
    try {
      storeAllocations = JSON.parse(storeAllocations)
    } catch (e) {
      return 0
    }
  }

  if (!Array.isArray(storeAllocations)) return 0

  const merged = mergeStoreAllocationsByStore(storeAllocations)
  return merged.length
}

const currentAllocationProductName = computed(() => {
  if (!currentAllocationProductId.value) return ''
  return productList.value.find(p => p.id === currentAllocationProductId.value)?.name || ''
})

const currentAllocationSupplierName = computed(() => {
  if (!currentAllocationQuoteId.value) return ''
  return quoteList.value.find(q => q.id === currentAllocationQuoteId.value)?.supplierName || ''
})

const currentAllocationUnit = computed(() => {
  if (!currentAllocationProductId.value) return ''
  return getProductUnit(currentAllocationProductId.value)
})

// ⭐ 计算当前供应商的可用配额（考虑其他供应商已占用的量）
const getCurrentSupplierQuota = computed(() => {
  if (!currentAllocationQuoteId.value || !currentAllocationProductId.value) return 0
  return getRemainingAllocatableQuantity(
    currentAllocationProductId.value,
    currentAllocationQuoteId.value
  )
})

// ⭐ 重新计算目标分配量：取三者最小值（最大供货量、可用配额、门店总需求）
const getTargetAllocationQuantity = () => {
  const maxSupplyQty = getMaxSupplyQuantity(currentAllocationQuoteId.value!, currentAllocationProductId.value!)
  const availableQuota = getCurrentSupplierQuota.value
  const totalDemand = getTotalDemand()
  return Math.min(maxSupplyQty, availableQuota, totalDemand)
}

const currentAllocatedTotal = computed(() => {
  return currentStoreAllocations.value.reduce((sum, alloc) => sum + alloc.quantity, 0)
})

const getTotalDemand = () => {
  return currentStoreAllocations.value.reduce((sum, alloc) => sum + alloc.demandQuantity, 0)
}

const showStoreAllocationDialog = async (quoteId: number, productId: number) => {
  currentAllocationQuoteId.value = quoteId
  currentAllocationProductId.value = productId

  const quote = quoteList.value.find(q => q.id === quoteId)
  const item = quote?.items?.find(i => i.productId === productId)

  if (item && item.storeAllocations) {
    let storeAllocations = item.storeAllocations
    if (typeof storeAllocations === 'string' && storeAllocations) {
      try {
        storeAllocations = JSON.parse(storeAllocations)
      } catch (e) {
        console.error('解析门店分配JSON失败:', e)
        storeAllocations = []
      }
    }

    if (Array.isArray(storeAllocations) && storeAllocations.length > 0) {
      const mergedAllocations = mergeStoreAllocationsByStore(storeAllocations)
      currentStoreAllocations.value = JSON.parse(JSON.stringify(mergedAllocations))
    } else {
      await autoAllocateStores()
    }
  } else {
    await autoAllocateStores()
  }

  showStoreAllocationDialogVisible.value = true
  validateStoreAllocationTotal()
}

const mergeStoreAllocationsByStore = (allocations: Array<{ storeId: number; storeName: string; demandQuantity?: number; quantity: number }>) => {
  const storeMap = new Map<number, { storeId: number; storeName: string; demandQuantity: number; quantity: number }>()

  allocations.forEach(alloc => {
    const existing = storeMap.get(alloc.storeId)
    if (existing) {
      existing.quantity += alloc.quantity
      if (alloc.demandQuantity) {
        existing.demandQuantity += alloc.demandQuantity
      }
    } else {
      storeMap.set(alloc.storeId, {
        storeId: alloc.storeId,
        storeName: alloc.storeName,
        demandQuantity: alloc.demandQuantity || 0,
        quantity: alloc.quantity
      })
    }
  })

  return Array.from(storeMap.values())
}

const resetStoreAllocation = () => {
  currentAllocationQuoteId.value = null
  currentAllocationProductId.value = null
  currentStoreAllocations.value = []
  allocationValidationError.value = ''
}

const autoAllocateStores = async () => {
  if (!currentAllocationQuoteId.value || !currentAllocationProductId.value) return

  autoAllocateLoading.value = true
  try {
    const quote = quoteList.value.find(q => q.id === currentAllocationQuoteId.value)
    const item = quote?.items?.find(i => i.productId === currentAllocationProductId.value)

    if (!item) {
      ElMessage.error('未找到报价明细')
      return
    }

    const res:any = await inquiryApi.autoAllocateStores(item.id)
    currentStoreAllocations.value = res.map((alloc: any) => ({
      storeId: alloc.storeId,
      storeName: alloc.storeName,
      demandQuantity: alloc.demandQuantity || 0,
      quantity: alloc.quantity
    }))

    ElMessage.success('自动分配成功')
    validateStoreAllocationTotal()
  } catch (error) {
    console.error('自动分配失败:', error)
    ElMessage.error('自动分配失败')
  } finally {
    autoAllocateLoading.value = false
  }
}

const validateStoreAllocationTotal = () => {
  const total = currentAllocatedTotal.value

  const maxSupplyQty = getMaxSupplyQuantity(currentAllocationQuoteId.value!, currentAllocationProductId.value!)
  const availableQuota = getCurrentSupplierQuota.value
  const totalDemand = getTotalDemand()
  const targetQuantity = getTargetAllocationQuantity()

  if (total <= targetQuantity + 0.01) {
    allocationValidationError.value = ''
  } else {
    allocationValidationError.value = `分配总量 ${total.toFixed(2)} 超过目标分配量 ${targetQuantity.toFixed(2)}（最大供货量: ${maxSupplyQty.toFixed(2)}, 可用配额: ${availableQuota.toFixed(2)}, 门店总需求: ${totalDemand.toFixed(2)}）`
  }
}

const saveStoreAllocation = async () => {
  if (allocationValidationError.value) {
    ElMessage.warning('分配数量不正确，无法保存')
    return
  }

  try {
    const quote = quoteList.value.find(q => q.id === currentAllocationQuoteId.value)
    const item = quote?.items?.find(i => i.productId === currentAllocationProductId.value)

    if (!item) {
      ElMessage.error('未找到报价明细')
      return
    }

    const allocatedTotal = currentStoreAllocations.value.reduce((sum, alloc) => sum + alloc.quantity, 0)
    const maxSupplyQty = item.maxSupplyQuantity || 0
    const totalDemand = currentStoreAllocations.value.reduce((sum, alloc) => sum + alloc.demandQuantity, 0)
    const targetQuantity = Math.min(maxSupplyQty, totalDemand)

    if (allocatedTotal > targetQuantity + 0.01) {
      ElMessage.error(`分配总量 ${allocatedTotal.toFixed(2)} 超过目标分配量 ${targetQuantity.toFixed(2)}（最大供货量: ${maxSupplyQty.toFixed(2)}, 门店总需求: ${totalDemand.toFixed(2)}）`)
      return
    }

    await inquiryApi.updateQuoteItemStoreAllocation({
      quoteItemId: item.id,
      storeAllocations: currentStoreAllocations.value
    })

    ElMessage.success('门店分配保存成功')

    if (item) {
      item.storeAllocations = JSON.parse(JSON.stringify(currentStoreAllocations.value))
    }

    showStoreAllocationDialogVisible.value = false
  } catch (error) {
    console.error('保存门店分配失败:', error)
    ElMessage.error('保存门店分配失败')
  }
}

const selectQuote = async (quoteId: number) => {
  const quote = quoteList.value.find(q => q.id === quoteId)
  const item = quote?.items?.find(item => item.productId === currentProductId.value)
  if (item) {
    let storeAllocations = item.storeAllocations
    if (typeof storeAllocations === 'string' && storeAllocations) {
      try {
        storeAllocations = JSON.parse(storeAllocations)
      } catch (e) {
        console.error('解析门店分配JSON失败:', e)
        storeAllocations = []
      }
    }

    if (!storeAllocations || !Array.isArray(storeAllocations) || storeAllocations.length === 0) {
      ElMessageBox.confirm(
          `该商品还没有分配门店数量，是否现在进行门店分配？`,
          '提示',
          {
            confirmButtonText: '去分配',
            cancelButtonText: '取消',
            type: 'warning'
          }
      ).then(() => {
        showStoreAllocationDialog(quoteId, currentProductId.value!)
      }).catch(() => {})
      return
    }

    let purchaseQty = storeAllocations.reduce((sum: number, alloc: any) => sum + (alloc.quantity || 0), 0)

    const existingIndex = selectedItems.value.findIndex(
        i => i.quoteId === quoteId && i.productId === currentProductId.value
    )
    if (existingIndex >= 0) {
      selectedItems.value.splice(existingIndex, 1)
    }

    const selectedItem = {
      ...item,
      purchaseQuantity: purchaseQty,
      maxSupplyQuantity: item.maxSupplyQuantity,
      storeAllocations: storeAllocations
    }
    selectedItem.subtotal = purchaseQty * (item.unitPrice || 0)
    selectedItems.value.push(selectedItem)

    try {
      await inquiryApi.selectQuote({
        quoteId: quoteId,
        productId: currentProductId.value!,
        purchaseQuantity: purchaseQty
      })
    } catch (error) {
      ElMessage.warning('更新报价状态失败，将在下单时同步')
    }

    ElMessage.success(`已选择 ${quote.supplierName} 的报价，采购数量 ${purchaseQty}${ getDictLabel('product_unit',item.unit)}`)
  }
}

const removeSelectedItem = (quoteId: number, productId: number) => {
  const index = selectedItems.value.findIndex(
      item => item.quoteId === quoteId && item.productId === productId
  )
  if (index >= 0) {
    selectedItems.value.splice(index, 1)
  }
}

const removeQuoteSelection = (quoteId: number) => {
  const index = selectedItems.value.findIndex(
      item => item.quoteId === quoteId && item.productId === currentProductId.value
  )
  if (index >= 0) {
    const removedItem = selectedItems.value[index]
    const removedQuantity = removedItem.purchaseQuantity || removedItem.quantity || 0
    
    // ⭐ 检测是否有其他供应商分配了同一商品
    const otherSuppliersForSameProduct = selectedItems.value.filter(
      item => item.productId === currentProductId.value && item.quoteId !== quoteId
    )
    
    selectedItems.value.splice(index, 1)
    
    // ⭐ 如果有其他供应商，提示是否调整他们的分配量
    if (otherSuppliersForSameProduct.length > 0 && removedQuantity > 0) {
      ElMessageBox.confirm(
        `已取消 ${getSupplierName(quoteId)} 的报价（原分配 ${removedQuantity}${getProductUnit(currentProductId.value!)}）。\n\n` +
        `检测到以下供应商也分配了该商品：\n` +
        otherSuppliersForSameProduct.map(item => `- ${getSupplierName(item.quoteId)}: ${item.purchaseQuantity || item.quantity}${getProductUnit(currentProductId.value!)}`).join('\n') +
        `\n\n是否前往调整他们的门店分配数量？`,
        '提示',
        {
          confirmButtonText: '去调整',
          cancelButtonText: '稍后处理',
          type: 'info'
        }
      ).then(() => {
        // 打开第一个其他供应商的门店分配弹窗
        const firstOtherSupplier = otherSuppliersForSameProduct[0]
        showStoreAllocationDialog(firstOtherSupplier.quoteId, currentProductId.value!)
      }).catch(() => {})
    }
  }
}

const cancelWonQuote = async (quoteId: number) => {
  try {
    await ElMessageBox.confirm(
        '确定要取消该商品的中标状态吗？',
        '确认取消中标',
        { type: 'warning' }
    )

    // ⭐ 记录取消前的分配量，用于后续提示
    const wonItem = selectedItems.value.find(item => item.quoteId === quoteId && item.productId === currentProductId.value)
    const cancelledQuantity = wonItem?.purchaseQuantity || wonItem?.quantity || 0

    await inquiryApi.cancelQuoteSelection({
      quoteId: quoteId,
      productId: currentProductId.value!
    })

    ElMessage.success('取消中标成功')
    await fetchQuoteComparison()
    
    // ⭐ 取消成功后，检测是否有其他供应商可以调整
    if (cancelledQuantity > 0) {
      const otherSuppliersForSameProduct = selectedItems.value.filter(
        item => item.productId === currentProductId.value && item.quoteId !== quoteId
      )
      
      if (otherSuppliersForSameProduct.length > 0) {
        setTimeout(() => {
          ElMessageBox.confirm(
            `已取消中标（原分配 ${cancelledQuantity}${getProductUnit(currentProductId.value!)}）。\n\n` +
            `以下供应商仍可调整分配量：\n` +
            otherSuppliersForSameProduct.map(item => `- ${getSupplierName(item.quoteId)}: 当前 ${item.purchaseQuantity || item.quantity}${getProductUnit(currentProductId.value!)}`).join('\n') +
            `\n\n是否前往调整他们的门店分配数量？`,
            '提示',
            {
              confirmButtonText: '去调整',
              cancelButtonText: '暂不调整',
              type: 'info'
            }
          ).then(() => {
            const firstOtherSupplier = otherSuppliersForSameProduct[0]
            showStoreAllocationDialog(firstOtherSupplier.quoteId, currentProductId.value!)
          }).catch(() => {})
        }, 500)
      }
    }
  } catch (error) {
    console.log(error)
    if (error !== 'cancel') {
      ElMessage.error('取消中标失败')
    }
  }
}

const confirmOrder = async () => {
  try {
    await ElMessageBox.confirm(
        `确定要生成采购单吗？共 ${selectedItems.value.length} 个商品，合计采购 ${totalPurchasedQuantity.value} 件，合计金额 ¥${totalAmount.value.toFixed(2)}`,
        '确认下单',
        { type: 'warning' }
    )

    await purchaseOrderApi.create({
      inquiryId: props.inquiry?.id
    })
    ElMessage.success('采购单生成成功')
    showConfirmDialog.value = false  // ⭐ 重置确认弹窗状态
    emit('success')
    emit('update:visible', false)
  } catch (error: any) {
    if (error !== 'cancel') {
      ElMessage.error('生成采购单失败')
    }
  }
}

const fetchQuoteComparison = async () => {
  if (!props.inquiry) return
  loading.value = true
  try {
    selectedItems.value = []
    const res:any = await inquiryApi.getQuoteComparison(props.inquiry.id)
    quoteList.value = res || []

    const wonItems: any[] = []
    quoteList.value.forEach(quote => {
      quote.items?.forEach((item: any) => {
        if (item.status === '3') {
          let purchaseQty = item.quantity

          let storeAllocations = item.storeAllocations
          if (typeof storeAllocations === 'string' && storeAllocations) {
            try {
              storeAllocations = JSON.parse(storeAllocations)
            } catch (e) {
              console.error('解析门店分配JSON失败:', e)
              storeAllocations = []
            }
          }

          if (storeAllocations && Array.isArray(storeAllocations) && storeAllocations.length > 0) {
            purchaseQty = storeAllocations.reduce((sum: number, alloc: any) => sum + (alloc.quantity || 0), 0)
          } else if (item.purchaseQuantity) {
            purchaseQty = item.purchaseQuantity
          }

          wonItems.push({
            quoteId: quote.id,
            id: item.id,
            productId: item.productId,
            productName: item.productName,
            unitPrice: item.unitPrice,
            quantity: item.quantity,
            maxSupplyQuantity: item.maxSupplyQuantity,
            storeAllocations: storeAllocations,
            purchaseQuantity: purchaseQty,
            subtotal: purchaseQty * (item.unitPrice || 0)
          })
        }
      })
    })
    selectedItems.value = wonItems

    if (productList.value.length > 0) {
      currentProductId.value = productList.value[0].id
    }
  } catch (error) {
    console.log(error)
    ElMessage.error('获取报价对比数据失败')
    quoteList.value = []
    selectedItems.value = []
  } finally {
    loading.value = false
  }
}

watch(() => props.visible, (val) => {
  if (val) {
    selectedItems.value = []
    fetchQuoteComparison()
  } else {
    // ⭐ 弹窗关闭时重置所有状态，避免下次打开时状态残留
    showConfirmDialog.value = false
    showSelectedSummary.value = false
    showStoreAllocationDialogVisible.value = false
    resetStoreAllocation()
  }
})
</script>

<style scoped>
/* 样式代码保持不变，省略以节省篇幅，您可以使用原有的样式 */
.info-bar {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 12px 16px;
  background: #f5f7fa;
  border-radius: 8px;
  margin-bottom: 16px;
}

.info-icon {
  font-size: 16px;
}

.product-tabs {
  display: flex;
  gap: 8px;
  margin-bottom: 16px;
  flex-wrap: wrap;
}

.product-tab {
  padding: 6px 16px;
  border-radius: 20px;
  background: #f0f0f0;
  border: none;
  cursor: pointer;
  transition: all 0.3s;
}

.product-tab.active {
  background: #1890ff;
  color: white;
}

.product-info {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 12px;
  background: #fffbe6;
  border: 1px solid #ffe58f;
  border-radius: 8px;
  margin-bottom: 16px;
}

.product-icon {
  font-size: 16px;
}

.compare-table-wrapper {
  overflow-x: auto;
  margin-bottom: 16px;
}

.compare-table {
  width: 100%;
  border-collapse: collapse;
  min-width: 800px;
}

.compare-table th,
.compare-table td {
  padding: 12px 16px;
  text-align: center;
  border-bottom: 1px solid #e8e8e8;
}

.compare-item {
  background: #fafafa;
  font-weight: 600;
  text-align: left;
  min-width: 120px;
}

.supplier-column {
  min-width: 180px;
}

.supplier-column.selected {
  background: #f6ffed;
}

.supplier-header {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.supplier-name {
  font-weight: 600;
  font-size: 14px;
}

.supplier-score {
  font-size: 12px;
  color: #8c8c8c;
}

.selected-badge {
  display: inline-block;
  background: #52c41a;
  color: white;
  font-size: 10px;
  padding: 2px 6px;
  border-radius: 4px;
  align-self: flex-end;
}

.price {
  color: #52c41a;
  font-size: 16px;
  font-weight: 600;
}

.total {
  color: #1890ff;
  font-size: 14px;
}

.star-rating {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 4px;
}

.star {
  font-size: 14px;
  color: #e8e8e8;
}

.star.filled {
  color: #faad14;
}

.score-value {
  font-size: 12px;
  color: #8c8c8c;
  margin-left: 4px;
}

.materials-cell {
  padding: 8px;
}

.materials-preview {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.material-tag {
  padding: 4px 12px;
  border-radius: 4px;
  cursor: pointer;
  font-size: 12px;
  transition: all 0.3s;
}

.material-tag:hover {
  opacity: 0.8;
}

.image-tag {
  background: #e6f7ff;
  color: #1890ff;
}

.video-tag {
  background: #fff7e6;
  color: #fa8c16;
}

.media-preview-container {
  display: flex;
  flex-direction: column;
  align-items: center;
  position: relative;
  width: 100%;
}

.no-media {
  color: #999;
  text-align: center;
  padding: 40px;
}

.carousel-image-wrapper {
  display: flex;
  justify-content: center;
  align-items: center;
  width: 100%;
  height: 550px;
  background-color: #f5f5f5;
}

.preview-image {
  max-width: 100%;
  max-height: 550px;
  width: auto;
  height: auto;
  object-fit: contain;
}

.preview-video {
  max-width: 100%;
  max-height: 550px;
  object-fit: contain;
}

.image-indicator {
  display: flex;
  justify-content: center;
  align-items: center;
  gap: 16px;
  margin-top: 16px;
  padding: 8px 0;
}

.index-info {
  font-size: 14px;
  color: #666;
  font-weight: 500;
}

.indicator-dots {
  display: flex;
  gap: 8px;
}

.dot {
  width: 10px;
  height: 10px;
  border-radius: 50%;
  background-color: #d9d9d9;
  cursor: pointer;
  transition: all 0.3s ease;

  &:hover {
    background-color: #1890ff;
  }

  &.active {
    background-color: #1890ff;
    transform: scale(1.2);
  }
}

.carousel-controls {
  display: flex;
  justify-content: center;
  gap: 16px;
  margin-top: 16px;
}

.carousel-controls .el-button {
  width: 40px;
  height: 40px;
}

.el-carousel__item {
  background: transparent;
}

.el-carousel {
  width: 100%;
}

.el-carousel__container {
  width: 100% !important;
}

.el-carousel__indicator-button {
  display: none;
}

.max-supply {
  color: #faad14;
  font-weight: 600;
  font-size: 14px;
}

.selected-text {
  color: #52c41a;
  font-weight: 600;
}

.bottom-bar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 12px 16px;
  background: #f5f7fa;
  border-radius: 8px;
}

.selected-summary {
  color: #666;
  font-size: 13px;
}

.actions {
  display: flex;
  gap: 10px;
}

.summary-table {
  width: 100%;
  border-collapse: collapse;
}

.summary-table th,
.summary-table td {
  padding: 10px;
  border-bottom: 1px solid #e8e8e8;
}

.total-row {
  font-weight: 600;
}

.total-amount {
  color: #1890ff;
  font-size: 16px;
}

.confirm-content {
  padding: 16px;
}

.order-group {
  margin-bottom: 16px;
  padding: 12px;
  background: #fafafa;
  border-radius: 8px;
}

.order-header {
  font-weight: 600;
  margin-bottom: 8px;
  color: #1890ff;
}

.order-item {
  display: flex;
  justify-content: space-between;
  padding: 4px 0;
}

.item-total {
  color: #1890ff;
}

.order-subtotal {
  text-align: right;
  padding-top: 8px;
  border-top: 1px dashed #e8e8e8;
  margin-top: 8px;
  color: #666;
}

.final-total {
  text-align: right;
  font-size: 18px;
  font-weight: 600;
  color: #1890ff;
  margin-top: 16px;
  padding-top: 16px;
  border-top: 1px solid #e8e8e8;
}

.store-allocation-cell {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
}

.allocation-summary {
  font-size: 12px;
  color: #52c41a;
}

.allocation-count {
  background: #f6ffed;
  padding: 2px 8px;
  border-radius: 4px;
  border: 1px solid #b7eb8f;
}

.allocated-total {
  color: #52c41a;
  font-weight: 600;
  margin-left: 4px;
}

.store-allocation-dialog {
  padding: 16px 0;
}

.allocation-info {
  background: #f5f7fa;
  padding: 16px;
  border-radius: 8px;
  margin-bottom: 16px;
}

.allocation-info p {
  margin: 8px 0;
  font-size: 14px;
}

.quota-info {
  color: #fa8c16;
  background: #fff7e6;
  padding: 8px 12px;
  border-radius: 4px;
  border-left: 3px solid #fa8c16;
}

.quota-highlight {
  color: #52c41a;
  font-weight: 600;
  font-size: 15px;
  background: #f6ffed;
  padding: 8px 12px;
  border-radius: 4px;
  border-left: 3px solid #52c41a;
}

.allocation-tip {
  color: #1890ff;
  font-size: 13px;
  margin-top: 12px;
  padding-top: 12px;
  border-top: 1px dashed #d9d9d9;
}

.allocation-validation {
  margin-top: 16px;
  padding: 16px;
  border-radius: 8px;
  background: #fafafa;
}

.allocation-validation.error {
  background: #fff2f0;
  border: 1px solid #ffccc7;
}

.allocation-validation.success {
  background: #f6ffed;
  border: 1px solid #b7eb8f;
}

.error-message {
  color: #ff4d4f;
  margin-top: 8px;
  font-weight: 600;
}

.success-message {
  color: #52c41a;
  margin-top: 8px;
  font-weight: 600;
}
</style>