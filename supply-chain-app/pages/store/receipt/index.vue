<template>
  <view class="page">
    <!-- 分段 Tabs -->
    <view class="tabs-wrap">
      <view class="tabs">
        <view
            v-for="(tab, index) in tabs"
            :key="index"
            class="tab"
            :class="{ active: currentTab === index }"
            @tap="switchTab(index)"
        >
          <text class="tab-label">{{ tab.label }}</text>
        </view>
      </view>
    </view>

    <!-- 收货列表 -->
    <scroll-view
        class="list"
        scroll-y
        refresher-enabled
        :refresher-triggered="isRefreshing"
        @refresherrefresh="onRefresh"
        @scrolltolower="loadMore"
        :lower-threshold="100"
    >
      <view
          v-for="order in receiveOrders"
          :key="order.id"
          class="card"
      >
        <!-- 卡头：单号 + 配送模式 + 状态 -->
        <view class="card-head">
          <text class="po-no">{{ order.poNo }}</text>
          <view class="sc-tag" :class="statusTagClass(order.originalStatus)">{{ order.status }}</view>
        </view>
        <view v-if="order.deliveryMode !== undefined" class="mode-row">
          <view class="mode-tag" :class="order.deliveryMode === 1 ? 'mode-wms' : 'mode-direct'">
            {{ order.deliveryMode === 1 ? '集采集配' : '直配' }}
          </view>
        </view>

        <!-- 供应商信息 -->
        <view class="meta-block">
          <view class="meta-row">
            <text class="meta-label">供应商</text>
            <text class="meta-value">{{ order.supplierName }}</text>
          </view>
          <view class="meta-row">
            <text class="meta-label">发货时间</text>
            <text class="meta-value">{{ order.shipTime }}</text>
          </view>
        </view>

        <!-- 商品明细 -->
        <view class="goods-block">
          <view class="goods-head">
            <text class="goods-title">商品明细</text>
            <text class="goods-count">共 {{ (order.items || []).length }} 种</text>
          </view>
          <view
              v-for="(item, itemIndex) in order.items"
              :key="item.id || itemIndex"
              class="goods-item"
          >
            <view class="goods-info">
              <text class="goods-name">{{ item.productName }}</text>
              <text class="goods-spec" v-if="item.specification">{{ item.specification }}</text>
            </view>
            <view class="qty-line">
              <text class="qty-pill">采购 {{ item.quantity }}{{ getDictLabelStr('product_unit', item.unit) }}</text>
              <text class="qty-pill">发货 {{ item.shippedQuantity }}{{ getDictLabelStr('product_unit', item.unit) }}</text>
              <!-- 已收货订单展示服务端落库的实收与破损，不再让门店重新录入 -->
              <text v-if="isOrderReceived(order)" class="qty-pill qty-pill-done">
                已收 {{ item.actualQty }}{{ getDictLabelStr('product_unit', item.unit) }}
              </text>
              <text v-if="isOrderReceived(order) && Number(item.damagedQuantity) > 0" class="qty-pill qty-pill-bad">
                破损 {{ item.damagedQuantity }}{{ getDictLabelStr('product_unit', item.unit) }}
              </text>
              <view v-if="!isOrderReceived(order)" class="qty-receive">
                <text class="qty-receive-label">实收</text>
                <view class="stepper">
                  <view class="step-btn" @tap="decreaseQty(order.id, item.id)">−</view>
                  <input
                      class="step-input"
                      :class="receiveDiffClass(item)"
                      type="number"
                      :value="item.actualQty"
                      @input="onItemQtyInput($event, order, item)"
                  />
                  <view class="step-btn" @tap="increaseQty(order.id, item.id)">+</view>
                </view>
              </view>
            </view>

            <!-- 门店改过实收后与发货数比对，不一致时高亮，提醒现场核对数量 -->
            <text
                v-if="!isOrderReceived(order) && receiveDiffLabel(item)"
                class="qty-diff"
                :class="receiveDiffClass(item)"
            >{{ receiveDiffLabel(item) }}（预计 {{ expectedQty(item) }}{{ unitOf(item) }}）</text>

            <!-- 已收货展示当时登记的生产日期与推算出的有效期 -->
            <text v-if="isOrderReceived(order) && item.productionDate" class="batch-line">
              生产日期 {{ item.productionDate }}<text v-if="item.expiryDate"> · 效期至 {{ item.expiryDate }}</text>
            </text>

            <!-- 验收结果：门店现场点数，不合格必须说明破损量与差异原因，总部据此对账 -->
            <view v-if="!isOrderReceived(order)" class="accept-block">
              <view class="accept-row">
                <text class="accept-label">验收结果</text>
                <view class="accept-toggle">
                  <view
                      class="accept-opt"
                      :class="{ active: item.qualityStatus !== 'UNQUALIFIED' }"
                      @tap="setQuality(item, 'QUALIFIED')"
                  >合格</view>
                  <view
                      class="accept-opt opt-danger"
                      :class="{ active: item.qualityStatus === 'UNQUALIFIED' }"
                      @tap="setQuality(item, 'UNQUALIFIED')"
                  >不合格</view>
                </view>
              </view>
              <view class="accept-row">
                <text class="accept-label">破损数量</text>
                <input
                    class="accept-input"
                    type="digit"
                    :value="item.damagedQuantity"
                    placeholder="0"
                    @input="onDamagedInput($event, item)"
                />
                <text class="accept-hint">不可销售部分，≤实收数量</text>
              </view>
              <view class="accept-row">
                <text class="accept-label">差异原因</text>
                <picker
                    mode="selector"
                    :range="DIFF_REASONS"
                    :value="diffReasonIndex(item)"
                    @change="onDiffReasonChange($event, item)"
                >
                  <view class="accept-picker" :class="{ placeholder: !item.diffReason }">
                    {{ item.diffReason || '请选择（短缺/破损等）' }}
                  </view>
                </picker>
              </view>
              <view class="accept-row">
                <text class="accept-label">生产日期</text>
                <picker
                    mode="date"
                    :value="item.productionDate || todayStr"
                    :end="todayStr"
                    @change="onProductionDateChange($event, item)"
                >
                  <view class="accept-picker" :class="{ placeholder: !item.productionDate }">
                    {{ item.productionDate || '选填，填后按保质期推算效期' }}
                  </view>
                </picker>
              </view>
            </view>

            <!-- 包装物核对（仅约定了包装物时显示） -->
            <view v-if="item.containerQuantity || item.containerDepositPrice || item.grossWeight || item.netWeight" class="pack-block">
              <text class="pack-head">{{ isOrderReceived(order) ? '包装物核对信息' : '包装物核对' }}</text>
              <view v-if="item.containerQuantity" class="pack-row">
                <text class="pack-label">包装物数量</text>
                <text class="pack-agreed">约定 {{ item.containerQuantity }}</text>
                <template v-if="isOrderReceived(order)">
                  <text class="pack-actual">实收 {{ item.actualContainerQuantity || '-' }}</text>
                </template>
                <input v-else class="pack-input" type="digit" v-model="item.actualContainerQuantity" placeholder="实际" />
              </view>
              <view v-if="item.grossWeight" class="pack-row">
                <text class="pack-label">毛重(kg)</text>
                <text class="pack-agreed">约定 {{ item.grossWeight }}</text>
                <template v-if="isOrderReceived(order)">
                  <text class="pack-actual">实收 {{ item.actualGrossWeight || '-' }}</text>
                </template>
                <input v-else class="pack-input" type="digit" v-model="item.actualGrossWeight" placeholder="实际" />
              </view>
              <view v-if="item.netWeight" class="pack-row">
                <text class="pack-label">皮重(kg)</text>
                <text class="pack-agreed">约定 {{ item.netWeight }}</text>
                <template v-if="isOrderReceived(order)">
                  <text class="pack-actual">实收 {{ item.actualNetWeight || '-' }}</text>
                </template>
                <input v-else class="pack-input" type="digit" v-model="item.actualNetWeight" placeholder="实际" />
              </view>
              <view v-if="item.containerDepositPrice" class="pack-row">
                <text class="pack-label">押金单价</text>
                <text class="pack-agreed">¥{{ item.containerDepositPrice }}/个</text>
                <text v-if="item.actualContainerQuantity" class="pack-deposit">押金 ¥{{ (parseFloat(item.actualContainerQuantity || 0) * parseFloat(item.containerDepositPrice || 0)).toFixed(2) }}</text>
              </view>
            </view>
          </view>
        </view>

        <!-- 收货与异常处理结果：结案后门店仍能看到实收、破损与处理结论 -->
        <view v-if="order.receiptTime || order.abnormalType" class="result-block">
          <view v-if="order.receiptTime" class="result-row">
            <text class="result-label">最近收货</text>
            <text class="result-value">{{ formatShipTime(order.receiptTime) }}</text>
          </view>
          <view v-if="order.abnormalType" class="result-row">
            <text class="result-label">异常处理</text>
            <text class="result-value" :class="{ 'is-danger': isAbnormalOpen(order) }">{{ abnormalText(order) }}</text>
          </view>
        </view>

        <!-- 待收货：提示 + 备注 + 操作 -->
        <template v-if="!isOrderReceived(order)">
          <view class="tip-row" :class="order.deliveryMode === 1 ? 'tip-wms' : 'tip-direct'">
            {{ order.deliveryMode === 1 ? '此订单由总部统一采购安排配送，请验货后确认收货' : '此订单由供应商直接配送，请验货后确认收货' }}
          </view>

          <view class="remark-box">
            <text class="remark-label">到货备注</text>
            <textarea
                class="remark-input"
                v-model="order.remark"
                placeholder="请填写验货情况（如破损、缺货）"
                maxlength="200"
            ></textarea>
          </view>

          <view class="card-foot">
            <view class="btn-line" @tap="handleReportAbnormal(order)">异常反馈</view>
            <view class="btn-primary" @tap="handleConfirmReceive(order)">确认收货</view>
          </view>
        </template>

        <!-- 已收货：收货信息 + 入库记录入口 -->
        <view v-else class="received-row" @tap="goInbound(order)">
          <view class="received-left">
            <text class="received-text">已确认收货</text>
            <text v-if="order.receiptTime" class="received-time">{{ formatShipTime(order.receiptTime) }}</text>
          </view>
          <view class="received-more">
            <text class="received-more-text">入库记录</text>
            <view class="sc-arrow"></view>
          </view>
        </view>
      </view>

      <!-- 加载提示 -->
      <view v-if="loadingMore" class="load-tip">加载中...</view>
      <view v-else-if="!hasMore && receiveOrders.length > 0 && !loading" class="load-tip">没有更多数据了</view>

      <!-- 空状态 -->
      <EmptyState v-if="receiveOrders.length === 0 && !loading" title="暂无收货订单" desc="下拉可刷新列表" />
      <view class="bottom-space"></view>
    </scroll-view>

    <!-- 自定义 TabBar -->
    <CustomTabBar ref="tabBarRef" />
  </view>
