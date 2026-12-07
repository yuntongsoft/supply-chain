<template>
  <view class="quote-detail-page">
    <scroll-view class="content-area" scroll-y>
      <!-- 询价单信息卡片 -->
      <view class="info-card">
        <view class="info-header">
          <view class="inquiry-info">
            <text class="inquiry-title">{{ inquiryData.title }}</text>
            <text class="inquiry-no">单号: {{ inquiryData.orderNo }}</text>
          </view>
        </view>
        <view class="info-meta">
          <view class="meta-item">
            <text class="meta-label">截止日期</text>
            <text class="meta-value deadline">{{ inquiryData.deadline }}</text>
          </view>
          <view class="meta-item">
            <text class="meta-label">剩余时间</text>
            <text class="meta-value countdown">{{ inquiryData.countdown }}</text>
          </view>
        </view>
      </view>

      <!-- 报价信息（报价单级别） -->
      <view class="info-card">
        <view class="info-header">
          <view class="inquiry-info">
            <text class="inquiry-title">报价信息</text>
          </view>
        </view>
        
        <!-- 供货周期 -->
        <view class="form-group">
          <text class="form-label">供货周期</text>
          <picker mode="selector"
                  :range="supplyOptions"
                  range-key="label"
                  @change="onSupplyChange">
            <view class="picker-display" :class="{ 'placeholder': !supplyCycle }">
              <text>{{ supplyCycleLabel || '请选择供货周期' }}</text>
              <view class="picker-arrow" />
            </view>
          </picker>
        </view>

        <!-- 配送方式 -->
        <view class="form-group">
          <text class="form-label">配送方式</text>
          <picker mode="selector"
                  :range="deliveryOptions"
                  range-key="label"
                  @change="onDeliveryChange">
            <view class="picker-display" :class="{ 'placeholder': !deliveryMode }">
              <text>{{ deliveryModeLabel || '请选择配送方式' }}</text>
              <view class="picker-arrow" />
            </view>
          </picker>
        </view>
      </view>

      <!-- 报价识别：表格由服务端本地读格，不依赖模型，所以入口不受开关与模型就绪影响；
           图片与 PDF 才按 utils/supplier-ai-entrance 的判定收放 -->
      <view v-if="productList.length && (aiVisionReady || sheetPickable)" class="info-card">
        <view class="info-header">
          <view class="inquiry-info">
            <text class="inquiry-title">识别报价单</text>
          </view>
        </view>
        <button class="btn-recognize" :loading="recognizing" :disabled="recognizing || submitting"
                @tap="startRecognize">{{ recognizing ? '识别中...' : '上传报价单识别' }}</button>
        <text class="recognize-hint">{{ recognizeHint }}</text>
        <view v-if="recognitionMessage" class="recognize-notice">
          <text>{{ recognitionMessage }}</text>
        </view>
        <view v-if="unmatchedRows.length" class="unmatched-list">
          <text class="unmatched-title">未填入的商品（{{ unmatchedRows.length }}）</text>
          <view v-for="(row, rowIndex) in unmatchedRows" :key="rowIndex" class="unmatched-item">
            <text class="unmatched-name">{{ row.sourceName || '未命名行' }}</text>
            <text class="unmatched-reason">{{ row.reason }}</text>
          </view>
        </view>
      </view>

      <!-- 商品列表 -->
      <view v-for="(product, index) in productList" :key="product.id"
            class="product-card">
        <view class="product-header">
          <view class="package-icon-wrapper">
            <image class="package-icon-img" src="/static/icon/goods.png" mode="aspectFit" />
          </view>
          <text class="product-title">商品{{ index + 1 }}: {{ product.name }}</text>
        </view>

        <view class="form-content">
          <!-- 价格和数量 -->
          <view class="form-row-inline" :class="{ 'single-col': isDirectInquiry }">
            <view class="form-group">
              <view class="form-label-row">
                <text class="form-label">报价单价 (元/{{ getDictLabelStr('product_unit', product.unit) }})</text>
                <text v-if="product._aiPrice" class="ai-tag">识别填入</text>
              </view>
              <!-- 不用 v-model，输入时清洗并做字段级报错（负号/超 8 位整数/超 2 位小数） -->
              <input class="form-input price-input"
                     :value="product.unitPrice"
                     placeholder="请输入单价"
                     type="digit"
                     @input="onPriceInput(product, $event)" />
              <text v-if="product._aiPrice && product._aiBasePrice" class="ai-diff">
                原填 {{ product._aiBasePrice }}，已改为 {{ product.unitPrice }}
              </text>
              <text v-if="product._priceError" class="field-error">{{ product._priceError }}</text>
            </view>
            <!-- 直接询价模式无需求量，不显示 -->
            <view class="form-group" v-if="!isDirectInquiry">
              <text class="form-label">需求量 ({{ getDictLabelStr('product_unit', product.unit) }})</text>
              <input class="form-input readonly-input"
                     :value="product.quantity"
                     disabled />
            </view>
          </view>

          <!-- 最大供货量 -->
          <view class="form-group">
            <view class="form-label-row">
              <text class="form-label">最大供货量 ({{ getDictLabelStr('product_unit', product.unit)}})</text>
              <text v-if="product._aiQty" class="ai-tag">识别填入</text>
            </view>
            <!-- 输入清洗 + 字段级报错 -->
            <input class="form-input"
                   :value="product.maxSupplyQuantity"
                   :placeholder="isDirectInquiry ? '请输入最大供货量' : '请输入最大供货量，不填则默认为需求量'"
                   type="digit"
                   @input="onMaxQtyInput(product, $event)" />
            <text v-if="product._aiQty && product._aiBaseQty" class="ai-diff">
              原填 {{ product._aiBaseQty }}，已改为 {{ product.maxSupplyQuantity }}
            </text>
            <text v-if="product._qtyError" class="field-error">{{ product._qtyError }}</text>
          </view>

          <!-- 商品备注 -->
          <view class="form-group" v-if="product.remark">
            <text class="form-label">备注</text>
            <view class="remark-display">
              <text>{{ product.remark }}</text>
            </view>
          </view>

          <!-- 质保方案 -->
          <view class="form-group">
            <view class="form-label-row">
              <text class="form-label">质保方案</text>
              <text v-if="product._aiWarranty" class="ai-tag">识别填入</text>
            </view>
            <picker mode="selector"
                    :range="warrantyOptions"
                    range-key="label"
                    @change="onWarrantyChange($event, index)">
              <view class="picker-display" :class="{ 'placeholder': !product.warranty }">
                <text>{{ product.warrantyLabel || '请选择质保方案' }}</text>
                <view class="picker-arrow" />
              </view>
            </picker>
            <text v-if="product._aiWarranty && product._aiBaseWarranty" class="ai-diff">
              原选 {{ product._aiBaseWarranty }}，已改为 {{ product.warrantyLabel }}
            </text>
          </view>

          <!-- 识别结果的行级说明：越界值与认不出的质保都要点名，不能静默留空当成没填 -->
          <view v-if="product._aiNote" class="ai-note">
            <text>识别提示：{{ product._aiNote }}</text>
          </view>
          <view v-if="product._aiRemark" class="ai-remark">
            <text>报价单这一行的备注：{{ product._aiRemark }}</text>
          </view>

          <!-- 商品素材上传 -->
          <view class="form-group">
            <text class="form-label">商品素材 (图片/视频)</text>
            <view class="upload-section">
              <view class="upload-btn" @tap="uploadMaterial(index)">
                <text class="upload-icon">+</text>
                <text class="upload-text">上传实拍</text>
              </view>
              <view v-for="(img, imgIndex) in product.images"
                    :key="imgIndex"
                    class="image-preview">
                <video v-if="product.materialTypes[imgIndex] === 'video'"
                       :src="img"
                       class="preview-img"
                       object-fit="cover"
                       :controls="false"
                       @error="onMaterialError(index, imgIndex)" />
                <image v-else :src="img" mode="aspectFill" class="preview-img" @error="onMaterialError(index, imgIndex)" />
                <view class="delete-overlay" @tap.stop="deleteImage(index, imgIndex)">
                  <text class="delete-icon">×</text>
                </view>
              </view>
            </view>
          </view>
        </view>
      </view>

      <!-- 商品按绑定关系分派，全部转派给其它供应商时给出说明，避免只剩表单无法提交 -->
      <view v-if="!productList.length" class="empty-quote">
        <text class="empty-quote-text">本询价单没有分派给您的商品</text>
      </view>

      <!-- 其它说明 -->
      <view class="remark-card">
        <text class="remark-title">其它说明</text>
        <textarea class="form-textarea"
                  v-model="remark"
                  placeholder="请填写质保方案、售后服务说明等..."
                  maxlength="500" />
        <text class="char-count">{{ remark.length }}/500</text>
      </view>

      <!-- 底部占位 -->
      <view class="bottom-spacer"></view>
    </scroll-view>

    <!-- 底部操作按钮 -->
    <view class="bottom-actions">
      <button class="btn-submit" :loading="submitting" :disabled="submitting" @tap="submitQuoteData">提交报价</button>
    </view>
  </view>
