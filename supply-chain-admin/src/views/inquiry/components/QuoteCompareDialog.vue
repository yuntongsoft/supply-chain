<!--
  报价对比弹窗（壳）：报价对比主表 + 选品/改价/定标/确认下单。
  子组件：多维度比价报告 → CompareReportPanel；历史价格 → PriceHistoryDrawer；
  已选商品汇总 → SelectedSummaryDialog；媒体预览 → MediaPreviewDialog；AI 评标建议 → AiEvaluationPanel。
  门店分配弹窗（集采配额 / 直接询价）逻辑仍在本文件，待后续拆分。
-->
<template>
  <BaseDialog :model-value="visible" @update:model-value="$emit('update:visible', $event)" title="报价对比" width="1200px" :show-confirm="false">
    <div v-if="inquiry && quoteList.length > 0">

      <!-- 顶层 Tabs：报价对比 / 多维比价报告 -->
      <el-tabs v-model="activeCompareTab" @tab-change="handleCompareTabChange">

        <!-- Tab1：报价对比（原有内容） -->
        <el-tab-pane label="报价对比" name="compare">
          <!-- 顶部信息栏 -->
          <div class="info-bar">
            <el-icon class="info-icon"><Document /></el-icon>
            <span>询价批次：{{ formatDate(inquiry.deadline) }} 共涉及 {{ quoteList.length }} 家供应商、{{ productList.length }} 个商品</span>
          </div>

          <!-- 商品标签工具栏 -->
          <div v-if="productList.length > 0" class="product-tabs-header">
            <el-input
                v-model="productSearchKey"
                placeholder="搜索商品名称/编码"
                size="small"
                clearable
                style="width: 220px;"
            />
            <span class="product-count">
          {{ filteredProductList.length === productList.length ? `共 ${productList.length} 个商品` : `${filteredProductList.length}/${productList.length} 个商品` }}
        </span>
            <span class="selected-count">已选 {{ selectedProductCount }} 个</span>
            <div class="product-nav">
              <el-button size="small" :disabled="!prevProductId" @click="goToPrevProduct">上一商品</el-button>
              <el-button size="small" type="warning" plain @click="goToNextUnselected">定位未选</el-button>
              <el-button size="small" :disabled="!nextProductId" @click="goToNextProduct">下一商品</el-button>
            </div>
            <!-- 历史参考价按钮 -->
            <el-button
                v-if="currentProductId"
                size="small"
                type="info"
                plain
                style="margin-left: auto;"
                :icon="TrendCharts"
                @click="priceHistoryVisible = true"
            >
              历史参考价
            </el-button>
          </div>
          <!-- 商品标签（横向滚动） -->
          <div v-if="productList.length > 0" class="product-tabs">
            <template v-if="filteredProductList.length > 0">
              <el-button
                  v-for="product in filteredProductList"
                  :key="product.id"
                  :class="['product-tab', { active: currentProductId === product.id, 'is-selected': isProductSelected(product.id) }]"
                  :title="product.name"
                  @click="goToProduct(product.id)"
              >
                <span class="tab-name">{{ product.name }}</span>
                <el-icon v-if="isProductSelected(product.id)" class="tab-badge"><Check /></el-icon>
              </el-button>
            </template>
            <span v-else class="empty-search">未找到匹配商品</span>
          </div>

          <!-- 当前商品信息 -->
          <div v-if="currentProduct" class="product-info">
            <el-icon class="product-icon"><Goods /></el-icon>
            <span>{{ currentProduct?.name }}<template v-if="!isDirectInquiry">，需求总量 {{ formatQuantityWithUnit(currentProduct?.totalQuantity, currentProduct?.unit) }}</template></span>
            <span v-if="!isDirectInquiry && getProductPurchasedQuantity(currentProductId) > 0" class="purchased-hint">
          已采购 {{ formatQuantityWithUnit(getProductPurchasedQuantity(currentProductId), currentProduct?.unit) }}，剩余 {{ formatQuantityWithUnit(currentProduct?.totalQuantity - getProductPurchasedQuantity(currentProductId), currentProduct?.unit) }}
        </span>
          </div>

          <!-- AI 评标建议：只呈现推荐位次，写入仍然落到下面的「选中下单」，不另开提交入口 -->
          <AiEvaluationPanel
              v-if="currentProduct"
              :evaluation="aiEvaluation"
              :product-id="currentProductId"
              :generating="aiGenerating"
              :awarded-quote-id="awardedQuoteId"
              :unit="currentProductUnit"
              :editable="!isReadOnly"
              :has-quotes="anyQuoteSubmitted"
              @generate="generateAiEvaluation"
              @dismiss="dismissAiEvaluation"
              @apply="applyAiSuggestion"
          />

          <!-- 报价对比表格 -->
          <el-empty
              v-if="productList.length === 0"
              class="compare-empty"
              description="该询价单暂无可对比的商品，请等待供应商报价"
              :image-size="80"
          />
          <div v-else class="compare-table-wrapper">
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
                  <template v-if="hasProductInQuote(quote.id, currentProductId)">
                    <span class="price">{{ formatUnitPrice(getProductPrice(quote.id, currentProductId)) }}</span>
                  </template>
                  <!-- 供应商未报价时，采购员可直接设定采购价 -->
                  <div v-else-if="!isReadOnly && canAward" class="manual-entry">
                    <el-input-number
                        v-model="manualEntries[`${quote.id}-${currentProductId}`].unitPrice"
                        :min="0" :precision="4" :step="0.1" size="small" style="width: 100px;"
                        placeholder="报价"
                    />
                  </div>
                  <span v-else class="no-product">-</span>
                </td>
              </tr>
              <tr>
                <td class="compare-item">采购价</td>
                <td v-for="quote in getCurrentProductQuotes()" :key="'pp-'+quote.id" :class="['supplier-column', { selected: isQuoteSelected(quote.id) }]">
                  <template v-if="hasProductInQuote(quote.id, currentProductId)">
                    <el-input-number
                        :model-value="getPurchasePrice(quote.id, currentProductId)"
                        @update:model-value="(val: number | undefined) => {
                    const item = quoteList.find((q) => q.id === quote.id)?.items?.find((i) => i.productId === currentProductId)
                    if (item?.id) purchasePrices[String(item.id)] = val ?? item.unitPrice ?? 0
                  }"
                        :min="0" :precision="4" :step="0.1" size="small" style="width: 110px;"
                        :disabled="isReadOnly || !canAward"
                        @focus="initPurchasePrice(quote.id, currentProductId)"
                    />
                  </template>
                  <span v-else>-</span>
                </td>
              </tr>
              <tr>
                <td class="compare-item">采购总价</td>
                <td v-for="quote in getCurrentProductQuotes()" :key="'pt-'+quote.id" :class="['supplier-column', { selected: isQuoteSelected(quote.id) }]">
                  <span class="total">{{ formatMoney(getPurchaseTotal(quote.id, currentProductId)) }}</span>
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
                    <el-icon v-for="i in 5" :key="i" :class="['star', { filled: i <= Math.floor(getSupplierScore(quote.supplierId)) }]"><StarFilled /></el-icon>
                    <span class="score-value">{{ getSupplierScore(quote.supplierId) }}</span>
                  </div>
                </td>
              </tr>
              <tr>
                <td class="compare-item">最大供货量</td>
                <td v-for="quote in getCurrentProductQuotes()" :key="'max-'+quote.id" :class="['supplier-column', { selected: isQuoteSelected(quote.id) }]">
                  <template v-if="hasProductInQuote(quote.id, currentProductId)">
                    <span class="max-supply">{{ getQuoteItemRef(quote.id, currentProductId!).maxSupplyQuantity ?? 0 }}{{ getProductUnit(currentProductId!) }}</span>
                  </template>
                  <span v-else class="no-product">-</span>
                </td>
              </tr>
              <tr>
                <td class="compare-item">实际供货量</td>
                <td v-for="quote in getCurrentProductQuotes()" :key="quote.id" :class="['supplier-column', { selected: isQuoteSelected(quote.id) }]">
                  <div v-if="hasProductInQuote(quote.id, currentProductId) && !isReadOnly && canAward" class="actual-supply-edit">
                    <el-input-number
                        v-model="getQuoteItemRef(quote.id, currentProductId!).actualSupplyQuantity"
                        :min="0"
                        :precision="2"
                        size="small"
                        style="width: 120px"
                        @focus="onActualSupplyQuantityFocus(quote.id, currentProductId!)"
                        @input="(val: number) => onActualSupplyQuantityInput(getQuoteItemRef(quote.id, currentProductId!), val)"
                        @change="(val: number) => onActualSupplyQuantityChange(quote.id, currentProductId!, val)"
                    />
                    <span class="unit-text">{{ getProductUnit(currentProductId!) }}</span>
                  </div>
                  <span v-else-if="hasProductInQuote(quote.id, currentProductId)" class="max-supply">
                  {{ getMaxSupplyQuantity(quote.id, currentProductId!) }}{{ getProductUnit(currentProductId!) }}
                </span>
                  <!-- 供应商未报价时，采购员可直接设定实际供货量 -->
                  <div v-else-if="!isReadOnly && canAward" class="manual-entry">
                    <el-input-number
                        v-model="manualEntries[`${quote.id}-${currentProductId}`].actualSupplyQuantity"
                        :min="0"
                        :precision="2"
                        size="small"
                        style="width: 100px"
                        placeholder="供货量"
                    />
                    <span class="unit-text">{{ getProductUnit(currentProductId!) }}</span>
                  </div>
                  <span v-else class="no-product">-</span>
                </td>
              </tr>
              <tr>
                <td class="compare-item">门店分配</td>
                <td v-for="quote in getCurrentProductQuotes()" :key="quote.id" :class="['supplier-column', { selected: isQuoteSelected(quote.id) }]">
                  <!-- 直接询价模式：显示已分配信息 + 编辑按钮 -->
                  <div v-if="isDirectInquiry" class="store-allocation-cell">
                    <div v-if="getDirectAllocationSummary(quote.id, currentProductId!)" class="allocation-summary">
                      <span class="allocation-count">{{ getDirectAllocationSummary(quote.id, currentProductId!)!.count }}家门店</span>
                      <span class="allocated-total">共 {{ getDirectAllocationSummary(quote.id, currentProductId!)!.total }}{{ getProductUnit(currentProductId!) }}</span>
                    </div>
                    <el-button
                        v-if="!isReadOnly && hasSupplierQuoted(quote.id, currentProductId!) && getMaxSupplyQuantity(quote.id, currentProductId!) > 0"
                        v-permission="'inquiry:award'"
                        type="primary"
                        size="small"
                        @click="directAllocationDialogRef?.open(quote.id, currentProductId!, aiTaskIdFor(quote.id))"
                    >
                      {{ getDirectAllocationSummary(quote.id, currentProductId!) ? '编辑分配' : '门店分配' }}
                    </el-button>
                    <el-tooltip v-if="!isReadOnly && hasSupplierQuoted(quote.id, currentProductId!) && getMaxSupplyQuantity(quote.id, currentProductId!) <= 0" content="实际供货量为0，无法分配门店" placement="top">
                      <el-button type="info" size="small" disabled>门店分配</el-button>
                    </el-tooltip>
                    <span v-if="!hasSupplierQuoted(quote.id, currentProductId!)" class="no-product">-</span>
                  </div>
                  <!-- 原有逻辑 -->
                  <div v-else-if="hasProductInQuote(quote.id, currentProductId)" class="store-allocation-cell">
                    <!-- 如果有门店分配数据，显示汇总信息 -->
                    <div v-if="hasStoreAllocation(quote.id, currentProductId!)" class="allocation-summary">
                      <span class="allocation-count">{{ getStoreAllocationCount(quote.id, currentProductId!) }}家门店</span>
                      <span class="allocated-total">共 {{ getAllocatedTotalFromStores(quote.id, currentProductId!) }}{{ getProductUnit(currentProductId!) }}</span>
                    </div>

                    <!-- 非只读模式且已报价时才显示编辑/自动分配按钮 -->
                    <el-button
                        v-if="!isReadOnly && hasSupplierQuoted(quote.id, currentProductId!) && getMaxSupplyQuantity(quote.id, currentProductId!) > 0"
                        v-permission="'inquiry:award'"
                        type="primary"
                        size="small"
                        @click="storeAllocationDialogRef?.open(quote.id, currentProductId!)"
                    >
                      {{ hasStoreAllocation(quote.id, currentProductId!) ? '编辑分配' : '自动分配' }}
                    </el-button>
                    <el-tooltip v-if="!isReadOnly && hasSupplierQuoted(quote.id, currentProductId!) && getMaxSupplyQuantity(quote.id, currentProductId!) <= 0" content="实际供货量为0，无法分配门店" placement="top">
                      <el-button type="info" size="small" disabled>自动分配</el-button>
                    </el-tooltip>

                    <!-- 没有门店分配且只读模式或未报价时显示横杠 -->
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
                      <el-icon class="material-icon"><Picture /></el-icon>{{ getProductImages(quote.id, currentProductId!)!.length }}张图片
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
                      <el-icon class="material-icon"><VideoCamera /></el-icon>{{ getProductVideos(quote.id, currentProductId!)!.length }}个视频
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
                  <span class="subtotal">{{ formatMoney(getProductSubtotal(quote.id, currentProductId)) }}</span>
                </td>
              </tr>
              <tr>
                <td class="compare-item">操作</td>
                <td v-for="quote in getCurrentProductQuotes()" :key="quote.id" :class="['supplier-column', { selected: isQuoteSelected(quote.id) }]">
                  <template v-if="!isReadOnly">
                    <el-button
                        v-if="!isQuoteSelected(quote.id)"
                        v-permission="'inquiry:award'"
                        type="primary"
                        size="small"
                        @click="selectQuote(quote.id)"
                        :disabled="!hasProductInQuote(quote.id, currentProductId) || !hasSupplierQuoted(quote.id, currentProductId!)"
                    >
                      选中下单
                    </el-button>
                    <el-button
                        v-else-if="isProductWon(quote.id, currentProductId)"
                        v-permission="'inquiry:award'"
                        type="danger"
                        size="small"
                        @click="cancelWonQuote(quote.id)"
                    >
                      取消中标
                    </el-button>
                    <el-button
                        v-else
                        v-permission="'inquiry:award'"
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
          <div v-if="productList.length > 0" class="bottom-bar">
            <div class="selected-summary">
              已选 {{ selectedItems.length }}/{{ productList.length }} 个商品，涉及 {{ selectedSuppliers.length }} 家供应商，合计采购 {{ totalPurchasedQuantity }} 件
            </div>
            <div class="actions" v-if="!isReadOnly">
              <el-button @click="showSelectedSummary = true">查看已选汇总</el-button>
              <el-button
                v-permission.all="['inquiry:award', 'purchaseOrder:create']"
                type="primary"
                @click="validateBeforeConfirm"
                :disabled="selectedItems.length === 0"
              >
                确认生成采购单
              </el-button>
            </div>
          </div>
        </el-tab-pane>

        <!-- Tab2：多维比价报告 -->
        <el-tab-pane label="多维度比价报告" name="report">
          <CompareReportPanel :report="comparisonReport" :loading="reportLoading" :ai-evaluation="aiEvaluation" />
        </el-tab-pane>

      </el-tabs>

    <PriceHistoryDrawer
      v-model="priceHistoryVisible"
      :product-id="currentProductId"
      :product-name="currentProduct?.name || ''"
    />
    </div>

    <el-empty
        v-else-if="inquiry"
        description="该询价单暂无供应商报价，无法对比"
        :image-size="80"
    />

    <SelectedSummaryDialog
      v-model="showSelectedSummary"
      :rows="summaryRows"
      :read-only="isReadOnly"
      :total-quantity="totalPurchasedQuantity"
      :total-amount="totalAmount"
      @remove="removeSelectedItem"
    />

    <!-- 确认生成采购单 -->
    <ConfirmOrderDialog
      v-model="showConfirmDialog"
      :is-direct-inquiry="isDirectInquiry"
      :selected-item-count="selectedItems.length"
      :total-purchased-quantity="totalPurchasedQuantity"
      :store-count="storeCount"
      :total-amount="totalAmount"
      :confirming="confirming"
      :groups="noAllocationGroups"
      :store-list="storeList"
      @confirm="confirmOrder"
      @add-store="addDirectStoreQty"
      @remove-store="removeDirectStoreQtyByItemId"
    />

    <!-- 集采门店分配 -->
    <StoreAllocationDialog
      ref="storeAllocationDialogRef"
      :quote-list="quoteList"
      :product-list="productList"
      :selected-items="selectedItems"
      :save-pending-changes="savePendingChanges"
    />

    <!-- 直接询价门店要货分配 -->
    <DirectAllocationDialog
      ref="directAllocationDialogRef"
      :quote-list="quoteList"
      :product-list="productList"
      :selected-items="selectedItems"
      :direct-store-quantities="directStoreQuantities"
      :store-list="storeList"
      :save-pending-changes="savePendingChanges"
      :fetch-store-list="fetchStoreList"
    />
    <MediaPreviewDialog
      v-model="showMediaPreview"
      :media-type="currentMediaType"
      :media-list="currentMediaList"
    />
  </BaseDialog>