</template>

<script setup>
import { ref } from 'vue'
import { onLoad, onShow } from '@dcloudio/uni-app'
import CustomTabBar from '../../../components/CustomTabBar.vue'
import EmptyState from '../../../components/EmptyState.vue'
import { getPendingReceivingList, confirmReceiving } from '../../../utils/store-receipt-api'
import { getDictLabel } from '../../../utils/dict'
import { STORE_RECEIPT_FILTERS } from '../../../utils/status.js'

const tabBarRef = ref(null)
const isRefreshing = ref(false)
const loading = ref(false)
const loadingMore = ref(false)
const currentTab = ref(0)
const pageNum = ref(1)
const pageSize = 10
const hasMore = ref(true)
let listSeq = 0

// Tab配置：全部不传 status，其余状态值取自共享字典
const tabs = ref([{ label: '全部', status: null }, ...STORE_RECEIPT_FILTERS])

// 待收货订单列表
const receiveOrders = ref([])

function getDictLabelStr(categoryCode, value){
  return getDictLabel(categoryCode, value, value)
}

/**
 * 预计到货数量：供应商配货时填的实际发货数，没发货记录时按约定数量预估。
 * 差异高亮与异常草稿都比对这个数，不能用 pickedQuantity——那一列是门店上次提交的实收，
 * 拿它当预计会让刚打开页面时每行差额都是 0，改过数量之后算出来的又是「多收」。
 */