</template>
<script setup>
import { ref, computed } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import { getSupplierInquiryDetail, submitQuote, uploadQuoteMaterial, getFilePreviewUrl, recognizeQuoteAttachment } from '../../../utils/supplier-api'
import { getDictLabel, getDictItems, getUnitLabel, loadAllDict } from '../../../utils/dict'
import { isAiTaskReady, loadSupplierAiEntrances } from '../../../utils/supplier-ai-entrance'

const inquiryId = ref('')
const remark = ref('')
const supplyCycle = ref('')
const supplyCycleLabel = ref('')
const deliveryMode = ref('')
const deliveryModeLabel = ref('')
const submitting = ref(false)

// 报价识别：图片与 PDF 要不要给只在 utils/supplier-ai-entrance 一处判定，页面不读开关也不读模型配置；
// 表格通道由服务端本地读格，没有视觉模型也照用，所以不能拿同一个位把整卡关掉
const recognizing = ref(false)
const recognition = ref(null)
const recognitionMessage = ref('')
const aiVisionReady = computed(() => isAiTaskReady('quote_ocr'))
// 取表格/PDF 文件只在微信小程序与 H5 有对应 API；其他端连图片都要看模型位，
// 两个通道都没有时识别卡就不出现，不能留一个点了没反应的按钮
let sheetPickable = true
// #ifndef MP-WEIXIN || H5
sheetPickable = false
// #endif
const recognizeHint = computed(() => aiVisionReady.value
  ? '支持拍摄报价单图片，或选择 xls、xlsx、csv 表格与 PDF 报价单；识别结果会覆盖已填的单价、供货量与质保并标出「识别填入」，提交前请逐项核对'
  : '支持 xls、xlsx、csv 报价单表格，由服务器本地读出并预填；识别结果会覆盖已填的单价、供货量与质保并标出「识别填入」，提交前请逐项核对')
const unmatchedRows = computed(() => (recognition.value && recognition.value.unmatched) || [])

// 供货周期与配送方式的可选项以字典为准：不同业态的周期档位与配送方式并不相同，
// 在这里写死会让新增业态的报价项落进字典里不存在的码值，详情页就翻译不出来。
// 下面两份只作为字典未加载时（离线/接口异常）的兜底，值必须与初始化脚本保持一致。
const FALLBACK_SUPPLY_OPTIONS = [
  { label: 'T+1 (次日达)', value: 'T+1' },
  { label: 'T+2 (隔日达)', value: 'T+2' },
  { label: 'T+3 (3天内)', value: 'T+3' },
  { label: 'T+7 (一周内)', value: 'T+7' },
  { label: 'T+15 (半月内)', value: 'T+15' }
]

const FALLBACK_DELIVERY_OPTIONS = [
  { label: '快递配送', value: 'EXPRESS' },
  { label: '物流配送', value: 'LOGISTICS' },
  { label: '自提', value: 'SELF_PICKUP' },
  { label: '送货上门', value: 'DOOR_TO_DOOR' }
]

const supplyOptions = ref(FALLBACK_SUPPLY_OPTIONS.map(o => ({ ...o })))
const deliveryOptions = ref(FALLBACK_DELIVERY_OPTIONS.map(o => ({ ...o })))

/**
 * 用字典项覆盖内置兜底；字典为空时保留兜底，避免弱网下下拉直接变空、无法报价
 */
function applyDictOptions() {
  const supplyItems = getDictItems('supply_cycle')
  if (supplyItems.length > 0) {
    supplyOptions.value = supplyItems.map(i => ({ label: i.itemLabel, value: i.itemValue || i.itemCode }))
  }
  const deliveryItems = getDictItems('delivery_mode')
  if (deliveryItems.length > 0) {
    deliveryOptions.value = deliveryItems.map(i => ({ label: i.itemLabel, value: i.itemValue || i.itemCode }))
  }
}

const warrantyOptions = ref([
  { label: '无质保', value: 'NONE' },
  { label: '7天质保', value: 'DAYS_7' },
  { label: '15天质保', value: 'DAYS_15' },
  { label: '30天质保', value: 'DAYS_30' },
  { label: '90天质保', value: 'DAYS_90' },
  { label: '180天质保', value: 'DAYS_180' },
  { label: '一年质保', value: 'YEAR_1' }
])