</template>

<script setup lang="ts">
import { ref, computed, watch } from 'vue'
import { Document, TrendCharts, Check, Goods, StarFilled, Picture, VideoCamera } from '@element-plus/icons-vue'
import BaseDialog from '@/components/BaseDialog.vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { inquiryApi, purchaseOrderApi, fileApi, storeApi } from '@/api'
import { useDict } from '@/utils/dict'
import { formatMoney, formatUnitPrice } from '@/utils/format'
import { useUserStore } from '@/store/user'
import CompareReportPanel from './CompareReportPanel.vue'
import PriceHistoryDrawer from './PriceHistoryDrawer.vue'
import SelectedSummaryDialog from './SelectedSummaryDialog.vue'
import MediaPreviewDialog from './MediaPreviewDialog.vue'
import ConfirmOrderDialog from './ConfirmOrderDialog.vue'
import StoreAllocationDialog from './StoreAllocationDialog.vue'
import DirectAllocationDialog from './DirectAllocationDialog.vue'
import AiEvaluationPanel from './AiEvaluationPanel.vue'
import { formatDateParam, getMaxSupplyQuantity as findMaxSupplyQuantity, getProductUnitText, mergeStoreAllocationsByStore } from './quoteCompareHelpers'
import type {
  ComparisonReport,
  AiBidEvaluation,
  AiEvaluationItem,
  DemandItem,
  SummaryRow,
  Quote,
  QuoteItem,
  ProductInfo,
  StoreAllocation,
  StoreOption,
  DirectStoreQty,
  NoAllocationGroup
} from '../types'