function expectedQty(item) {
  if (!item) return 0
  const raw = Number(item.shippedQuantity ?? item.quantity)
  return Number.isFinite(raw) ? raw : 0
}

/**
 * 实收预填：优先服务端记录的最近一次实收；0 是有效值（门店确认整行未到货），
 * 仅在字段缺失时才回落到预计到货数。只用于初始化，之后实收的唯一来源是 item.actualQty。
 */
function initialActualQty(item) {
  if (!item) return 0
  const raw = item.pickedQuantity
  if (raw !== null && raw !== undefined && raw !== '') {
    const value = Number(raw)
    if (Number.isFinite(value)) return value
  }
  return expectedQty(item)
}

function unitOf(item) {
  return getDictLabelStr('product_unit', item.unit)
}

/**
 * 实收与预计的差额，正为多收、负为少收。
 * 只比门店改过的行：未收货时预填是上次的实收（多为 0），没核对就比出会「少收一整单」。
 */
function receiveDiff(item) {
  if (!item || item.base == null || sameValue(item.actualQty, item.base.actualQty)) return 0
  const diff = Number(item.actualQty || 0) - expectedQty(item)
  return Number.isFinite(diff) ? diff : 0
}

function receiveDiffLabel(item) {
  const diff = receiveDiff(item)
  if (!diff) return ''
  return diff > 0
    ? `比预计多 ${Math.abs(diff)}${unitOf(item)}`
    : `比预计少 ${Math.abs(diff)}${unitOf(item)}`
}

function receiveDiffClass(item) {
  const diff = receiveDiff(item)
  if (!diff) return ''
  return diff > 0 ? 'diff-over' : 'diff-short'
}

/** 本门店是否已提交过收货记录：已收货的订单只读，避免重复提交被后端拦截 */
function isOrderReceived(order) {
  return !!(order && order.receiptTime)
}

/** 异常工单是否仍未结案 */
function isAbnormalOpen(order) {
  return ['0', '1', '4'].includes(String(order && order.abnormalStatus))
}

/** 异常处理结论：优先处理结果，其次管理员备注 */
function abnormalText(order) {
  if (isAbnormalOpen(order)) return '处理中，等待总部处理'
  const method = order.resolveMethod || ''
  const result = order.handleResult || order.adminRemark || ''
  if (method && result) return `${method}：${result}`
  return result || method || '已处理'
}

/** 可编辑字段快照：既用于判断是否改过，也用于刷新后回填未提交的录入 */
function snapshotEditable(item) {
  return {
    actualQty: item.actualQty,
    actualContainerQuantity: item.actualContainerQuantity,
    actualGrossWeight: item.actualGrossWeight,
    actualNetWeight: item.actualNetWeight,
    qualityStatus: item.qualityStatus,
    damagedQuantity: item.damagedQuantity,
    diffReason: item.diffReason,
    productionDate: item.productionDate
  }
}

const sameValue = (a, b) => String(a ?? '') === String(b ?? '')

function isItemEdited(item) {
  const base = item.base
  if (!base) return false
  const current = snapshotEditable(item)
  return Object.keys(current).some((key) => !sameValue(current[key], base[key]))
}

/** 刷新前收集已修改但未提交的内容，避免 onShow 重新拉取把现场录入清空 */
function captureDrafts() {
  const drafts = new Map()
  receiveOrders.value.forEach((order) => {
    const items = {}
    order.items.forEach((item) => {
      if (isItemEdited(item)) items[item.id] = snapshotEditable(item)
    })
    if (Object.keys(items).length > 0 || order.remark) {
      drafts.set(order.id, { items, remark: order.remark })
    }
  })
  return drafts
}