const inquiryData = ref({
  title: '',
  orderNo: '',
  deadline: '',
  countdown: '',
  inquiryMode: ''
})
const isDirectInquiry = computed(() => inquiryData.value.inquiryMode === '2')
const productList = ref([])

function getDictLabelStr(categoryCode, value){
  // 单位统一通过字典展示，缺项时用内置中文兜底
  if (categoryCode === 'product_unit') return getUnitLabel(value)
  return getDictLabel(categoryCode, value, value)
}

// 与后端 @Digits(integer=8, fraction=2) / @DecimalMin 对齐的输入清洗
const PRICE_MAX_INT = 8
const PRICE_MIN = 0.01
// 合法格式：1~8 位整数 + 可选 1~2 位小数
const DECIMAL_PATTERN = /^\d{1,8}(\.\d{1,2})?$/

/**
 * 清洗金额/数量文本：去掉负号与非数字字符、只保留一个小数点、截断超长整数/小数
 * @returns {{ value: string, truncated: boolean }}
 */
function sanitizeDecimal(raw) {
  let s = String(raw == null ? '' : raw)
  // 负号/空格/字母等全部剔除（部分平台数字键盘/粘贴仍可带入）
  s = s.replace(/[^\d.]/g, '')
  // 只保留第一个小数点
  const firstDot = s.indexOf('.')
  if (firstDot !== -1) {
    s = s.slice(0, firstDot + 1) + s.slice(firstDot + 1).replace(/\./g, '')
  }
  let [intPart, fracPart] = s.split('.')
  let truncated = false
  if (intPart && intPart.length > PRICE_MAX_INT) {
    intPart = intPart.slice(0, PRICE_MAX_INT)
    truncated = true
  }
  if (fracPart != null && fracPart.length > 2) {
    fracPart = fracPart.slice(0, 2)
    truncated = true
  }
  return { value: fracPart != null ? intPart + '.' + fracPart : intPart, truncated }
}

/**
 * 部分 H5 容器会把 input 值经 float32 中转，1.2 会变成 1.2000000476837158，
 * 直接展示/提交会被后端 @Digits(8,2) 拒绝。小数超过 2 位且按 2 位取整后尾差极小，
 * 判定为精度噪声，直接还原成 2 位小数；用户真输入 1.234 仍走截断提示。
 */
function normalizeFloatNoise(raw) {
  const s = String(raw == null ? '' : raw).trim()
  if (!/^\d+(?:\.\d+)?$/.test(s)) return s
  const dot = s.indexOf('.')
  if (dot === -1) return s
  if (s.length - dot - 1 <= 2) return s
  const rounded = (Math.round(parseFloat(s) * 100) / 100).toFixed(2)
  if (Math.abs(parseFloat(s) - parseFloat(rounded)) < 0.005) {
    return rounded
  }
  return s
}

/** 提交前统一按 2 位小数取整，避免 float 噪声进后端 */
function round2(value) {
  const num = Number(value)
  if (!isFinite(num)) return 0
  return Math.round(num * 100) / 100
}

/** 回填值是字符串形态，12.50 与 12.5 是同一个数：按字符串判改动会让供应商去核对一处没变的价 */
function sameAmount(current, next) {
  const a = parseFloat(current)
  const b = parseFloat(next)
  if (isFinite(a) && isFinite(b)) return a === b
  return String(current) === String(next)
}

function onPriceInput(product, e) {
  const raw = e && e.detail ? String(e.detail.value || '') : ''
  const negative = raw.trim().startsWith('-')
  // 部分 H5 容器会把输入值经 float32 中转（1.2 → 1.2000000476837158），先还原再清洗
  const { value, truncated } = sanitizeDecimal(normalizeFloatNoise(raw))
  product.unitPrice = value
  // 手工改过就撤掉徽标：识别结论已经不是当前值，继续显示「识别填入」会误导核对
  product._aiPrice = false
  product._aiBasePrice = ''
  // 负号不能只看红字，必须留下硬失败标记，否则 validateForm 会把截断后的正数当合法值提交
  product._priceNegative = negative
  if (negative) {
    product._priceError = '单价不能为负数，请重新输入'
  } else if (value && parseFloat(value) < PRICE_MIN) {
    product._priceError = '单价不能低于 ' + PRICE_MIN + ' 元'
  } else if (truncated) {
    product._priceError = '单价最多 8 位整数、2 位小数，已自动截断'
  } else {
    product._priceError = ''
  }
}

function onMaxQtyInput(product, e) {
  const raw = e && e.detail ? String(e.detail.value || '') : ''
  const negative = raw.trim().startsWith('-')
  const { value, truncated } = sanitizeDecimal(normalizeFloatNoise(raw))
  product.maxSupplyQuantity = value
  product._aiQty = false
  product._aiBaseQty = ''
  product._qtyNegative = negative
  if (negative) {
    product._qtyError = '最大供货量不能为负数，请重新输入'
  } else if (value !== '' && parseFloat(value) <= 0) {
    // 填 0 时即时提示
    product._qtyError = '最大供货量需大于 0'
  } else if (truncated) {
    product._qtyError = '最大供货量最多 8 位整数、2 位小数，已自动截断'
  } else {
    product._qtyError = ''
  }
}

async function loadData() {
  try {
    // 下拉档位由字典决定，先确保字典可用再渲染，避免用兜底值与库里已存的报价对不上
    try {
      await loadAllDict()
    } catch (e) {
      console.error('字典加载失败，供货周期/配送方式使用内置兜底', e)
    }
    applyDictOptions()

    // 参数在 onLoad 中读取（H5 下 getCurrentPages() 实例无 options 属性）
    if (inquiryId.value) {
      
      const res = await getSupplierInquiryDetail(inquiryId.value)
      if (res.code === 200) {
        const data = res.data
        inquiryData.value.title = data.title
        inquiryData.value.orderNo = data.orderNo
        inquiryData.value.deadline = data.deadlineText
        inquiryData.value.countdown = data.countdown
        inquiryData.value.inquiryMode = data.inquiryMode || ''
        
        if (data.items && data.items.length > 0) {
          productList.value = data.items.map(item => ({
            id: item.id,
            inquiryItemId: item.id,
            productId: item.productId,
            name: item.productName,
            productCode: item.productCode,
            specification: item.specification,
            quantity: item.quantity,
            unit: item.unit,
            remark: item.remark || '',
            unitPrice: '',
            maxSupplyQuantity: '',
            // 字段级错误提示
            _priceError: '',
            _qtyError: '',
            // 负号输入留下硬失败标记，validateForm 必须拦下
            _priceNegative: false,
            _qtyNegative: false,
            // 识别结果的行级说明与附件里的备注原文
            _aiNote: '',
            _aiRemark: '',
            // 字段级「识别填入」徽标，与改动前的原值（供应商已手填过时用来回显差异）
            _aiPrice: false,
            _aiQty: false,
            _aiWarranty: false,
            _aiBasePrice: '',
            _aiBaseQty: '',
            _aiBaseWarranty: '',
            warranty: '',
            warrantyLabel: '',
            images: [],
            // 与 images 一一对应，记下本机临时文件：远端地址加载失败时回退到这里
            materialLocals: [],
            // 与 images 一一对应，记录素材类型（image/video），删除时按类型回删素材 ID
            materialTypes: [],
            materialIds: [],
            videoIds: []
          }))
        }
        
        if (data.supplyRequirement) {
          remark.value = data.supplyRequirement
        }
      }
    }
  } catch (e) {
    console.error('加载询价详情失败', e)
  }
}