const { getDictLabel } = useDict()
const userStore = useUserStore()
// 调价、供货量、门店分配都会写入 inquiry:award 权限下的接口，无权限时不允许编辑
const canAward = computed(() => userStore.hasPermission('inquiry:award'))

/** 数量 + 单位：单位缺失时只显示数量，避免出现「20-」 */
const formatQuantityWithUnit = (quantity?: number, unit?: string) => {
  const label = getDictLabel('product_unit', unit || '')
  return `${quantity ?? 0}${label === '-' ? '' : label}`
}

interface InquiryItem {
  id: number
  inquiryNo: string
  inquiryMode: string
  deadline: string
  status: string
}

const props = defineProps<{ visible: boolean; inquiry: InquiryItem | null }>()
const emit = defineEmits<{ 'update:visible': [value: boolean]; 'success': [] }>()

const loading = ref(false)
const quoteList = ref<Quote[]>([])
const currentProductId = ref<number | null>(null)
// 商品搜索关键字（明细商品较多时按名称/编码过滤）
const productSearchKey = ref('')
const selectedItems = ref<QuoteItem[]>([])
const showSelectedSummary = ref(false)
const showConfirmDialog = ref(false)
const confirming = ref(false)

// 门店分配弹窗组件引用（open 方法由子组件 defineExpose 暴露）
const storeAllocationDialogRef = ref<InstanceType<typeof StoreAllocationDialog> | null>(null)
const directAllocationDialogRef = ref<InstanceType<typeof DirectAllocationDialog> | null>(null)

const purchaseQuantities = ref<Record<string, number>>({})

// 采购价（协商后价格），key = quoteItemId，默认等于报价单价
const purchasePrices = ref<Record<string, number>>({})

// 获取采购价：优先取协商后的价格，否则取报价单价
const getPurchasePrice = (quoteId: number, productId: number | null): number | null => {
  if (!productId) return null
  const quote = quoteList.value.find(q => q.id === quoteId)
  const item = quote?.items?.find(i => i.productId === productId)
  if (!item) return null
  const key = String(item.id) // quoteItemId
  if (purchasePrices.value[key] !== undefined) return purchasePrices.value[key]
  // 默认等于报价单价
  return item.unitPrice ?? null
}

// 初始化采购价（首次查看时）
const initPurchasePrice = (quoteId: number, productId: number | null) => {
  if (!productId) return
  const quote = quoteList.value.find(q => q.id === quoteId)
  const item = quote?.items?.find(i => i.productId === productId)
  if (!item || !item.id) return
  const key = String(item.id)
  if (purchasePrices.value[key] === undefined && item.unitPrice != null) {
    purchasePrices.value[key] = item.unitPrice
  }
}

// 保存已修改的采购价，返回保存失败的明细数；失败项保留在本地状态，便于下次重试
const savePurchasePricesOnClose = async (): Promise<number> => {
  if (!canAward.value) return 0
  if (!props.inquiry) return 0
  const itemMap = new Map<number, QuoteItem>()
  quoteList.value.forEach(quote => {
    quote.items?.forEach(item => {
      if (item?.id) itemMap.set(item.id, item)
    })
  })

  // 与上次已保存的采购价比较，未变更的项不再重复提交
  const priceUpdates: Array<{ quoteItemId: number; purchasePrice: number }> = []
  itemMap.forEach((item, id) => {
    const pp = purchasePrices.value[String(id)]
    if (pp !== undefined && pp !== (item.purchasePrice ?? item.unitPrice)) {
      priceUpdates.push({ quoteItemId: id, purchasePrice: pp })
    }
  })
  if (priceUpdates.length === 0) {
    return 0
  }
  try {
    await inquiryApi.updatePurchasePrice(priceUpdates)
    priceUpdates.forEach(({ quoteItemId, purchasePrice }) => {
      const item = itemMap.get(quoteItemId)
      if (item) item.purchasePrice = purchasePrice
    })
    return 0
  } catch {
    return priceUpdates.length
  }
}

// 保存已修改的实际供货量，返回保存失败的明细数；失败项保留在本地状态，便于下次重试
const saveActualSupplyQuantityOnClose = async (): Promise<number> => {
  if (!canAward.value) return 0
  // 清除所有待执行的自动保存定时器（输入防抖期间遗留的）
  actualSupplyAutoSaveTimers.value.forEach((timer) => {
    clearTimeout(timer)
  })
  actualSupplyAutoSaveTimers.value.clear()

  // 从本地 quoteList 扫描所有项，对比基线值，只收集真正变更过的项
  const changedItems: Array<[number, number]> = []
  quoteList.value.forEach(quote => {
    quote.items?.forEach(item => {
      if (item?.id == null || item.actualSupplyQuantity == null || isNaN(item.actualSupplyQuantity)) return
      const key = `${quote.id}-${item.productId}`
      const baseline = actualSupplyOriginalValues.value.get(key)
      // 基线未记录 或 与基线相等（带微小浮点容差）→ 未变更，跳过
      if (baseline != null && Math.abs(Number(item.actualSupplyQuantity) - baseline) <= 0.0001) {
        return
      }
      changedItems.push([item.id, Number(item.actualSupplyQuantity)])
    })
  })

  // 合并 pendingMap 中手动记录的变更（防抖保存可能漏下某些用户输入）
  pendingActualSupplyUpdates.value.forEach((val, id) => {
    if (id == null || val == null || isNaN(val)) return
    if (!changedItems.some(([qid]) => qid === id)) {
      changedItems.push([id, Number(val)])
    }
  })

  if (changedItems.length === 0) {
    pendingActualSupplyUpdates.value.clear()
    return 0
  }

  // 并行提交所有变更，避免串行 await 耗时；单条失败不影响其余明细
  const failedIds = new Set<number>()
  await Promise.all(changedItems.map(async ([quoteItemId, actualSupplyQuantity]) => {
    try {
      await inquiryApi.updateActualSupplyQuantity(quoteItemId, actualSupplyQuantity)
    } catch {
      failedIds.add(quoteItemId)
    }
  }))

  // 仅推进保存成功项的基线值，失败项下次仍会被识别为待保存
  quoteList.value.forEach(quote => {
    quote.items?.forEach(item => {
      if (item?.id == null || failedIds.has(item.id)) return
      const key = `${quote.id}-${item.productId}`
      if (actualSupplyOriginalValues.value.has(key)) {
        actualSupplyOriginalValues.value.set(key, item.actualSupplyQuantity ?? item.maxSupplyQuantity ?? 0)
      }
    })
  })
  Array.from(pendingActualSupplyUpdates.value.keys()).forEach(id => {
    if (id != null && !failedIds.has(id)) {
      pendingActualSupplyUpdates.value.delete(id)
    }
  })
  return failedIds.size
}