/** 回填草稿；基线仍取服务端最新值，之后再次刷新仍能识别出未提交修改 */
function applyDrafts(orders, drafts) {
  if (!drafts || drafts.size === 0) return
  orders.forEach((order) => {
    const draft = drafts.get(order.id)
    if (!draft) return
    order.remark = draft.remark
    order.items.forEach((item) => {
      const saved = draft.items[item.id]
      if (saved) Object.assign(item, saved)
    })
  })
}

/**
 * 加载待收货列表
 * @param {boolean} isLoadMore - 是否为加载更多
 */
async function fetchPendingList(isLoadMore = false) {
  if (isLoadMore) {
    if (loadingMore.value || !hasMore.value) return
    loadingMore.value = true
  } else {
    loading.value = true
    hasMore.value = true
  }

  const seq = ++listSeq
  const requestPage = isLoadMore ? pageNum.value + 1 : 1
  // 整页刷新前留存现场录入，拉取完成后回填
  const drafts = isLoadMore ? null : captureDrafts()

  try {
    const params = {
      pageNum: requestPage,
      pageSize: pageSize
    }
    
    const tabStatus = tabs.value[currentTab.value].status
    if (tabStatus) {
      params.status = tabStatus
    }
    
    const res = await getPendingReceivingList(params)
    
    // 忽略被覆盖的旧请求结果（如加载更多期间切换标签）
    if (seq !== listSeq) return
    
    if (res.code === 200 && res.data) {
      const records = res.data.records || []
      const total = res.data.total || 0
      
      // 转换数据格式，适配页面显示
      const mappedOrders = records.map(order => {
        const received = !!order.receiptTime
        const itemsWithQty = (order.items || [])
          .filter(item => item != null)
          .map(item => ({
            ...item,
            // 实收预填=服务端最近一次实收；缺失时回落到发货/约定数量
            actualQty: initialActualQty(item),
            // 发货数量（供应商配货时填写，默认等于采购数量）
            shippedQuantity: item.shippedQuantity ?? item.quantity ?? 0,
            // 包装物核对字段：优先使用后端返回的实际值，未收货时默认带入约定值（供应商配货时填写）
            actualContainerQuantity: item.actualContainerQuantity ?? item.containerQuantity ?? '',
            actualGrossWeight: item.actualGrossWeight ?? item.grossWeight ?? '',
            actualNetWeight: item.actualNetWeight ?? item.netWeight ?? '',
            // 验收结果：已收货按落库的破损/异常结果回显，未收货默认合格
            qualityStatus: Number(item.damagedQuantity) > 0 || String(item.receivingResult) === '1'
                ? 'UNQUALIFIED' : 'QUALIFIED',
            // 已收货保留服务端登记的破损数量，未收货时为空表示未登记
            damagedQuantity: received ? (item.damagedQuantity ?? '') : '',
            diffReason: '',
            // 生产日期选填，提交后由后端按商品保质期推算有效期
            productionDate: received ? (item.productionDate || '') : ''
          }))

        return {
          id: order.id,
          poNo: order.orderNo,
          supplierName: order.supplierName,
          status: getDictLabel('purchase_order_status', order.status),
          shipTime: formatShipTime(order.shipTime),
          receiptTime: order.receiptTime || null,
          receiptStatus: order.receiptStatus || null,
          abnormalType: order.abnormalType || null,
          abnormalStatus: order.abnormalStatus || null,
          resolveMethod: order.resolveMethod || null,
          handleResult: order.handleResult || null,
          adminRemark: order.adminRemark || null,
          remark: '',
          items: itemsWithQty,
          originalStatus: String(order.status ?? ''),
          deliveryMode: order.deliveryMode // 配送模式
        }
      })

      // 记录服务端基线，用于区分「用户改过」和「未动过」
      mappedOrders.forEach(order => {
        order.items.forEach(item => {
          item.base = snapshotEditable(item)
        })
      })
      applyDrafts(mappedOrders, drafts)
      
      if (isLoadMore) {
        receiveOrders.value = [...receiveOrders.value, ...mappedOrders]
      } else {
        receiveOrders.value = mappedOrders
      }
      
      pageNum.value = requestPage
      hasMore.value = receiveOrders.value.length < total
    }
  } catch (e) {
    if (seq !== listSeq) return
    console.error('获取待收货列表失败', e)
    // request 层已弹后端 msg，这里只兜本地异常
    if (!e || !e.code) {
      uni.showToast({
        title: '加载失败，请重试',
        icon: 'none'
      })
    }
  } finally {
    if (isLoadMore) {
      loadingMore.value = false
    } else if (seq === listSeq) {
      loading.value = false
    }
  }
}

/**
 * 加载更多
 */
function loadMore() {
  if (hasMore.value && !loadingMore.value && !loading.value) {
    fetchPendingList(true)
  }
}

/**
 * 格式化发货时间
 */