function onSupplyChange(e) {
  const selected = supplyOptions.value[e.detail.value]
  supplyCycle.value = selected.value
  supplyCycleLabel.value = selected.label
}

function onDeliveryChange(e) {
  const selected = deliveryOptions.value[e.detail.value]
  deliveryMode.value = selected.value
  deliveryModeLabel.value = selected.label
}

function onWarrantyChange(e, index) {
  const selected = warrantyOptions.value[e.detail.value]
  const product = productList.value[index]
  product.warranty = selected.value
  product.warrantyLabel = selected.label
  product._aiWarranty = false
  product._aiBaseWarranty = ''
}

/** 一次进页面只告知一次，重复识别不再弹窗 */
let aiNoticeShown = false

function startRecognize() {
  if (recognizing.value) {
    return
  }
  if (aiNoticeShown) {
    chooseRecognitionFile()
    return
  }
  // 口径与供应商隐私页一致：表格整份都在本地读，只有列名那一行会在对不齐时出境，单价与数量从不送模型
  const tableNote = '表格由服务器本地读格，单价与数量不外发，只在列名对不上时把首行的列名送给模型识别一次'
  uni.showModal({
    title: '识别报价单',
    content: (aiVisionReady.value ? '报价单图片与 PDF 会提交给系统配置的模型识别；' : '') + tableNote
      + '。识别结果只作为预填，提交前仍需你逐项核对。是否继续？',
    confirmText: '继续',
    confirmColor: '#3b5bdb',
    success: (res) => {
      if (res.confirm) {
        aiNoticeShown = true
        chooseRecognitionFile()
      }
    }
  })
}

function chooseRecognitionFile() {
  const channels = []
  if (aiVisionReady.value) {
    channels.push({ label: '拍摄或选择图片', pick: pickImage })
  }
  if (sheetPickable) {
    channels.push({
      label: aiVisionReady.value ? '选择报价单表格或 PDF' : '选择报价单表格',
      pick: pickSheet
    })
  }
  if (channels.length === 1) {
    channels[0].pick()
    return
  }
  uni.showActionSheet({
    itemList: channels.map((channel) => channel.label),
    success: (res) => channels[res.tapIndex].pick()
  })
}

function pickImage() {
  // #ifdef H5
  uni.chooseImage({
    count: 1,
    // 压缩会把表格里的数字糊掉，原图交给后端缩放重编码
    sizeType: ['original'],
    sourceType: ['album', 'camera'],
    success: (res) => runRecognize((res.tempFilePaths || [])[0]),
    fail: (err) => toastPickFail(err, '选择图片失败')
  })
  return
  // #endif
  // #ifndef H5
  uni.chooseMedia({
    count: 1,
    mediaType: ['image'],
    sourceType: ['album', 'camera'],
    success: (res) => {
      const file = (res.tempFiles || [])[0]
      runRecognize(file && file.tempFilePath)
    },
    fail: (err) => toastPickFail(err, '选择图片失败')
  })
  // #endif
}

/**
 * 表格与 PDF 通道：小程序只能从微信会话里取文件，H5 用文件选择框。
 * MP 不传 extension 过滤——微信在部分安卓版本上会让过滤器失效甚至选不到文件，
 * 格式最终由后端判定，选错了会得到一句写明支持范围的提示。
 */
function pickSheet() {
  // #ifdef MP-WEIXIN
  wx.chooseMessageFile({
    count: 1,
    type: 'file',
    success: (res) => {
      const file = (res.tempFiles || [])[0]
      runRecognize(file && file.path, extOf(file && file.name))
    },
    fail: (err) => toastPickFail(err, '选择文件失败')
  })
  // #endif
  // #ifdef H5
  uni.chooseFile({
    count: 1,
    type: 'all',
    // 没有具备视觉能力的模型时 PDF 一定识别不了，在选择框这一层就挡掉，别等上传完再报错
    extension: aiVisionReady.value ? ['.xls', '.xlsx', '.csv', '.pdf'] : ['.xls', '.xlsx', '.csv'],
    success: (res) => {
      const file = (res.tempFiles || [])[0]
      runRecognize((file && file.path) || (res.tempFilePaths || [])[0], extOf(file && file.name))
    },
    fail: (err) => toastPickFail(err, '选择文件失败')
  })
  // #endif
}

function extOf(name) {
  const text = String(name || '')
  const dot = text.lastIndexOf('.')
  return dot > 0 ? text.slice(dot + 1).toLowerCase() : ''
}

function toastPickFail(err, fallback) {
  const msg = (err && err.errMsg) || ''
  if (msg.indexOf('cancel') >= 0) {
    return
  }
  console.error('选择报价附件失败', err)
  uni.showToast({ title: fallback, icon: 'none' })
}

async function runRecognize(filePath, fileExt) {
  if (!filePath) {
    return
  }
  recognizing.value = true
  recognitionMessage.value = ''
  uni.showLoading({ title: '识别中，请稍候', mask: true })
  try {
    const data = await recognizeQuoteAttachment(inquiryId.value, filePath, fileExt)
    recognition.value = data || null
    applyRecognition(data || {})
  } catch (e) {
    console.error('报价识别失败', e)
    const reason = (e && (e.msg || e.message)) || '识别失败，请稍后重试'
    // 上一次识别填进去的值仍在表单里，对应的 aiTaskId 也就还得跟着提交，
    // 所以这里不清 recognition，只说明这次没成、上次的结果还算数
    recognitionMessage.value = recognition.value ? reason + '；上一次识别填入的值仍然保留' : reason
  } finally {
    uni.hideLoading()
    recognizing.value = false
  }
}