const productList = computed<ProductInfo[]>(() => {
  const products = new Map<number, ProductInfo>()
  quoteList.value.forEach(quote => {
    quote.items?.forEach(item => {
      // 过滤联表产生的空明细（供应商尚未报价时无商品信息）
      if (!item || item.productId == null) return
      const existing = products.get(item.productId)
      if (existing) {
        // 各供应商明细承载同一份需求，总量取单份而非累加
        existing.totalQuantity = Math.max(existing.totalQuantity, item.quantity || 0)
      } else {
        products.set(item.productId, {
          id: item.productId,
          name: item.productName,
          productCode: item.productCode,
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
  if (isDirectInquiry.value) {
    // 直接询价模式：从门店要货数量计算总金额（使用采购价）
    return directStoreQuantities.value.reduce((sum, sq) => {
      const item = selectedItems.value.find(i => i.id === sq.quoteItemId)
      const pp = item ? (purchasePrices.value[String(item.id)] ?? item.unitPrice ?? 0) : 0
      return sum + (sq.quantity || 0) * pp
    }, 0)
  }
  return selectedItems.value.reduce((sum, item) => {
    const pp = purchasePrices.value[String(item.id)] ?? item.unitPrice ?? 0
    const qty = item.purchaseQuantity || item.quantity || 0
    return sum + pp * qty
  }, 0)
})

const totalPurchasedQuantity = computed(() => {
  if (isDirectInquiry.value) {
    // 直接询价模式：从门店要货数量计算采购总量
    return directStoreQuantities.value.reduce((sum, sq) => sum + (sq.quantity || 0), 0)
  }
  return selectedItems.value.reduce((sum, item) => sum + getSelectedPurchasedQuantity(item), 0)
})

// 计算涉及的门店数量
const storeCount = computed(() => {
  if (isDirectInquiry.value) {
    // 直接询价模式：从门店要货数量计算涉及门店数
    const storeIds = new Set<number>()
    directStoreQuantities.value.forEach(sq => {
      if (sq.storeId) {
        storeIds.add(sq.storeId)
      }
    })
    return storeIds.size
  }
  const storeIds = new Set<number>()
  selectedItems.value.forEach(item => {
    if (item.storeAllocations && Array.isArray(item.storeAllocations)) {
      item.storeAllocations.forEach((alloc: StoreAllocation) => {
        if (alloc.storeId) {
          storeIds.add(alloc.storeId)
        }
      })
    }
  })
  return storeIds.size
})

const isReadOnly = computed(() => {
  const status = String(props.inquiry?.status || '')
  return status === '3' || status === '4'
})

// 直接询价模式（inquiryMode = '2'）
const isDirectInquiry = computed(() => {
  return String(props.inquiry?.inquiryMode || '') === '2'
})

// 直接询价：门店要货数量输入表
const directStoreQuantities = ref<DirectStoreQty[]>([])
const storeList = ref<StoreOption[]>([])
const storeListLoading = ref(false)

const fetchStoreList = async () => {
  if (storeList.value.length > 0) return
  storeListLoading.value = true
  try {
    const res = (await storeApi.getList({ pageNum: 1, pageSize: 100, status: 0 })) as { records?: StoreOption[] }
    storeList.value = res.records || []
  } catch (e) {
    storeList.value = []
  } finally {
    storeListLoading.value = false
  }
}

const getDirectStoreQuantities = (quoteItemId: number) => {
  return directStoreQuantities.value.filter(sq => sq.quoteItemId === quoteItemId)
}

const addDirectStoreQty = (quoteItemId: number) => {
  directStoreQuantities.value.push({
    quoteItemId,
    storeId: null,
    quantity: 0
  })
}

// 按quoteItemId删除指定索引的门店要货数量
const removeDirectStoreQtyByItemId = (quoteItemId: number, index: number) => {
  const sqs = directStoreQuantities.value.filter(sq => sq.quoteItemId === quoteItemId)
  if (sqs[index]) {
    const globalIndex = directStoreQuantities.value.indexOf(sqs[index])
    directStoreQuantities.value.splice(globalIndex, 1)
  }
}

// 筛选出没有门店分配的选中商品（跳过门店分配弹窗直接选中的，需在确认弹窗中填写）
const selectedItemsWithoutAllocation = computed(() => {
  if (!isDirectInquiry.value) return []
  return selectedItems.value.filter(item => !item.storeAllocations || item.storeAllocations.length === 0)
})

const getDirectStoreTotal = (quoteItemId: number) => {
  return getDirectStoreQuantities(quoteItemId).reduce((sum, sq) => sum + (sq.quantity || 0), 0)
}

/** 确认下单弹窗的商品分组：尚无门店分配的选中商品（行对象为 directStoreQuantities 引用，弹窗内编辑直接生效） */
const noAllocationGroups = computed<NoAllocationGroup[]>(() =>
  selectedItemsWithoutAllocation.value.map(item => ({
    itemId: item.id,
    productName: item.productName,
    supplierName: getSupplierName(item.quoteId),
    price: purchasePrices.value[String(item.id)] ?? item.unitPrice ?? 0,
    unit: getProductUnit(item.productId),
    maxSupply: item.actualSupplyQuantity ?? item.maxSupplyQuantity ?? 0,
    rows: directStoreQuantities.value.filter(sq => sq.quoteItemId === item.id)
  }))
)

// 直接询价模式：获取门店分配汇总信息
const getDirectAllocationSummary = (quoteId: number, productId: number) => {
  const quote = quoteList.value.find(q => q.id === quoteId)
  const item = quote?.items?.find(i => i.productId === productId)
  if (!item) return null
  const sqs = getDirectStoreQuantities(item.id)
  if (sqs.length === 0) return null
  const total = sqs.reduce((sum, sq) => sum + (sq.quantity || 0), 0)
  return { count: sqs.length, total }
}


// 核心修改1：获取当前商品有记录的供应商列表（包含未报价的）
const getCurrentProductQuotes = () => {
  if (!currentProductId.value) return []
  return quoteList.value.filter(quote =>
      quote.items?.some(item => item.productId === currentProductId.value)
  )
}

// 核心修改2：只要有该商品的记录就返回true（不要求unitPrice不为null）
const hasProductInQuote = (quoteId: number, productId: number | null) => {
  const quote = quoteList.value.find(q => q.id === quoteId)
  return quote?.items?.some(item => item.productId === productId)
}

// 判断供应商是否已报价（有单价才算报价）
const hasSupplierQuoted = (quoteId: number, productId: number) => {
  const quote = quoteList.value.find(q => q.id === quoteId)
  const item = quote?.items?.find(i => i.productId === productId)
  // 供应商报过价、或采购员设定了采购价，都视为可分配门店
  const unitPrice = item?.unitPrice ?? 0
  const purchasePrice = item?.id ? (purchasePrices.value[String(item.id)] ?? item?.purchasePrice ?? 0) : 0
  return unitPrice > 0 || purchasePrice > 0
}

/** 实际供货量（优先）→ 最大供货量 → 0（数据源为壳的 quoteList） */
const getMaxSupplyQuantity = (quoteId: number, productId: number) =>
    findMaxSupplyQuantity(quoteList.value, quoteId, productId)

// 获取报价明细的响应式引用（用于 v-model 绑定）
const getQuoteItemRef = (quoteId: number, productId: number): Partial<QuoteItem> => {
  const quote = quoteList.value.find(q => q.id === quoteId)
  return quote?.items?.find(i => i.productId === productId) || {}
}

// 实际供货量输入时记录待保存项，并防抖自动保存到后台
const pendingActualSupplyUpdates = ref<Map<number, number>>(new Map())
const actualSupplyAutoSaveTimers = ref<Map<number, ReturnType<typeof setTimeout>>>(new Map())
const actualSupplyOriginalValues = ref<Map<string, number>>(new Map())

const saveActualSupplyQuantityToBackend = async (quoteItemId: number, actualSupplyQuantity: number) => {
  if (quoteItemId == null || actualSupplyQuantity == null || isNaN(actualSupplyQuantity)) return
  try {
    await inquiryApi.updateActualSupplyQuantity(quoteItemId, actualSupplyQuantity)
  } catch {
    // 静默：防抖自动保存失败由关闭弹窗时的统一提交兜底
  }
}

const onActualSupplyQuantityFocus = (quoteId: number, productId: number) => {
  const item = getQuoteItemRef(quoteId, productId)
  if (item?.id != null) {
    actualSupplyOriginalValues.value.set(`${quoteId}-${productId}`, item.actualSupplyQuantity ?? item.maxSupplyQuantity ?? 0)
  }
}

const onActualSupplyQuantityInput = (item: Partial<QuoteItem>, val: number) => {
  const itemId = item?.id
  if (itemId && val != null && !isNaN(val)) {
    pendingActualSupplyUpdates.value.set(itemId, val)
    // 清除该 quoteItemId 的已有定时器
    const existingTimer = actualSupplyAutoSaveTimers.value.get(itemId)
    if (existingTimer) clearTimeout(existingTimer)
    // 500ms 防抖后自动保存到后台
    const timer = setTimeout(() => {
      saveActualSupplyQuantityToBackend(itemId, val)
      actualSupplyAutoSaveTimers.value.delete(itemId)
    }, 500)
    actualSupplyAutoSaveTimers.value.set(itemId, timer)
  }
}

// 实际供货量最终变更（失焦/回车）时，若已分配门店总量超过新值则触发重新分配
const onActualSupplyQuantityChange = async (quoteId: number, productId: number, val: number) => {
  const quote = quoteList.value.find(q => q.id === quoteId)
  const item = quote?.items?.find(i => i.productId === productId)
  if (!item || item.id == null) return

  const key = `${quoteId}-${productId}`
  const originalValue = actualSupplyOriginalValues.value.get(key)

  // 先触发输入逻辑，确保最新值已记录并保存
  onActualSupplyQuantityInput(item, val)

  // 解析门店分配
  let storeAllocations: StoreAllocation[] = []
  if (item.storeAllocations) {
    storeAllocations = typeof item.storeAllocations === 'string'
        ? JSON.parse(item.storeAllocations)
        : JSON.parse(JSON.stringify(item.storeAllocations))
  }
  if (!Array.isArray(storeAllocations) || storeAllocations.length === 0) return

  // 计算已分配总量
  const totalAllocated = storeAllocations.reduce((sum, alloc) => sum + (alloc.quantity || 0), 0)
  if (totalAllocated <= val + 0.01) return

  // 已分配总量超过新的实际供货量，需要重新分配
  try {
    await ElMessageBox.confirm(
        `当前门店分配总量 ${totalAllocated.toFixed(2)} 超过新的实际供货量 ${val.toFixed(2)}，是否按比例重新分配？`,
        '实际供货量变更',
        { confirmButtonText: '重新分配', cancelButtonText: '取消', type: 'warning' }
    )
  } catch {
    // 用户取消：恢复原值
    item.actualSupplyQuantity = originalValue ?? item.maxSupplyQuantity ?? 0
    onActualSupplyQuantityInput(item, item.actualSupplyQuantity)
    actualSupplyOriginalValues.value.delete(key)
    return
  }

  // 按比例缩减各门店分配量
  const ratio = val / totalAllocated
  const newAllocations = storeAllocations.map(alloc => ({
    ...alloc,
    quantity: Math.floor((alloc.quantity || 0) * ratio * 100) / 100
  }))

  // 处理四舍五入后的余数：从第一个门店补足或削减
  let newTotal = newAllocations.reduce((sum, alloc) => sum + alloc.quantity, 0)
  const diff = parseFloat((val - newTotal).toFixed(2))
  if (Math.abs(diff) > 0.001 && newAllocations.length > 0) {
    newAllocations[0].quantity = parseFloat((newAllocations[0].quantity + diff).toFixed(2))
  }

  item.storeAllocations = JSON.parse(JSON.stringify(newAllocations))

  // 保存到后台
  try {
    await inquiryApi.updateQuoteItemStoreAllocation({
      quoteItemId: item.id,
      storeAllocations: newAllocations
    })
    ElMessage.success('门店分配已按新的实际供货量重新分配')
  } catch (e) {
    // 错误提示由 request 拦截器统一弹出，页面不再重复 toast
  }

  actualSupplyOriginalValues.value.delete(key)
}

// 采购员设定采购价和实际供货量（供应商未报价时也可直接设定）
const manualEntries = ref<Record<string, { unitPrice: number; actualSupplyQuantity: number }>>({})
const pendingManualEntries = ref<Map<string, { supplierId: number; productId: number; unitPrice: number; actualSupplyQuantity: number }>>(new Map())

const initManualEntry = (quoteId: number, productId: number) => {
  const key = `${quoteId}-${productId}`
  if (!manualEntries.value[key]) {
    manualEntries.value[key] = { unitPrice: 0, actualSupplyQuantity: 0 }
  }
}

// 监听手动录入变更
watch(
    () => manualEntries.value,
    (val) => {
      if (!props.inquiry) return
      for (const [key, entry] of Object.entries(val)) {
        const [quoteIdStr, productIdStr] = key.split('-')
        const quoteId = parseInt(quoteIdStr)
        const productId = parseInt(productIdStr)
        if (entry.unitPrice > 0 && entry.actualSupplyQuantity > 0) {
          const quote = quoteList.value.find(q => q.id === quoteId)
          if (quote) {
            // 同步更新本地 quote_item，使门店分配等逻辑能立即生效
            const item = quote.items?.find(i => i.productId === productId)
            if (item) {
              item.unitPrice = entry.unitPrice
              item.actualSupplyQuantity = entry.actualSupplyQuantity
              item.maxSupplyQuantity = entry.actualSupplyQuantity
            }
            pendingManualEntries.value.set(key, {
              supplierId: quote.supplierId,
              productId,
              unitPrice: entry.unitPrice,
              actualSupplyQuantity: entry.actualSupplyQuantity
            })
          }
        }
      }
    },
    { deep: true }
)

// 保存采购员设定的采购价和供货量，返回保存失败的明细数；失败项保留待重试
const saveManualEntriesOnClose = async (): Promise<number> => {
  if (!canAward.value) return 0
  if (pendingManualEntries.value.size === 0 || !props.inquiry) return 0
  const entries = Array.from(pendingManualEntries.value.entries())
  const failedKeys: string[] = []
  for (const [key, entry] of entries) {
    try {
      await inquiryApi.manualSetQuoteItemPrice({
        inquiryId: props.inquiry.id,
        supplierId: entry.supplierId,
        productId: entry.productId,
        unitPrice: entry.unitPrice,
        actualSupplyQuantity: entry.actualSupplyQuantity
      })
    } catch {
      failedKeys.push(key)
    }
  }
  failedKeys.forEach(key => pendingManualEntries.value.delete(key))
  return failedKeys.length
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

/**
 * 一条已选明细的实际采购量
 *
 * 采购单明细数量是按 quote_item.store_allocations 生成的，所以这里必须以当前门店
 * 分配合计为准；只有完全没有分配时才回退到 purchaseQuantity。
 * 否则改完门店分配或实际供货量（会按比例重算分配）后，页面上的
 * 「合计采购 / 已采购 / 剩余」还停在选中下单那一刻的旧值，和采购单对不上。
 */
const getSelectedPurchasedQuantity = (item: QuoteItem) => {
  const allocatedTotal = getAllocatedTotalFromStores(item.quoteId, item.productId)
  if (allocatedTotal > 0) return allocatedTotal
  return item.purchaseQuantity || item.quantity || 0
}

const getProductPurchasedQuantity = (productId: number | null) => {
  if (!productId) return 0
  return selectedItems.value
      .filter(item => item.productId === productId)
      .reduce((sum, item) => sum + getSelectedPurchasedQuantity(item), 0)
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
  const item = quote?.items?.find(item => item.productId === productId)
  if (!item?.warranty) return undefined
  return  getDictLabel('warranty_plan', item.warranty)
}

const getProductTotal = (quoteId: number, productId: number | null) => {
  const quote = quoteList.value.find(q => q.id === quoteId)
  return quote?.items?.find(item => item.productId === productId)?.subtotal
}

// 采购总价 = 采购价 × 数量
const getPurchaseTotal = (quoteId: number, productId: number | null) => {
  const quote = quoteList.value.find(q => q.id === quoteId)
  const item = quote?.items?.find(i => i.productId === productId)
  if (!item) return null
  const pp = purchasePrices.value[String(item.id)] ?? item.unitPrice ?? 0
  // 数量口径与表格里的采购数量保持一致：优先进店分配合计，没有分配才回退采购量
  const allocatedTotal = productId ? getAllocatedTotalFromStores(quoteId, productId) : 0
  const qty = allocatedTotal > 0 ? allocatedTotal : (item.purchaseQuantity || item.quantity || 0)
  return pp * qty
}

const isProductWon = (quoteId: number, productId: number | null) => {
  const quote = quoteList.value.find(q => q.id === quoteId)
  // 报价明细中标状态为 3-已中标（与后端 StatusEnum.QuoteStatus.WON 一致）
  return quote?.items?.some(item =>
      item.productId === productId && item.status === '3'
  )
}

const isQuoteSelected = (quoteId: number) => {
  return selectedItems.value.some(item => item.quoteId === quoteId && item.productId === currentProductId.value) ||
      isProductWon(quoteId, currentProductId.value)
}

// 商品搜索过滤：按名称/编码实时过滤
const filteredProductList = computed<ProductInfo[]>(() => {
  const key = productSearchKey.value.trim().toLowerCase()
  if (!key) return productList.value
  return productList.value.filter(p =>
      (p.name || '').toLowerCase().includes(key) ||
      (p.productCode || '').toLowerCase().includes(key)
  )
})

const isProductSelected = (productId: number) => {
  return selectedItems.value.some(item => item.productId === productId)
}

// 已选商品数量
const selectedProductCount = computed(() => {
  const ids = new Set(selectedItems.value.map(item => item.productId))
  return ids.size
})

// 当前商品在过滤列表中的索引
const currentFilteredIndex = computed(() => {
  return filteredProductList.value.findIndex(p => p.id === currentProductId.value)
})

const prevProductId = computed<number | null>(() => {
  const idx = currentFilteredIndex.value
  if (idx <= 0) return null
  return filteredProductList.value[idx - 1].id
})

const nextProductId = computed<number | null>(() => {
  const idx = currentFilteredIndex.value
  if (idx < 0 || idx >= filteredProductList.value.length - 1) return null
  return filteredProductList.value[idx + 1].id
})

const goToProduct = (productId: number) => {
  currentProductId.value = productId
}

const goToPrevProduct = () => {
  if (prevProductId.value) currentProductId.value = prevProductId.value
}

const goToNextProduct = () => {
  if (nextProductId.value) currentProductId.value = nextProductId.value
}

// 定位到下一个未选供应商的商品（明细较多时快速推进下单进度）
const goToNextUnselected = () => {
  const list = filteredProductList.value
  if (list.length === 0) {
    ElMessage.info('未找到可定位的商品')
    return
  }
  const startIdx = currentFilteredIndex.value >= 0 ? currentFilteredIndex.value + 1 : 0
  for (let i = startIdx; i < list.length; i++) {
    if (!isProductSelected(list[i].id)) {
      currentProductId.value = list[i].id
      return
    }
  }
  for (let i = 0; i < startIdx && i < list.length; i++) {
    if (!isProductSelected(list[i].id)) {
      currentProductId.value = list[i].id
      return
    }
  }
  ElMessage.success('所有商品均已选择供应商')
}

// 搜索结果变化时，若当前商品不在结果中，自动选中第一个
watch(filteredProductList, (list) => {
  if (list.length > 0 && !list.some(p => p.id === currentProductId.value)) {
    currentProductId.value = list[0].id
  }
})

const getProductName = (productId: number) => {
  return productList.value.find(p => p.id === productId)?.name || '未知商品'
}

const getProductUnit = (productId: number) => getProductUnitText(getDictLabel, productList.value, productId)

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

// 媒体预览：先批量换取预览 URL，再交给 MediaPreviewDialog 展示
const showMediaPreview = ref(false)
const currentMediaList = ref<string[]>([])
const currentMediaType = ref<'image' | 'video'>('image')

const previewMedia = async (type: 'image' | 'video', fileIds: number[]) => {
  currentMediaType.value = type
  currentMediaList.value = []
  try {
    for (const fileId of fileIds) {
      const res = (await fileApi.getFilePreviewUrl(fileId)) as string
      currentMediaList.value.push(res)
    }
    if (currentMediaList.value.length > 0) {
      showMediaPreview.value = true
    } else {
      ElMessage.warning('未找到可预览的媒体文件')
    }
  } catch {
    // 错误提示由 request 拦截器统一弹出，页面不再重复 toast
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

// 保存所有待保存的修改（采购价、实际供货量、手动录入），任一项失败时返回 false
const savePendingChanges = async (): Promise<boolean> => {
  const priceFailures = await savePurchasePricesOnClose()
  const quantityFailures = await saveActualSupplyQuantityOnClose()
  const manualFailures = await saveManualEntriesOnClose()
  const failures = priceFailures + quantityFailures + manualFailures
  if (failures > 0) {
    ElMessage.error(`${failures} 项修改保存失败，已保留未保存内容，请重试`)
    return false
  }
  return true
}

const selectQuote = async (quoteId: number) => {
  // 先保存采购价和实际供货量的修改，保存失败时中止本次选择，避免按过期数据下单
  if (!await savePendingChanges()) {
    return
  }

  const quote = quoteList.value.find(q => q.id === quoteId)
  const item = quote?.items?.find(item => item.productId === currentProductId.value)
  if (quote && item) {
    // 实际供货量为0时不允许选中下单
    const maxSupply = item.actualSupplyQuantity ?? item.maxSupplyQuantity ?? 0
    if (maxSupply <= 0) {
      ElMessage.warning(`该商品实际供货量为0，无法选中下单`)
      return
    }

    // 直接询价模式
    if (isDirectInquiry.value) {
      // 如果已选中，提示是否重新编辑
      const existingIndex = selectedItems.value.findIndex(
          i => i.quoteId === quoteId && i.productId === currentProductId.value
      )
      if (existingIndex >= 0) {
        ElMessageBox.confirm(
            `该商品已选中，是否重新编辑门店要货数量？`,
            '提示',
            { confirmButtonText: '重新编辑', cancelButtonText: '取消', type: 'warning' }
        ).then(() => {
          directAllocationDialogRef.value?.open(quoteId, currentProductId.value!, aiTaskIdFor(quoteId))
        }).catch(() => {})
        return
      }

      // 先查询是否有门店要货汇总数据
      let demandItems: DemandItem[] = []
      try {
        const todayStr = formatDateParam(new Date())
        const res = (await inquiryApi.getDemandItems(item.id, todayStr, todayStr)) as DemandItem[]
        demandItems = res || []
      } catch {
        demandItems = []
      }

      if (demandItems.length > 0) {
        // 有门店要货：打开门店分配弹窗
        directAllocationDialogRef.value?.open(quoteId, currentProductId.value!, aiTaskIdFor(quoteId))
      } else {
        // 无门店要货：提示用户，确认后直接选中（在确认弹窗中填写门店数量）
        try {
          await ElMessageBox.confirm(
              `该商品暂无门店要货汇总数据，是否直接选中？\n可在确认生成采购单时再填写门店要货数量。`,
              '提示',
              { confirmButtonText: '确认选中', cancelButtonText: '取消', type: 'warning' }
          )
          // 用户确认：直接选中，不打开门店分配弹窗
          const selectedItem = {
            ...item,
            purchaseQuantity: 0,
            maxSupplyQuantity: item.maxSupplyQuantity,
            storeAllocations: []
          }
          selectedItem.subtotal = 0
          selectedItems.value.push(selectedItem)

          try {
            await inquiryApi.selectQuote({
              quoteId: quoteId,
              productId: currentProductId.value!,
              purchaseQuantity: 0,
              aiTaskId: aiTaskIdFor(quoteId)
            })
            item.status = '3'
          } catch {
            const pushedIndex = selectedItems.value.findIndex(
                i => i.quoteId === quoteId && i.productId === currentProductId.value
            )
            if (pushedIndex >= 0) {
              selectedItems.value.splice(pushedIndex, 1)
            }
            ElMessage.error('选择报价失败，请重试')
            return
          }

          ElMessage.success(`已选择 ${quote.supplierName} 的报价，请在确认生成采购单时填写门店要货数量`)
        } catch {
          // 用户取消
        }
      }
      return
    }

    let storeAllocations = item.storeAllocations
    if (typeof storeAllocations === 'string' && storeAllocations) {
      try {
        storeAllocations = JSON.parse(storeAllocations)
      } catch (e) {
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
        storeAllocationDialogRef.value?.open(quoteId, currentProductId.value!)
      }).catch(() => {})
      return
    }

    let purchaseQty = storeAllocations.reduce((sum: number, alloc) => sum + (alloc.quantity || 0), 0)

    const existingIndex = selectedItems.value.findIndex(
        i => i.quoteId === quoteId && i.productId === currentProductId.value
    )
    const previousItem = existingIndex >= 0 ? selectedItems.value[existingIndex] : null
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
        purchaseQuantity: purchaseQty,
        aiTaskId: aiTaskIdFor(quoteId)
      })
      // 后端已置为中标，本地同步状态，否则按钮会停留在“取消选择”（只改前端）
      item.status = '3'
    } catch {
      const pushedIndex = selectedItems.value.findIndex(
          i => i.quoteId === quoteId && i.productId === currentProductId.value
      )
      if (pushedIndex >= 0) {
        selectedItems.value.splice(pushedIndex, 1)
      }
      if (previousItem) {
        selectedItems.value.splice(Math.min(existingIndex, selectedItems.value.length), 0, previousItem)
      }
      ElMessage.error('选择报价失败，请重试')
      return
    }

    ElMessage.success(`已选择 ${quote.supplierName} 的报价，采购数量 ${formatQuantityWithUnit(purchaseQty, item.unit)}`)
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

    // 检测是否有其他供应商分配了同一商品
    const otherSuppliersForSameProduct = selectedItems.value.filter(
        item => item.productId === currentProductId.value && item.quoteId !== quoteId
    )

    selectedItems.value.splice(index, 1)

    // 如果有其他供应商，提示是否调整他们的分配量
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
        storeAllocationDialogRef.value?.open(firstOtherSupplier.quoteId, currentProductId.value!)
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

    // 记录取消前的分配量，用于后续提示
    const wonItem = selectedItems.value.find(item => item.quoteId === quoteId && item.productId === currentProductId.value)
    const cancelledQuantity = wonItem?.purchaseQuantity || wonItem?.quantity || 0

    await inquiryApi.cancelQuoteSelection({
      quoteId: quoteId,
      productId: currentProductId.value!
    })

    ElMessage.success('取消中标成功')
    await fetchQuoteComparison()

    // 取消成功后，检测是否有其他供应商可以调整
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
            storeAllocationDialogRef.value?.open(firstOtherSupplier.quoteId, currentProductId.value!)
          }).catch(() => {})
        }, 500)
      }
    }
  } catch (error) {
    if (error !== 'cancel') {
    }
  }
}
// 获取供货量上限：优先从 quoteList 实时数据读取（selectedItems 是选中时的快照，可能过期或缺字段）
const getLiveSupplyLimit = (item: QuoteItem) => {
  const quote = quoteList.value.find(q => q.id === item.quoteId)
  const liveItem = quote?.items?.find(i => i.productId === item.productId)
  return liveItem?.actualSupplyQuantity ?? liveItem?.maxSupplyQuantity
      ?? item.actualSupplyQuantity ?? item.maxSupplyQuantity ?? 0
}