function formatShipTime(timeStr) {
  if (!timeStr) return ''
  // iOS WebView 不识别「YYYY-MM-DD HH:mm:ss」，统一转成斜杠格式再解析
  const date = new Date(String(timeStr).replace(/-/g, '/').replace('T', ' '))
  if (isNaN(date.getTime())) return String(timeStr).substring(0, 16)
  const month = (date.getMonth() + 1).toString().padStart(2, '0')
  const day = date.getDate().toString().padStart(2, '0')
  const hours = date.getHours().toString().padStart(2, '0')
  const minutes = date.getMinutes().toString().padStart(2, '0')
  return `${month}-${day} ${hours}:${minutes}`
}

/**
 * 切换Tab
 */
function switchTab(index) {
  if (currentTab.value === index) return
  currentTab.value = index
  // 重置分页和列表
  pageNum.value = 1
  hasMore.value = true
  receiveOrders.value = []
  fetchPendingList(false)
}

/**
 * 下拉刷新
 */
function onRefresh() {
  isRefreshing.value = true
  pageNum.value = 1
  hasMore.value = true
  fetchPendingList(false).finally(() => {
    isRefreshing.value = false
    uni.showToast({ title: '刷新成功', icon: 'success' })
  })
}

/**
 * 增加实际收货数量
 */
function increaseQty(orderId, itemId) {
  const order = receiveOrders.value.find(o => o.id === orderId)
  const item = order && order.items.find(i => i.id === itemId)
  if (item) {
    item.actualQty = (Number(item.actualQty) || 0) + 1
  }
}

/**
 * 减少实际收货数量
 */
function decreaseQty(orderId, itemId) {
  const order = receiveOrders.value.find(o => o.id === orderId)
  const item = order && order.items.find(i => i.id === itemId)
  if (item) {
    const current = Number(item.actualQty) || 0
    item.actualQty = current > 0 ? current - 1 : 0
  }
}

/**
 * 处理单个商品数量输入
 */
function onItemQtyInput(event, order, item) {
  const val = parseFloat(event.detail.value)
  if (!Number.isFinite(val)) return
  item.actualQty = val < 0 ? 0 : val
}

// 按 purchase_order_status 码值取色，不依赖字典文案（改词即错色）
function statusTagClass(status) {
  const code = String(status ?? '')
  if (code === '5' || code === '7') return 'sc-tag-green'
  if (code === '3' || code === '4') return 'sc-tag-orange'
  if (code === '2') return 'sc-tag-blue'
  if (code === '6' || code === '8') return 'sc-tag-red'
  return 'sc-tag-gray'
}

/** 差异原因选项：与总部对账口径保持一致 */
const DIFF_REASONS = ['短缺', '破损', '过期', '质量不符', '其他']

// 生产日期选择器的上限：日期选择器只认 yyyy-MM-dd，后端同时用 @PastOrPresent 兜底
const todayStr = (() => {
  const now = new Date()
  const month = String(now.getMonth() + 1).padStart(2, '0')
  const day = String(now.getDate()).padStart(2, '0')
  return `${now.getFullYear()}-${month}-${day}`
})()

/**
 * 切换单个商品的验收结果
 */
function setQuality(item, qualityStatus) {
  item.qualityStatus = qualityStatus
  // 改回合格时清掉残留的破损与原因，避免提交出矛盾数据
  if (qualityStatus === 'QUALIFIED' && !(parseFloat(item.damagedQuantity) > 0)) {
    item.diffReason = ''
  }
}

/**
 * 破损数量输入：不允许超过实收数量（后端同样校验，前端先拦一道）
 */
function onDamagedInput(event, item) {
  const val = parseFloat(event.detail.value)
  const received = parseFloat(item.actualQty) || 0
  if (isNaN(val) || val < 0) {
    item.damagedQuantity = ''
    return
  }
  if (val > received) {
    uni.showToast({ title: '破损数量不能大于实收数量', icon: 'none' })
    item.damagedQuantity = received
  } else {
    item.damagedQuantity = val
  }
  // 有破损就自动判不合格：门店容易只填数量忘记改验收结果
  if (parseFloat(item.damagedQuantity) > 0) {
    item.qualityStatus = 'UNQUALIFIED'
  }
}

function diffReasonIndex(item) {
  const idx = DIFF_REASONS.indexOf(item.diffReason)
  return idx < 0 ? 0 : idx
}

function onDiffReasonChange(event, item) {
  item.diffReason = DIFF_REASONS[Number(event.detail.value)] || ''
}

function onProductionDateChange(event, item) {
  item.productionDate = event.detail.value || ''
}

/**
 * 异常反馈：把现场已录的少收与破损带成描述草稿，门店只需补异常类型和图片。
 * 异常类型由门店自己选，这里不替门店判断。
 */
function buildAbnormalDraft(order) {
  const parts = []
  order.items.forEach((item) => {
    const diff = receiveDiff(item)
    if (diff < 0) {
      parts.push(`${item.productName} 少收 ${Math.abs(diff)}${unitOf(item)}`)
    }
    const damaged = parseFloat(item.damagedQuantity)
    if (damaged > 0) {
      parts.push(`${item.productName} 破损 ${damaged}${unitOf(item)}`)
    }
  })
  if (parts.length === 0) return ''
  return `验货差异：${parts.join('；')}`.slice(0, 500)
}

function handleReportAbnormal(order) {
  const draft = buildAbnormalDraft(order)
  const draftParam = draft ? `&draft=${encodeURIComponent(draft)}` : ''
  uni.navigateTo({
    url: `/pages/store/mine/abnormal-submit?orderId=${order.id}${draftParam}`
  })
}