/**
 * 只回填后端确认过的值：越界单价、认不出的质保在服务端已置空并在 note 里点名，
 * 这里不拿 0 或字典外的码冒充供应商报过的数，也不静默跳过
 */
function applyRecognition(data) {
  productList.value.forEach((product) => {
    product._aiNote = ''
    product._aiRemark = ''
    product._aiPrice = false
    product._aiQty = false
    product._aiWarranty = false
    product._aiBasePrice = ''
    product._aiBaseQty = ''
    product._aiBaseWarranty = ''
  })
  const suggestions = data.items || []
  if (!suggestions.length) {
    recognitionMessage.value = data.aiMessage || '没能从附件里读出可填入的报价，请手工填写'
    return
  }
  let filled = 0
  let manual = 0
  suggestions.forEach((item) => {
    const product = productList.value.find(p => String(p.inquiryItemId) === String(item.inquiryItemId))
    // 后端只回本次可报的明细，对不上就不写，避免把价格填到别的商品上
    if (!product) {
      return
    }
    const notes = []
    let wrote = false
    if (item.unitPrice != null) {
      const next = String(item.unitPrice)
      // 原值与报价值相同就不算改动：差异行只在真的覆盖掉了供应商填过的数时出现
      product._aiBasePrice = product.unitPrice && !sameAmount(product.unitPrice, next) ? product.unitPrice : ''
      product.unitPrice = next
      product._aiPrice = true
      product._priceError = ''
      product._priceNegative = false
      wrote = true
    }
    if (item.maxSupplyQuantity != null) {
      const next = String(item.maxSupplyQuantity)
      product._aiBaseQty = product.maxSupplyQuantity && !sameAmount(product.maxSupplyQuantity, next) ? product.maxSupplyQuantity : ''
      product.maxSupplyQuantity = next
      product._aiQty = true
      product._qtyError = ''
      product._qtyNegative = false
      wrote = true
    }
    if (item.warranty) {
      const option = warrantyOptions.value.find(o => o.value === item.warranty)
      if (option) {
        product._aiBaseWarranty = product.warrantyLabel && product.warrantyLabel !== option.label ? product.warrantyLabel : ''
        product.warranty = option.value
        product.warrantyLabel = option.label
        product._aiWarranty = true
        wrote = true
      } else {
        notes.push('质保「' + item.warranty + '」不在本页选项里，请手工选择')
      }
    }
    if (item.note) {
      notes.push(item.note)
    }
    if (item.remark) {
      product._aiRemark = String(item.remark)
    }
    product._aiNote = notes.join('；')
    if (wrote) {
      filled++
    }
    if (notes.length) {
      manual++
    }
  })
  const parts = [filled ? '已填入 ' + filled + ' 件商品' : '附件里的行没有可读成单价或供货量的数值']
  if (manual) {
    parts.push(manual + ' 件需手工补充')
  }
  if (unmatchedRows.value.length) {
    parts.push(unmatchedRows.value.length + ' 行没有对应商品')
  }
  parts.push('提交前请逐项核对')
  // 服务端的补充说明（如 PDF 只读了前几页）在有回填行时同样要出现，不能被本地拼的统计顶掉
  const summary = parts.join('，')
  recognitionMessage.value = data.aiMessage ? data.aiMessage + '；' + summary : summary
}

/**
 * 素材在「离开本页后仍能看到」的场景下用的远端地址
 *
 * 上传响应里的 url 是 x-file-storage 的原始地址（/api/admin/file/download/xxx），
 * 打开它需要登录态，<image>/<video> 的请求不带 Token，必然 401 → 预览空白。
 * 能免登录访问的只有签名地址：优先用上传响应里已签好的 previewPath，缺失时
 * 再调一次 getFilePreviewUrl 补签；两者都拿不到时返回空串，由调用方继续用本地文件。
 *
 * 这两个地址的域名来自后端「对外访问地址」，供应商端可能连的是另一台入口，
 * 接口层（supplier-api）会把域名改写到当前服务器，页面不自行拼接域名。
 * 只适用于图片：免登录预览接口只放行图片类，视频地址必然 403，视频一直用本地文件。
 */
async function resolveMaterialPreviewUrl(uploadResult, fileId) {
  if (uploadResult && uploadResult.previewPath) {
    return uploadResult.previewPath
  }
  if (fileId) {
    try {
      const res = await getFilePreviewUrl(fileId)
      if (res && res.code === 200 && res.data) {
        return res.data
      }
    } catch (e) {
      console.error('获取素材预览地址失败', e)
    }
  }
  return ''
}

/**
 * 远端素材加载失败时回退到本机临时文件
 *
 * 签名过期、域名被网关拦下、H5 判成混合内容都会走到这里。文件是刚拍的，
 * 本地路径一定读得到，至少保证提交前能确认自己传的是哪一张。
 */
function onMaterialError(productIndex, imgIndex) {
  const product = productList.value[productIndex]
  const localPath = product.materialLocals && product.materialLocals[imgIndex]
  if (localPath && product.images[imgIndex] !== localPath) {
    product.images[imgIndex] = localPath
  }
}

/**
 * 上传单个素材（图片/视频）：上传→记 ID→上屏本地临时文件→后台补签名预览地址
 */
async function handleMaterialFile(index, file) {
  if (productList.value[index].images.length >= 3) {
    return
  }

  uni.showLoading({ title: '上传中...', mask: true })

  try {
    const uploadResult = (await uploadQuoteMaterial(file.tempFilePath)) || {}

    // 上传成功后，获取返回的文件ID
    const fileId = uploadResult.fileId || uploadResult.id
    const isVideo = file.fileType === 'video'
    const localPath = file.tempFilePath
    const product = productList.value[index]

    // 素材ID按类型分开记，提交报价时后端只认ID
    if (isVideo) {
      product.videoIds.push(fileId)
    } else {
      product.materialIds.push(fileId)
    }

    // 先把本机临时文件上屏：它不依赖网络、域名和签名，必定可见。
    // 远端签名地址以前直接当 src 用，域名不对/签名过期就是一片空白，
    // 用户只看到「上传成功」却看不到素材。
    product.images.push(localPath)
    product.materialLocals.push(localPath)
    product.materialTypes.push(isVideo ? 'video' : 'image')
    const slot = product.images.length - 1

    uni.hideLoading()
    uni.showToast({ title: '上传成功', icon: 'success' })

    // 远端地址在后台补上，拿到且该位置没被删/换过才替换；
    // 失败就继续用本地文件，不影响本页预览与提交。
    // 视频不换：后端免登录预览只放行图片类（preview 对 video 一律 403），
    // 换了反而把能播的本地文件换成打不开的地址
    if (!isVideo) {
      resolveMaterialPreviewUrl(uploadResult, fileId).then((remoteUrl) => {
        if (remoteUrl && product.images[slot] === localPath) {
          product.images[slot] = remoteUrl
        }
      })
    }
  } catch (err) {
    uni.hideLoading()
    console.error('上传失败', err)
    uni.showToast({ title: err.message || '上传失败', icon: 'none' })
  }
}