// 确认生成采购单前的校验：门店分配总量不能超过实际供货量
const validateBeforeConfirm = () => {
  for (const item of selectedItems.value) {
    const maxSupply = getLiveSupplyLimit(item)
    if (maxSupply <= 0) {
      ElMessage.warning(`商品「${item.productName}」实际供货量为0，无法下单`)
      return
    }
    // 计算门店分配总量
    let totalQty = 0
    if (isDirectInquiry.value) {
      totalQty = getDirectStoreTotal(item.id)
    } else {
      if (item.storeAllocations && Array.isArray(item.storeAllocations)) {
        totalQty = item.storeAllocations.reduce((sum: number, alloc) => sum + (alloc.quantity || 0), 0)
      } else {
        totalQty = item.purchaseQuantity || item.quantity || 0
      }
    }
    if (totalQty > maxSupply) {
      ElMessage.warning(`商品「${item.productName}」（供应商: ${getSupplierName(item.quoteId)}）的门店分配总量 ${totalQty.toFixed(2)} 超过实际供货量 ${maxSupply}`)
      return
    }
  }
  showConfirmDialog.value = true
}

/** 确认下单：按确认弹窗返回的配送模式/越库标识，走直接询价或集采两条建单路径 */
const confirmOrder = async ({ deliveryMode, crossDock }: { deliveryMode: number; crossDock: boolean }) => {
  try {
    // 直接询价模式：校验门店要货数量并调用 createFromDirectInquiry
    if (isDirectInquiry.value) {
      const validStoreQuantities: Array<{ quoteItemId: number; storeId: number; quantity: number; purchasePrice: number }> = []
      for (const item of selectedItems.value) {
        const sqs = getDirectStoreQuantities(item.id)
        if (sqs.length === 0) {
          ElMessage.warning(`商品「${item.productName}」未填写门店要货数量`)
          return
        }
        // 校验门店要货总数不超过实际供货量
        const totalQty = getDirectStoreTotal(item.id)
        const maxSupply = item.actualSupplyQuantity ?? item.maxSupplyQuantity ?? 0
        if (maxSupply > 0 && totalQty > maxSupply) {
          ElMessage.warning(`商品「${item.productName}」（供应商: ${getSupplierName(item.quoteId)}）的要货总数 ${totalQty.toFixed(2)} 超过实际供货量 ${maxSupply}`)
          return
        }
        for (const sq of sqs) {
          if (!sq.storeId) {
            ElMessage.warning(`商品「${item.productName}」有未选择门店的记录`)
            return
          }
          if (!sq.quantity || sq.quantity <= 0) {
            ElMessage.warning(`商品「${item.productName}」有数量为0的记录`)
            return
          }
          validStoreQuantities.push({
            quoteItemId: item.id,
            storeId: sq.storeId,
            quantity: sq.quantity,
            purchasePrice: purchasePrices.value[String(item.id)] ?? item.unitPrice ?? 0
          })
        }
      }

      // 计算直接询价模式下的总金额（使用采购价）
      const directTotalAmount = validStoreQuantities.reduce((sum, sq) => {
        return sum + sq.quantity * (sq.purchasePrice || 0)
      }, 0)

      const directStoreCount = new Set(validStoreQuantities.map(sq => sq.storeId)).size

      await ElMessageBox.confirm(
          `确定要生成采购单吗？\n\n` +
          `配送模式：${deliveryMode === 1 ? '集采集配' : '直配'}\n` +
          (deliveryMode === 1 ? `作业方式：${crossDock ? '越库分拣' : '传统入库'}\n` : '') +
          `共 ${selectedItems.value.length} 个商品\n` +
          `合计金额 ¥${directTotalAmount.toFixed(2)}\n` +
          `涉及门店 ${directStoreCount} 家`,
          '确认下单',
          { type: 'warning' }
      )

      confirming.value = true

      // 采购价随建单一并提交，由后端在同一事务内落库
      const directPriceUpdates = selectedItems.value
          .filter(item => purchasePrices.value[String(item.id)] !== undefined && purchasePrices.value[String(item.id)] !== item.unitPrice)
          .map(item => ({
            quoteItemId: item.id,
            purchasePrice: purchasePrices.value[String(item.id)]
          }))

      await purchaseOrderApi.createFromDirectInquiry({
        inquiryId: props.inquiry!.id,
        deliveryMode,
        crossDock: crossDock ? 1 : 0,
        storeQuantities: validStoreQuantities,
        priceUpdates: directPriceUpdates
      })

      ElMessage.success('采购单生成成功')
      showConfirmDialog.value = false
      emit('success')
      emit('update:visible', false)
      return
    }

    await ElMessageBox.confirm(
        `确定要生成采购单吗？\n\n` +
        `配送模式：${deliveryMode === 1 ? '集采集配' : '直配'}\n` +
        (deliveryMode === 1 ? `作业方式：${crossDock ? '越库分拣' : '传统入库'}\n` : '') +
        `共 ${selectedItems.value.length} 个商品\n` +
        `合计金额 ¥${totalAmount.value.toFixed(2)}\n` +
        `涉及门店 ${storeCount.value} 家`,
        '确认下单',
        { type: 'warning' }
    )

    confirming.value = true

    // 采购价随建单一并提交，由后端在同一事务内落库
    const priceUpdates = selectedItems.value
        .filter(item => purchasePrices.value[String(item.id)] !== undefined && purchasePrices.value[String(item.id)] !== item.unitPrice)
        .map(item => ({
          quoteItemId: item.id,
          purchasePrice: purchasePrices.value[String(item.id)]
        }))

    // 集采建单接口不接收配送模式/越库标识，后端固定按 0 处理
    await purchaseOrderApi.create({
      inquiryId: props.inquiry?.id,
      priceUpdates
    })

    ElMessage.success('采购单生成成功')
    showConfirmDialog.value = false  // 重置确认弹窗状态
    emit('success')
    emit('update:visible', false)
  } catch (error) {
    if (error !== 'cancel') {
    }
  } finally {
    confirming.value = false
  }
}