/**
 * 查看该采购单生成的入库单：入库单以来源单号（采购单号）回查
 */
function goInbound(order) {
  uni.navigateTo({
    url: `/pages/store/inbound/index?keyword=${encodeURIComponent(order.poNo || '')}`
  })
}

/**
 * 处理确认收货
 */
async function handleConfirmReceive(order) {
  // 校验：不合格或登记了破损的商品必须选差异原因，否则总部无法判断是短缺还是破损
  const abnormalItems = order.items.filter(item =>
      item.qualityStatus === 'UNQUALIFIED' || parseFloat(item.damagedQuantity) > 0)
  const missingReason = abnormalItems.find(item => !item.diffReason)
  if (missingReason) {
    uni.showToast({
      title: `请选择「${missingReason.productName}」的差异原因`,
      icon: 'none'
    })
    return
  }

  const itemCount = order.items.length
  // 商品单位不统一（斤/罐/瓶），不做跨单位数量求和
  const abnormalTip = abnormalItems.length > 0 ? `，其中 ${abnormalItems.length} 种异常` : ''

  uni.showModal({
    title: '确认收货',
    content: `确认收货 ${itemCount} 种商品${abnormalTip}？`,
    confirmColor: '#3b5bdb',
    success: async (res) => {
      if (res.confirm) {
        try {
          uni.showLoading({ title: '提交中...' })

          const confirmData = {
            items: order.items.map(item => ({
              orderItemId: item.id,
              receivedQuantity: Number(item.actualQty) || 0,
              qualityStatus: item.qualityStatus || 'QUALIFIED',
              // 破损数量：没填就传 null，由后端决定是否按整行实收计入
              damagedQuantity: item.damagedQuantity === '' || item.damagedQuantity === null
                  ? null : parseFloat(item.damagedQuantity),
              diffReason: item.diffReason || null,
              // 生产日期选填，不填则入库时不算有效期
              productionDate: item.productionDate || null,
              // 包装物核对数据
              actualContainerQuantity: item.actualContainerQuantity ? parseFloat(item.actualContainerQuantity) : null,
              actualGrossWeight: item.actualGrossWeight ? parseFloat(item.actualGrossWeight) : null,
              actualNetWeight: item.actualNetWeight ? parseFloat(item.actualNetWeight) : null
            })),
            remark: order.remark || ''
          }

          await confirmReceiving(order.id, confirmData)

          uni.hideLoading()
          uni.showToast({ title: '收货确认成功', icon: 'success' })

          // 先移出本地列表，避免已提交内容被当作草稿回填
          receiveOrders.value = receiveOrders.value.filter(o => o.id !== order.id)

          // 刷新列表
          pageNum.value = 1
          hasMore.value = true
          await fetchPendingList(false)
        } catch (e) {
          uni.hideLoading()
          console.error('确认收货失败', e)
          // request 层已弹后端 msg，这里只兜本地异常
          if (!e || !e.code) {
            uni.showToast({
              title: e.message || '操作失败，请重试',
              icon: 'none'
            })
          }
        }
      }
    }
  })
}

function onPageShow() {
  if (tabBarRef.value) {
    tabBarRef.value.onPageShow()
  }
  // 页面显示时刷新列表
  pageNum.value = 1
  hasMore.value = true
  fetchPendingList(false)
}

// 首页「待收货」指标带着 status 跳进来时只对齐 tab，列表仍由随后的 onShow 拉取
onLoad((options) => {
  const status = options && options.status
  if (!status) return
  const index = tabs.value.findIndex((tab) => tab.status === String(status))
  if (index >= 0) currentTab.value = index
})

onShow(onPageShow)
</script>
<style scoped>
.page {
  display: flex;
  flex-direction: column;
  height: 100vh;
  background: #f5f6f8;
}

/* ========== 分段 Tabs（胶囊） ========== */
.tabs-wrap {
  flex-shrink: 0;
  padding: 16rpx 24rpx 8rpx;
}

.tabs {
  display: flex;
  gap: 6rpx;
  padding: 6rpx;
  background: #eceff4;
  border-radius: 20rpx;
}

.tab {
  flex: 1;
  height: 64rpx;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: 16rpx;
  transition: background 0.2s;
}

.tab.active {
  background: #ffffff;
  box-shadow: 0 2rpx 10rpx rgba(17, 24, 39, 0.08);
}

.tab-label {
  font-size: 25rpx;
  color: #6b7280;
}

.tab.active .tab-label {
  color: #3b5bdb;
  font-weight: 600;
}

/* ========== 列表 ========== */
.list {
  flex: 1;
  min-height: 0;
  padding: 8rpx 0 0;
  box-sizing: border-box;
}

.card {
  padding: 26rpx 28rpx;
  margin: 0 24rpx 20rpx;
  background: #ffffff;
  border-radius: 24rpx;
  box-shadow: 0 4rpx 16rpx rgba(17, 24, 39, 0.05);
}

/* 卡头 */
.card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16rpx;
  padding-bottom: 16rpx;
  border-bottom: 1rpx solid #f3f5f9;
}

.po-no {
  font-size: 27rpx;
  font-weight: 600;
  color: #1f2937;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  letter-spacing: 0.5rpx;
}