/**
 * 上传素材 - 默认直接打开相机
 * 用户如需从相册选择，可在相机界面切换
 */
function uploadMaterial(index) {
  // 判断已上传数量（图片最多3张）
  const uploadedImageCount = productList.value[index].images.length
  if (uploadedImageCount >= 3) {
    uni.showToast({ title: '最多上传3张图片', icon: 'none' })
    return
  }
  const remain = 3 - uploadedImageCount

  // uni.chooseMedia 仅小程序/App 支持，H5 调用会静默失败（无任何回调），
  // 因此 H5 下改用 chooseImage，保证供应商能上传实拍
  // #ifdef H5
  uni.chooseImage({
    count: remain,
    sizeType: ['compressed'],
    sourceType: ['camera', 'album'],
    success: async (res) => {
      const paths = res.tempFilePaths || []
      for (const path of paths) {
        await handleMaterialFile(index, { tempFilePath: path, fileType: 'image' })
      }
    },
    fail: (err) => {
      console.error('选择素材失败', err)
      if (err.errMsg !== 'chooseImage:fail cancel') {
        uni.showToast({ title: '选择图片失败', icon: 'none' })
      }
    }
  })
  return
  // #endif

  // #ifndef H5
  // 【方案一】强制默认打开相机
  // sourceType: ['camera'] 只保留相机，跳过选择菜单直接打开相机
  uni.chooseMedia({
    count: remain,
    mediaType: ['image', 'video'],
    sourceType: ['camera'],  // 只保留 camera
    maxDuration: 30,
    camera: 'back',
    success: async (res) => {
      const tempFiles = res.tempFiles || []
      for (const file of tempFiles) {
        await handleMaterialFile(index, file)
      }
    },
    fail: (err) => {
      console.error('打开相机失败', err)
      // 用户取消不提示错误
      if (err.errMsg !== 'chooseMedia:fail cancel') {
        uni.showToast({ title: '打开相机失败', icon: 'none' })
      }
    }
  })
  // #endif
}

function deleteImage(productIndex, imgIndex) {
  uni.showModal({
    title: '提示',
    content: '确定删除这张图片/视频吗？',
    success: (res) => {
      if (res.confirm) {
        const product = productList.value[productIndex]
        // images 里图片与视频混放，必须按 materialTypes 判断类型，
        // 用计数推断会错位删掉别人的素材 ID
        const isVideo = product.materialTypes[imgIndex] === 'video'
        const idIndex = isVideo
          ? product.materialTypes.slice(0, imgIndex).filter(t => t === 'video').length
          : product.materialTypes.slice(0, imgIndex).filter(t => t !== 'video').length

        product.images.splice(imgIndex, 1)
        product.materialTypes.splice(imgIndex, 1)
        // 本机临时文件列表与 images 一一对应，不跟着删会让后续下标整体错位
        if (product.materialLocals) {
          product.materialLocals.splice(imgIndex, 1)
        }
        if (isVideo) {
          product.videoIds.splice(idIndex, 1)
        } else {
          product.materialIds.splice(idIndex, 1)
        }
      }
    }
  })
}

function validateForm() {
  // 商品按商品-供应商绑定分派，本单商品可能已全部转派给其它供应商
  if (!productList.value.length) {
    uni.showToast({
      title: '本询价单没有分派给您的商品',
      icon: 'none'
    })
    return false
  }

  if (!supplyCycle.value) {
    uni.showToast({
      title: '请选择供货周期',
      icon: 'none'
    })
    return false
  }

  if (!deliveryMode.value) {
    uni.showToast({
      title: '请选择配送方式',
      icon: 'none'
    })
    return false
  }
  
  for (let i = 0; i < productList.value.length; i++) {
    const product = productList.value[i]
    // 负数已被清洗成正数，靠硬失败标记拦住
    if (product._priceNegative) {
      product._priceError = '单价不能为负数，请重新输入'
      uni.showToast({
        title: `商品${i + 1}的单价不能为负数`,
        icon: 'none'
      })
      return false
    }
    if (product._qtyNegative) {
      product._qtyError = '最大供货量不能为负数，请重新输入'
      uni.showToast({
        title: `商品${i + 1}的最大供货量不能为负数`,
        icon: 'none'
      })
      return false
    }
    // 单价格式/最低价校验（与后端 @DecimalMin("0.01")、@Digits(8,2) 对齐）
    const priceStr = String(product.unitPrice == null ? '' : product.unitPrice).trim()
    if (!priceStr) {
      product._priceError = '请输入报价单价'
      uni.showToast({
        title: `请输入商品${i + 1}的报价单价`,
        icon: 'none'
      })
      return false
    }
    if (!DECIMAL_PATTERN.test(priceStr) || parseFloat(priceStr) < PRICE_MIN) {
      product._priceError = '单价需大于 0，最多 8 位整数、2 位小数'
      uni.showToast({
        title: `商品${i + 1}单价格式不正确：需大于 0，最多 8 位整数、2 位小数`,
        icon: 'none'
      })
      return false
    }
    // 最大供货量非负校验；直接询价无需求量时必填
    const qtyStr = String(product.maxSupplyQuantity == null ? '' : product.maxSupplyQuantity).trim()
    if (qtyStr) {
      if (!DECIMAL_PATTERN.test(qtyStr) || parseFloat(qtyStr) <= 0) {
        product._qtyError = '最大供货量需大于 0，最多 8 位整数、2 位小数'
        uni.showToast({
          title: `商品${i + 1}最大供货量需大于 0，最多 8 位整数、2 位小数`,
          icon: 'none'
        })
        return false
      }
    } else if (isDirectInquiry.value) {
      product._qtyError = '请填写最大供货量'
      uni.showToast({
        title: `请填写商品${i + 1}的最大供货量`,
        icon: 'none'
      })
      return false
    }
	if (!product.images || product.images.length === 0) {
	  uni.showToast({
		title: `请为"${product.name}"上传商品素材（图片或视频）`,
		icon: 'none',
		duration: 3000
	  })
	  return false
	}
  }
  return true
}