// 多维度比价报告 & 历史价格
const activeCompareTab = ref('compare')

// 多维比价报告：首次切到报表 tab 时按需加载
const reportLoading = ref(false)
const comparisonReport = ref<ComparisonReport | null>(null)

/** 首次切到"多维度比价报告"时拉取报表数据 */
const handleCompareTabChange = async (tab: string) => {
  if (tab === 'report' && !comparisonReport.value && props.inquiry) {
    reportLoading.value = true
    try {
      const res = (await inquiryApi.getComparisonReport(
        props.inquiry.id
      )) as ComparisonReport
      comparisonReport.value = res
    } catch {
      // 错误提示由 request 拦截器统一弹出，页面不再重复 toast
    } finally {
      reportLoading.value = false
    }
  }
}

// 历史价格抽屉：子组件打开时自行取数，这里只维护开关
const priceHistoryVisible = ref(false)

// AI 评标建议：生成是 POST（一次 5~30 秒并落一条调用记录），打开弹窗只回查上次草稿，不再重复调用模型
const aiEvaluation = ref<AiBidEvaluation | null>(null)
const aiGenerating = ref(false)

const currentProductUnit = computed(() =>
  currentProductId.value ? getProductUnit(currentProductId.value) : ''
)

/** 当前商品已中标的那一行，面板据此把「按建议定标」显示成「该供应商已中标」 */
const awardedQuoteId = computed<number | null>(() => {
  const quote = quoteList.value.find(q =>
      q.items?.some(i => i.productId === currentProductId.value && i.status === '3'))
  return quote?.id ?? null
})