/* 状态标签（999） */
.sc-tag {
  font-size: 22rpx;
  font-weight: 500;
  padding: 6rpx 16rpx;
  border-radius: 999rpx;
  flex-shrink: 0;
}
.sc-tag-gray { background: #f3f4f6; color: #8a94a6; }
.sc-tag-green { background: #e9f9f1; color: #0e9f6e; }
.sc-tag-orange { background: #fff4e5; color: #b45309; }
.sc-tag-blue { background: #e8edff; color: #3b5bdb; }
.sc-tag-red { background: #fdecec; color: #d64545; }

.mode-row { margin-top: 12rpx; }

.mode-tag {
  display: inline-flex;
  align-items: center;
  padding: 6rpx 16rpx;
  border-radius: 999rpx;
  font-size: 21rpx;
  font-weight: 500;
}

.mode-wms { background: #e8edff; color: #3b5bdb; }
.mode-direct { background: #e9f9f1; color: #0e9f6e; }

/* 供应商信息 */
.meta-block {
  margin-top: 16rpx;
  padding: 16rpx 20rpx;
  background: #f8f9fb;
  border-radius: 16rpx;
}

.meta-row {
  display: flex;
  align-items: baseline;
  gap: 16rpx;
}

.meta-row + .meta-row { margin-top: 8rpx; }

.meta-label {
  flex-shrink: 0;
  width: 120rpx;
  font-size: 22rpx;
  color: #8a94a6;
}

.meta-value {
  flex: 1;
  font-size: 24rpx;
  color: #1f2937;
  font-weight: 500;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

/* 商品明细 */
.goods-block { margin-top: 8rpx; }

.goods-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 20rpx 0 4rpx;
}

.goods-title {
  font-size: 26rpx;
  font-weight: 600;
  color: #1f2937;
}

.goods-count {
  font-size: 22rpx;
  color: #9aa3b2;
}

.goods-item {
  padding: 20rpx 0;
  border-bottom: 1rpx solid #f3f5f9;
}

.goods-item:last-child {
  border-bottom: none;
  padding-bottom: 8rpx;
}

.goods-name {
  display: block;
  font-size: 27rpx;
  color: #1f2937;
  font-weight: 500;
  line-height: 1.4;
}

.goods-spec {
  display: block;
  margin-top: 4rpx;
  font-size: 22rpx;
  color: #9aa3b2;
}

/* 数量行 */
.qty-line {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 12rpx;
  margin-top: 14rpx;
}

.qty-pill {
  padding: 6rpx 16rpx;
  background: #f2f4f8;
  border-radius: 999rpx;
  font-size: 21rpx;
  color: #6b7280;
}

.qty-pill-done {
  background: #e9f9f1;
  color: #0e9f6e;
  font-weight: 600;
}

.qty-pill-bad {
  background: #fdecec;
  color: #d64545;
  font-weight: 600;
}

.qty-diff {
  display: block;
  margin-top: 10rpx;
  font-size: 22rpx;
  font-weight: 600;
}

.diff-short { color: #d64545; }
.diff-over { color: #b45309; }

.batch-line {
  display: block;
  margin-top: 8rpx;
  font-size: 22rpx;
  color: #8a94a6;
}

.qty-receive {
  display: flex;
  align-items: center;
  gap: 12rpx;
  margin-left: auto;
}

.qty-receive-label {
  font-size: 22rpx;
  color: #8a94a6;
}

.qty-receive-value {
  font-size: 26rpx;
  font-weight: 600;
  color: #0e9f6e;
}

/* 步进器（胶囊） */
.stepper {
  display: flex;
  align-items: center;
  height: 56rpx;
  border: 1rpx solid #e5e9f0;
  border-radius: 999rpx;
  overflow: hidden;
  background: #fff;
}

.step-btn {
  width: 56rpx;
  height: 56rpx;
  display: flex;
  align-items: center;
  justify-content: center;
  background: transparent;
  font-size: 28rpx;
  color: #3b5bdb;
  flex-shrink: 0;
}

.step-btn:active {
  background: #e8edff;
}

.step-input {
  width: 80rpx;
  height: 56rpx;
  text-align: center;
  font-size: 24rpx;
  color: #1f2937;
  border-left: 1rpx solid #e5e9f0;
  border-right: 1rpx solid #e5e9f0;
  box-sizing: border-box;
}

.step-input.diff-short { color: #d64545; background: #fdecec; }
.step-input.diff-over { color: #b45309; background: #fff4e5; }

/* 验收结果（合格/不合格 + 破损 + 差异原因） */
.accept-block {
  margin-top: 16rpx;
  padding: 16rpx 20rpx;
  background: #f8f9fb;
  border-radius: 16rpx;
}

.accept-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 16rpx;
}

.accept-row + .accept-row { margin-top: 12rpx; }

.accept-label {
  width: 140rpx;
  flex-shrink: 0;
  font-size: 22rpx;
  color: #8a94a6;
}

.accept-toggle {
  display: flex;
  gap: 8rpx;
}

.accept-opt {
  padding: 8rpx 24rpx;
  border-radius: 999rpx;
  background: #ffffff;
  border: 1rpx solid #e5e9f0;
  font-size: 22rpx;
  color: #6b7280;
}

.accept-opt.active {
  background: #e9f9f1;
  border-color: #a7ebc8;
  color: #0e9f6e;
  font-weight: 600;
}

.accept-opt.opt-danger.active {
  background: #fdecec;
  border-color: #f7bcbc;
  color: #d64545;
}

.accept-input {
  width: 120rpx;
  height: 52rpx;
  background: #fff;
  border: 1rpx solid #e5e9f0;
  border-radius: 999rpx;
  text-align: center;
  font-size: 22rpx;
  color: #1f2937;
}

.accept-hint {
  font-size: 20rpx;
  color: #9aa3b2;
}

.accept-picker {
  min-width: 260rpx;
  height: 52rpx;
  line-height: 52rpx;
  padding: 0 20rpx;
  background: #fff;
  border: 1rpx solid #e5e9f0;
  border-radius: 999rpx;
  font-size: 22rpx;
  color: #1f2937;
}

.accept-picker.placeholder { color: #9aa3b2; }

/* 包装物核对 */
.pack-block {
  margin-top: 16rpx;
  padding: 16rpx 20rpx;
  background: #f8f9fb;
  border-radius: 16rpx;
}

.pack-head {
  display: block;
  font-size: 22rpx;
  font-weight: 600;
  color: #4b5563;
}

.pack-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 16rpx;
  margin-top: 12rpx;
}

.pack-label {
  width: 140rpx;
  flex-shrink: 0;
  font-size: 22rpx;
  color: #8a94a6;
}

.pack-agreed {
  font-size: 22rpx;
  color: #9aa3b2;
}

.pack-actual {
  font-size: 22rpx;
  font-weight: 500;
  color: #0e9f6e;
}

.pack-deposit {
  margin-left: auto;
  font-size: 22rpx;
  font-weight: 500;
  color: #b45309;
}

.pack-input {
  width: 120rpx;
  height: 52rpx;
  background: #fff;
  border: 1rpx solid #e5e9f0;
  border-radius: 999rpx;
  text-align: center;
  font-size: 22rpx;
  color: #1f2937;
}

/* 配送提示 */
.tip-row {
  margin-top: 16rpx;
  padding: 14rpx 20rpx;
  border-radius: 16rpx;
  font-size: 22rpx;
  line-height: 1.5;
}

.tip-wms {
  background: #e8edff;
  color: #3b5bdb;
}

.tip-direct {
  background: #e8edff;
  color: #3b5bdb;
}

/* 备注 */
.remark-box {
  margin-top: 16rpx;
  padding: 16rpx 20rpx;
  background: #f8f9fb;
  border-radius: 16rpx;
}

.remark-label {
  display: block;
  font-size: 22rpx;
  font-weight: 600;
  color: #4b5563;
}

.remark-input {
  width: 100%;
  height: 96rpx;
  margin-top: 8rpx;
  font-size: 24rpx;
  color: #1f2937;
  line-height: 1.5;
}

/* 操作按钮（999 胶囊） */
.card-foot {
  display: flex;
  gap: 16rpx;
  margin-top: 20rpx;
}

.btn-line {
  flex: 1;
  height: 72rpx;
  display: flex;
  align-items: center;
  justify-content: center;
  background: #f2f4f8;
  border-radius: 999rpx;
  font-size: 25rpx;
  font-weight: 500;
  color: #6b7280;
}

.btn-line:active {
  background: #e8ebf0;
}

.btn-primary {
  flex: 1.6;
  height: 72rpx;
  display: flex;
  align-items: center;
  justify-content: center;
  background: linear-gradient(135deg, #4f6ef7, #3b5bdb);
  border-radius: 999rpx;
  font-size: 25rpx;
  font-weight: 600;
  color: #ffffff;
  box-shadow: 0 4rpx 12rpx rgba(59, 91, 219, 0.22);
}

.btn-primary:active {
  opacity: 0.9;
}

/* 收货与异常处理结果 */
.result-block {
  margin-top: 16rpx;
  padding: 16rpx 20rpx;
  background: #f8f9fb;
  border-radius: 16rpx;
}

.result-row {
  display: flex;
  align-items: flex-start;
  gap: 16rpx;
}

.result-row + .result-row { margin-top: 10rpx; }

.result-label {
  width: 140rpx;
  flex-shrink: 0;
  font-size: 22rpx;
  color: #8a94a6;
}

.result-value {
  flex: 1;
  font-size: 23rpx;
  color: #1f2937;
  line-height: 1.5;
  word-break: break-all;
}

.result-value.is-danger { color: #d64545; }

/* 已收货 */
.received-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16rpx;
  margin-top: 20rpx;
  padding: 16rpx 20rpx;
  background: #e9f9f1;
  border-radius: 16rpx;
}

.received-left {
  display: flex;
  align-items: baseline;
  gap: 16rpx;
  min-width: 0;
}

.received-more {
  display: flex;
  align-items: center;
  gap: 4rpx;
  flex-shrink: 0;
}

.received-more-text {
  font-size: 22rpx;
  color: #0e9f6e;
}

.received-text {
  font-size: 24rpx;
  font-weight: 500;
  color: #0e9f6e;
}

.received-time {
  font-size: 22rpx;
  color: #8a94a6;
}

/* 加载提示 */
.load-tip {
  padding: 24rpx 0;
  text-align: center;
  font-size: 23rpx;
  color: #9aa3b2;
}

.bottom-space {
  height: calc(140rpx + env(safe-area-inset-bottom));
}
</style>