async function submitQuoteData() {
  if (submitting.value || !validateForm()) {
    return
  }

  uni.showModal({
    title: '确认提交',
    content: '报价提交后将无法修改，是否继续？',
    confirmColor: '#3b5bdb',
    success: async (res) => {
      if (res.confirm && !submitting.value) {
        submitting.value = true
        let succeeded = false
        try {
          uni.showLoading({ title: '提交中...' })
          
          const quoteData = {
            inquiryId: parseInt(inquiryId.value),
            supplyCycle: supplyCycle.value,
            deliveryMode: deliveryMode.value,
            afterSaleDesc: remark.value,
            // 采纳回写按这条草稿 ID 条件更新，表格通道与识别失败时为 null，后端直接跳过
            aiTaskId: (recognition.value && recognition.value.aiTaskId) || null,
            items: productList.value.map(item => ({
              inquiryItemId: item.inquiryItemId,
              productId: item.productId,
              productName: item.name,
              productCode: item.productCode,
              specification: item.specification,
              unit: item.unit,
              unitPrice: round2(item.unitPrice),
              quantity: parseFloat(item.quantity),
              // 统一按 2 位小数取整后再提交，避免 float 噪声被后端 @Digits(8,2) 退回
              maxSupplyQuantity: round2(item.maxSupplyQuantity) || (isDirectInquiry.value ? 0 : parseFloat(item.quantity)),
              warranty: item.warranty,
              productImage: item.materialIds || [],
              productVideo: item.videoIds || []
            }))
          }
          
          const res = await submitQuote(quoteData)

          if (res.code === 200) {
            // 成功后在跳转前保持锁定，避免跳转间隙被重复提交
            succeeded = true
            uni.showToast({
              title: '报价提交成功',
              icon: 'success',
              duration: 2000
            })
            setTimeout(() => {
              // 用 redirectTo 替换当前页，避免返回后重复提交
              uni.redirectTo({ url: '/pages/supplier/quote/detail?inquiryId=' + inquiryId.value })
            }, 1500)
          } else {
            uni.showToast({
              title: res.msg || '提交失败',
              icon: 'none'
            })
          }
        } catch (e) {
          console.error('提交报价失败', e)
          // request 层已弹后端 msg，这里只兜本地异常
          if (!e || !e.code) {
            uni.showToast({
              title: (e && e.msg) || '提交失败',
              icon: 'none'
            })
          }
        } finally {
          if (!succeeded) submitting.value = false
          uni.hideLoading()
        }
      }
    }
  })
}

onLoad((options) => {
  inquiryId.value = options?.id || ''
  if (!inquiryId.value) {
    uni.showToast({ title: '缺少询价单参数', icon: 'none' })
    return
  }
  loadData()
  // 判定只在进页面时取一次，不缓存到本地：管理员关闸或换掉模型后，图片/PDF 选项当场跟着变
  loadSupplierAiEntrances()
})
</script>

<style scoped>
.quote-detail-page {
  min-height: 100vh;
  background: #f5f6f8;
  padding-bottom: 160rpx;
  box-sizing: border-box;
  width: 100%;
}

.content-area {
  height: calc(100vh - 50rpx - var(--status-bar-height));
  padding: 24rpx;
  box-sizing: border-box;
  width: 100%;
}

.info-card,
.product-card,
.remark-card {
  background: #ffffff;
  border-radius: 20rpx;
  padding: 28rpx;
  margin-bottom: 20rpx;
  box-shadow: 0 2rpx 12rpx rgba(17, 24, 39, 0.04);
  box-sizing: border-box;
}

/* 无商品可报时的提示，尺寸与商品卡保持同族，不额外加装饰 */
.empty-quote {
  background: #ffffff;
  border-radius: 20rpx;
  padding: 60rpx 32rpx;
  margin-bottom: 20rpx;
  text-align: center;
  box-shadow: 0 2rpx 12rpx rgba(17, 24, 39, 0.04);
  box-sizing: border-box;
}

.empty-quote-text {
  font-size: 26rpx;
  color: #8a94a6;
}

.info-header {
  display: flex;
  align-items: center;
  gap: 20rpx;
  margin-bottom: 20rpx;
}

.inquiry-info {
  flex: 1;
  min-width: 0;
}

.inquiry-title {
  display: block;
  font-size: 30rpx;
  font-weight: 600;
  color: #111827;
  margin-bottom: 8rpx;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  line-height: 1.4;
}

.inquiry-no {
  font-size: 22rpx;
  color: #8a94a6;
  font-family: 'Courier New', monospace;
  background: #f3f4f6;
  padding: 4rpx 12rpx;
  border-radius: 8rpx;
  display: inline-block;
}

.info-meta {
  display: flex;
  gap: 16rpx;
  padding-top: 20rpx;
  border-top: 1rpx solid #f2f4f7;
}

.meta-item {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 8rpx;
  background: #f8f9fb;
  padding: 20rpx;
  border-radius: 16rpx;
}

.meta-label {
  font-size: 22rpx;
  color: #8a94a6;
}

.meta-value {
  font-size: 26rpx;
  font-weight: 600;
}

.deadline {
  color: #374151;
}

.countdown {
  color: #d97706;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
}

.product-header {
  display: flex;
  align-items: center;
  gap: 16rpx;
  margin-bottom: 24rpx;
  padding-bottom: 20rpx;
  border-bottom: 1rpx solid #f2f4f7;
}

.package-icon-wrapper {
  width: 64rpx;
  height: 64rpx;
  background: #f4f6fb;
  border-radius: 16rpx;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.package-icon-img {
  width: 32rpx;
  height: 32rpx;
}

.product-title {
  font-size: 30rpx;
  font-weight: 600;
  color: #111827;
  flex: 1;
}

.form-content {
  display: flex;
  flex-direction: column;
  gap: 24rpx;
}

.form-row-inline {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 16rpx;
}

.form-row-inline.single-col {
  grid-template-columns: 1fr;
}

.form-group {
  display: flex;
  flex-direction: column;
  gap: 12rpx;
}

.form-label {
  font-size: 24rpx;
  color: #4b5563;
  font-weight: 500;
}

/* 徽标跟在标签同一行：另起一行会让每个字段都多出一段空白；行内两列时挤不下就折到下一行 */
.form-label-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 4rpx 12rpx;
}

.form-input {
  width: 100%;
  height: 84rpx;
  border-radius: 16rpx;
  padding: 0 24rpx;
  font-size: 30rpx;
  font-weight: 600;
  color: #111827;
  background: #f8f9fb;
  border: 2rpx solid transparent;
  box-sizing: border-box;
  transition: border-color 0.2s, background 0.2s;
}

.form-input:focus {
  border-color: #3b5bdb;
  background: #ffffff;
}