/** 有单价才算报过价（与表格里 hasSupplierQuoted 同一口径）：一家都没报时没有可比对的东西，生成按钮直接禁用 */
const anyQuoteSubmitted = computed(() =>
  quoteList.value.some(quote => quote.items?.some(item => (item.unitPrice ?? 0) > 0))
)

/** 中标行正是 AI 推荐的那一行才带 aiTaskId 回写采纳，人工改选另外的供应商不算被采纳 */
const aiTaskIdFor = (quoteId: number): number | undefined => {
  const data = aiEvaluation.value
  const productId = currentProductId.value
  if (!data?.aiTaskId || !productId) return undefined
  return data.items?.some(i => i.productId === productId && i.aiQuoteId === quoteId)
      ? data.aiTaskId
      : undefined
}

const fetchLatestAiEvaluation = async () => {
  if (!props.inquiry) return
  try {
    aiEvaluation.value = (await inquiryApi.latestAiEvaluation(props.inquiry.id)) as AiBidEvaluation | null
  } catch {
    // 回查失败只是看不到上次建议，不影响比价与定标，不额外提示
    aiEvaluation.value = null
  }
}

const generateAiEvaluation = async () => {
  if (!props.inquiry || aiGenerating.value) return
  aiGenerating.value = true
  try {
    aiEvaluation.value = (await inquiryApi.generateAiEvaluation(props.inquiry.id)) as AiBidEvaluation
  } catch {
    // 错误提示由 request 拦截器统一弹出，规则得分列不受模型失败影响
  } finally {
    aiGenerating.value = false
  }
}

const dismissAiEvaluation = async () => {
  const aiTaskId = aiEvaluation.value?.aiTaskId
  if (!props.inquiry || !aiTaskId) return
  try {
    await inquiryApi.dismissAiEvaluation(props.inquiry.id, aiTaskId)
    aiEvaluation.value = null
    ElMessage.info('已忽略本次建议，可重新生成')
  } catch {
    // 错误提示由 request 拦截器统一弹出
  }
}

/**
 * 按建议定标：先摊开差异确认，再走既有的门店分配与定标接口。
 * 定标按高风险环节处理，一次只回填当前商品，不提供整单批量采纳。
 */
const applyAiSuggestion = async (suggestion: AiEvaluationItem) => {
  const quote = quoteList.value.find(q => q.id === suggestion.aiQuoteId)
  const quoteItem = quote?.items?.find(i => i.productId === currentProductId.value)
  if (!quote || !quoteItem?.id) {
    ElMessage.warning('推荐的报价行已不在本次对比结果里，请重新查询报价')
    return
  }

  const rows: StoreAllocation[] = (suggestion.allocations || [])
      .filter(row => row.storeId && Number(row.quantity) > 0)
      .map(row => ({
        storeId: row.storeId,
        storeName: row.storeName || '',
        quantity: Number(row.quantity),
        demandQuantity: row.demandQuantity
      }))
  // 门店数量是浮点相加，先按两位归一，否则合计会显示成 0.30000000000000004，写回快照也带着脏值
  const allocatedTotal = parseFloat(rows.reduce((sum, row) => sum + row.quantity, 0).toFixed(2))
  const allocationText = rows.length > 0
      ? `${rows.length} 家门店，共 ${allocatedTotal}${currentProductUnit.value}`
      : '本次未给出，需在门店分配里手工拆分'

  try {
    await ElMessageBox.confirm(
        `定标供应商：${quote.supplierName || '该供应商'}\n` +
        `门店分配：${allocationText}\n` +
        '确认后按该供应商定标本商品，数量之后仍可调整',
        '按 AI 建议定标',
        { confirmButtonText: '确认定标', cancelButtonText: '取消', type: 'warning' }
    )
  } catch {
    return
  }

  if (rows.length > 0) {
    try {
      await inquiryApi.updateQuoteItemStoreAllocation({ quoteItemId: quoteItem.id, storeAllocations: rows })
    } catch {
      return
    }
    // 报价明细与已选快照是两份对象，只改一份会让后续配额与下单校验读到旧数据
    const saved = JSON.parse(JSON.stringify(rows)) as StoreAllocation[]
    quoteItem.storeAllocations = saved
    selectedItems.value
        .filter(selected => selected.quoteId === quote.id && selected.productId === quoteItem.productId)
        .forEach(selected => {
          selected.storeAllocations = JSON.parse(JSON.stringify(saved))
          selected.purchaseQuantity = allocatedTotal
        })
  }

  await selectQuote(quote.id)
}