.price-input {
  color: #3b5bdb;
  background: #eef3ff;
}

/* 字段级错误提示 */
.field-error {
  font-size: 22rpx;
  color: #d93025;
  line-height: 1.4;
}

.readonly-input {
  color: #8a94a6;
  background: #f3f4f6;
}

.picker-display {
  height: 84rpx;
  background: #f8f9fb;
  border-radius: 16rpx;
  padding: 0 24rpx;
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 28rpx;
  color: #111827;
  border: 2rpx solid transparent;
  box-sizing: border-box;
  transition: border-color 0.2s, background 0.2s;
}

.picker-display:active {
  border-color: #3b5bdb;
  background: #ffffff;
}

.picker-display.placeholder {
  color: #98a2b3;
}

.picker-arrow {
  width: 0;
  height: 0;
  border-left: 9rpx solid transparent;
  border-right: 9rpx solid transparent;
  border-top: 10rpx solid #c0c7d2;
}

.remark-display {
  min-height: 84rpx;
  background: #f8f9fb;
  border-radius: 16rpx;
  padding: 20rpx 24rpx;
  font-size: 28rpx;
  color: #6b7280;
  box-sizing: border-box;
  line-height: 1.6;
  white-space: pre-wrap;
}

.upload-section {
  display: flex;
  gap: 16rpx;
  flex-wrap: wrap;
}

.upload-btn {
  width: 160rpx;
  height: 160rpx;
  border-radius: 16rpx;
  background: #f8f9fb;
  border: 2rpx dashed #d8dde5;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 10rpx;
  box-sizing: border-box;
}

.upload-btn:active {
  border-color: #3b5bdb;
  background: #eef3ff;
}

.upload-icon {
  font-size: 44rpx;
  font-weight: 300;
  color: #8a94a6;
  line-height: 1;
}

.upload-text {
  font-size: 22rpx;
  color: #8a94a6;
}

.image-preview {
  width: 160rpx;
  height: 160rpx;
  border-radius: 16rpx;
  position: relative;
  overflow: hidden;
}

.preview-img {
  width: 100%;
  height: 100%;
}

.delete-overlay {
  position: absolute;
  inset: 0;
  background: rgba(17, 24, 39, 0.55);
  display: flex;
  align-items: center;
  justify-content: center;
  opacity: 0;
  transition: opacity 0.2s;
}

.image-preview:active .delete-overlay {
  opacity: 1;
}

.delete-icon {
  font-size: 40rpx;
  color: #ffffff;
  font-weight: 300;
}

.remark-title {
  font-size: 28rpx;
  font-weight: 600;
  color: #111827;
  display: block;
  margin-bottom: 20rpx;
}

.form-textarea {
  width: 100%;
  min-height: 220rpx;
  background: #f8f9fb;
  border-radius: 16rpx;
  padding: 24rpx;
  font-size: 28rpx;
  color: #111827;
  line-height: 1.7;
  border: 2rpx solid transparent;
  box-sizing: border-box;
  transition: border-color 0.2s, background 0.2s;
}

.form-textarea:focus {
  border-color: #3b5bdb;
  background: #ffffff;
}

.char-count {
  display: block;
  text-align: right;
  font-size: 22rpx;
  color: #98a2b3;
  margin-top: 12rpx;
}

.bottom-spacer {
  height: 40rpx;
}

.bottom-actions {
  position: fixed;
  bottom: 0;
  left: 0;
  right: 0;
  background: #ffffff;
  border-top: 1rpx solid #eef0f4;
  padding: 20rpx 24rpx;
  padding-bottom: calc(constant(safe-area-inset-bottom) + 20rpx);
  padding-bottom: calc(env(safe-area-inset-bottom) + 20rpx);
  box-shadow: 0 -4rpx 16rpx rgba(17, 24, 39, 0.05);
  box-sizing: border-box;
  z-index: 100;
  display: flex;
  gap: 16rpx;
}

.btn-submit {
  flex: 1;
  height: 92rpx;
  line-height: 92rpx;
  text-align: center;
  border-radius: 18rpx;
  font-size: 30rpx;
  font-weight: 600;
  border: none;
  padding: 0;
  margin: 0;
  background: #3b5bdb;
  color: #ffffff;
}

.btn-submit:active {
  opacity: 0.88;
}

/* 报价识别入口：与提交按钮同色但降一档强度，避免和提交抢主次 */
.btn-recognize {
  height: 84rpx;
  line-height: 84rpx;
  border-radius: 16rpx;
  font-size: 28rpx;
  font-weight: 600;
  border: none;
  padding: 0;
  margin: 0;
  background: #eef3ff;
  color: #3b5bdb;
}

.btn-recognize[disabled] {
  background: #f3f4f6;
  color: #98a2b3;
}

.recognize-hint {
  display: block;
  margin-top: 14rpx;
  font-size: 22rpx;
  color: #8a94a6;
  line-height: 1.5;
}

.recognize-notice {
  margin-top: 16rpx;
  padding: 18rpx 22rpx;
  background: #f8f9fb;
  border-radius: 16rpx;
  font-size: 24rpx;
  color: #374151;
  line-height: 1.6;
}

.unmatched-list {
  margin-top: 16rpx;
  padding-top: 16rpx;
  border-top: 1rpx solid #f2f4f7;
}

.unmatched-title {
  display: block;
  font-size: 24rpx;
  color: #6b7280;
  font-weight: 600;
  margin-bottom: 8rpx;
}

.unmatched-item {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16rpx;
  padding: 6rpx 0;
}

.unmatched-name {
  flex: 1;
  font-size: 24rpx;
  color: #111827;
  word-break: break-all;
}

.unmatched-reason {
  max-width: 45%;
  text-align: right;
  font-size: 22rpx;
  color: #8a94a6;
}

/* 识别结果的行级说明：需要手工补的用琥珀色，与字段报错的红色区分开 */
.ai-note {
  padding: 16rpx 20rpx;
  background: #fff7e6;
  border-radius: 16rpx;
  font-size: 22rpx;
  color: #b45309;
  line-height: 1.6;
}

.ai-remark {
  font-size: 22rpx;
  color: #6b7280;
  line-height: 1.6;
}

/* 「识别填入」只说明这个值是识别写进来的，不代表它已被核对 */
.ai-tag {
  padding: 2rpx 12rpx;
  background: #eef2ff;
  border-radius: 8rpx;
  font-size: 20rpx;
  color: #3b5bdb;
}

/* 覆盖差异：改动前的值留在字段下方，核对时不必回想自己原来填了什么 */
.ai-diff {
  font-size: 22rpx;
  color: #6b7280;
  line-height: 1.4;
}
</style>