/** 已选商品汇总弹窗的行数据（价格/数量按当前编辑值实时计算） */
const summaryRows = computed<SummaryRow[]>(() =>
  selectedItems.value.map((item) => {
    const price = purchasePrices.value[String(item.id)] ?? item.unitPrice ?? 0
    const qty = item.purchaseQuantity || item.quantity || 0
    return {
      key: `${item.quoteId}-${item.productId}`,
      quoteId: item.quoteId,
      productId: item.productId,
      productName: getProductName(item.productId),
      supplierName: getSupplierName(item.quoteId),
      unitPrice: price,
      quantityText: `${item.purchaseQuantity || item.quantity}${getProductUnit(item.productId)}`,
      subtotal: price * qty
    }
  })
)

const fetchQuoteComparison = async () => {
  if (!props.inquiry) return
  loading.value = true
  try {
    selectedItems.value = []
    if (props.inquiry.status === '1') {
      try {
        await inquiryApi.startEvaluation(props.inquiry.id)
      } catch {
        // 错误提示由 request 拦截器统一弹出，评标状态未推进时仍允许查看报价
      }
    }
    const res = (await inquiryApi.getQuoteComparison(props.inquiry.id)) as Quote[]
    // 丢弃没有商品信息的空明细，避免生成无名商品标签和空供应商列
    quoteList.value = (res || []).map(quote => ({
      ...quote,
      items: (quote.items || []).filter(item => item && item.productId != null)
    }))

    // 初始化实际供货量（默认等于最大供货量）
    quoteList.value.forEach(quote => {
      quote.items?.forEach(item => {
        if (item.actualSupplyQuantity == null && item.maxSupplyQuantity != null) {
          item.actualSupplyQuantity = item.maxSupplyQuantity
        }
      })
    })

    // 恢复采购价（从后端purchasePrice字段读取）
    purchasePrices.value = {}
    quoteList.value.forEach(quote => {
      quote.items?.forEach(item => {
        if (item.purchasePrice != null && item.id) {
          purchasePrices.value[String(item.id)] = item.purchasePrice
        }
      })
    })

    const wonItems: QuoteItem[] = []
    quoteList.value.forEach(quote => {
      quote.items?.forEach(item => {
        if (item.status === '3') {
          let purchaseQty = item.quantity

          let storeAllocations = item.storeAllocations
          if (typeof storeAllocations === 'string' && storeAllocations) {
            try {
              storeAllocations = JSON.parse(storeAllocations)
            } catch (e) {
              storeAllocations = []
            }
          }

          if (storeAllocations && Array.isArray(storeAllocations) && storeAllocations.length > 0) {
            purchaseQty = storeAllocations.reduce((sum: number, alloc) => sum + (alloc.quantity || 0), 0)
          } else if (item.purchaseQuantity) {
            purchaseQty = item.purchaseQuantity
          }

          wonItems.push({
            ...item,
            quoteId: quote.id,
            id: item.id,
            productId: item.productId,
            productName: item.productName,
            unitPrice: item.unitPrice,
            quantity: item.quantity,
            maxSupplyQuantity: item.maxSupplyQuantity,
            actualSupplyQuantity: item.actualSupplyQuantity,
            storeAllocations: storeAllocations,
            purchaseQuantity: purchaseQty,
            subtotal: purchaseQty * (item.unitPrice || 0)
          })
        }
      })
    })
    selectedItems.value = wonItems

    // 直接询价模式：从已保存的storeAllocations重建directStoreQuantities
    if (isDirectInquiry.value) {
      directStoreQuantities.value = []
      wonItems.forEach(wonItem => {
        if (wonItem.storeAllocations && Array.isArray(wonItem.storeAllocations)) {
          wonItem.storeAllocations.forEach((alloc: StoreAllocation) => {
            directStoreQuantities.value.push({
              quoteItemId: wonItem.id,
              storeId: alloc.storeId,
              quantity: alloc.quantity
            })
          })
        }
      })
    }

    if (productList.value.length > 0) {
      currentProductId.value = productList.value[0].id
    } else {
      currentProductId.value = null
    }
  } catch (error) {
    quoteList.value = []
    selectedItems.value = []
  } finally {
    loading.value = false
  }
}

watch(() => props.visible, async (val) => {
  if (val) {
    selectedItems.value = []
    activeCompareTab.value = 'compare'
    comparisonReport.value = null
    directStoreQuantities.value = []
    aiEvaluation.value = null
    // 上次建议只回查不重生成：关掉弹窗再打开还能看到同一份草稿，且不再插日志行
    fetchLatestAiEvaluation()
    fetchQuoteComparison().then(() => {
      // 数据加载完成后记录基线值，后续 saveActualSupplyQuantityOnClose 仅提交相对基线发生变化的项
      actualSupplyOriginalValues.value.clear()
      quoteList.value.forEach(quote => {
        quote.items?.forEach(item => {
          const key = `${quote.id}-${item.productId}`
          actualSupplyOriginalValues.value.set(key, item?.actualSupplyQuantity ?? item?.maxSupplyQuantity ?? 0)
        })
      })
    })
  } else {
    // 弹窗关闭时自动保存已修改的采购价、实际供货量和采购员新设定的报价到数据库
    await savePurchasePricesOnClose()
    await saveActualSupplyQuantityOnClose()
    await saveManualEntriesOnClose()
    // 重置所有状态，避免下次打开时状态残留
    showConfirmDialog.value = false
    showSelectedSummary.value = false
    directStoreQuantities.value = []
    aiEvaluation.value = null
  }
})

// 确认弹窗打开时，直接询价模式下获取门店列表
watch(showConfirmDialog, (val) => {
  if (val && isDirectInquiry.value) {
    fetchStoreList()
  }
})
</script>

<style scoped>
.info-bar {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 12px 16px;
  background: #f4f5f7;
  border-radius: 8px;
  margin-bottom: 16px;
}

.info-icon {
  font-size: 16px;
}

.product-tabs-header {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 12px;
  flex-wrap: wrap;
}

.product-tabs-header .product-count,
.product-tabs-header .selected-count {
  font-size: 13px;
  color: #5c6679;
  white-space: nowrap;
}

.product-tabs-header .product-nav {
  display: flex;
  gap: 6px;
}

.product-tabs {
  display: flex;
  gap: 8px;
  margin-bottom: 16px;
  overflow-x: auto;
  padding-bottom: 8px;
  flex-wrap: nowrap;
}

.product-tab {
  padding: 6px 14px;
  border-radius: 20px;
  background: #f0f0f0;
  border: none;
  cursor: pointer;
  transition: all 0.3s;
  max-width: 180px;
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  gap: 4px;
}

.product-tab .tab-name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  display: inline-block;
  max-width: 150px;
  vertical-align: middle;
}

.product-tab .tab-badge {
  color: #12b76a;
  font-weight: bold;
  flex-shrink: 0;
}

.product-tab.is-selected {
  border: 1px solid #12b76a;
}

.product-tab.active {
  background: #006be6;
  color: white;
}

.product-tab.active .tab-badge {
  color: #fff;
}

.empty-search {
  color: #8a94a6;
  font-size: 13px;
  padding: 8px 4px;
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

.compare-empty {
  padding: 24px 0 40px;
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
  font-size: 13px;
}

.supplier-score {
  font-size: 12px;
  color: #8a94a6;
}

.selected-badge {
  display: inline-block;
  background: #12b76a;
  color: white;
  font-size: 12px;
  padding: 2px 6px;
  border-radius: 4px;
  align-self: flex-end;
}

.price {
  color: #12b76a;
  font-size: 16px;
  font-weight: 600;
}

.total {
  color: #006be6;
  font-size: 13px;
}

.star-rating {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 4px;
}

.star {
  font-size: 13px;
  color: #e8e8e8;
}

.star.filled {
  color: #faad14;
}

.score-value {
  font-size: 12px;
  color: #8a94a6;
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

.material-icon {
  vertical-align: -2px;
  margin-right: 2px;
}

.material-tag:hover {
  opacity: 0.8;
}

.image-tag {
  background: #e6f7ff;
  color: #006be6;
}

.video-tag {
  background: #fff7e6;
  color: #f79009;
}

.max-supply {
  color: #faad14;
  font-weight: 600;
  font-size: 13px;
}

.actual-supply-edit {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 4px;

  .unit-text {
    font-size: 12px;
    color: #8a94a6;
    white-space: nowrap;
  }
}

.manual-entry {
  display: flex;
  align-items: center;
  gap: 4px;
  padding: 4px;
  background: #fffbe6;
  border: 1px dashed #faad14;
  border-radius: 6px;

  .unit-text {
    font-size: 12px;
    color: #8a94a6;
    white-space: nowrap;
  }
}

.selected-text {
  color: #12b76a;
  font-weight: 600;
}

.bottom-bar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 12px 16px;
  background: #f4f5f7;
  border-radius: 8px;
}

.selected-summary {
  color: #5c6679;
  font-size: 13px;
}


.store-allocation-cell {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
}

.allocation-summary {
  font-size: 12px;
  color: #12b76a;
}

.allocation-count {
  background: #f6ffed;
  padding: 2px 8px;
  border-radius: 4px;
  border: 1px solid #b7eb8f;
}

.allocated-total {
  color: #12b76a;
  font-weight: 600;
  margin-left: 4px;
}




</style>