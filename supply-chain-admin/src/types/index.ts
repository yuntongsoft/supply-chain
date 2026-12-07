// 商品
export interface Product {
  id: number
  code: string
  name: string
  brand: string
  spec: string
  unit: string
  category: string
  refPrice: number
  supplierCount: number
  status: number // 1=上架, 0=下架
  image?: string
  remark?: string
}

// 供应商
export interface Supplier {
  id: number
  name: string
  contact: string
  phone: string
  category: string
  level: string // A/B/C
  score: number
  status: number
  quoteCount: number
  winRate: number
}

// 门店
export interface Store {
  id: number
  name: string
  region: string
  level: string
  contact: string
  phone: string
  status: number
  requestCount: number
}

// 要货单
export interface PurchaseRequest {
  id: number
  code: string
  storeName: string
  productName: string
  quantity: number
  urgency: string
  submitTime: string
  status: string
}

// 询价单
export interface Inquiry {
  id: number
  code: string
  productCount: number
  supplierCount: number
  mode: string
  deadline: string
  status: string
}

// 采购单
export interface PurchaseOrder {
  id: number
  code: string
  supplierName: string
  storeCount: number
  productCount: number
  totalAmount: number
  status: string
  createTime: string
}

// 报价
export interface Quote {
  supplierId: number
  supplierName: string
  unitPrice: number
  totalPrice: number
  deliveryCycle: string
  qualityGuarantee: string
  deliveryMode: string
  score: number
  images: string[]
}

// API 通用类型
export interface AjaxJson<T = unknown> {
  code: number
  data: T
  msg: string
}

export interface PageParam {
  pageNum?: number
  pageSize?: number
  page?: number
  size?: number
}

export interface PageResult<T> {
  records: T[]
  total: number
  page: number
  size: number
  pages?: number
}

// AI 能力类型：code 只认后端 AiTaskType 登记的环节标识，不接受接口路径或权限码
export interface AiTaskState {
  code: string
  label: string
  llmUsable: boolean
  ready: boolean
  reason: 'READY' | 'RULE_ONLY' | 'AI_DISABLED' | 'TASK_DISABLED' | 'NO_MODEL' | 'CREDENTIAL' | string
  message: string
  /** 环节风险位：HIGH 的环节前端只做逐行差异确认，不给一键全部采纳 */
  riskLevel?: 'LOW' | 'MEDIUM' | 'HIGH' | string
}

export interface AiEntrance {
  end: string
  enabled: boolean
  ready: boolean
  reason?: string
  tasks: AiTaskState[]
}

export interface AiModel {
  id?: number
  modelName: string
  provider?: string
  endpointType: number
  baseUrl: string
  modelId: string
  apiKey?: string
  capability?: string
  supportsJsonMode?: number
  sensitivityLevel?: number
  maxTokens?: number
  timeoutMs?: number
  temperature?: number
  priority?: number
  status?: string
  isDefault?: number
  lastTestStatus?: number
  lastTestTime?: string
  lastTestMsg?: string
  remark?: string
  createTime?: string
  hasApiKey?: boolean
  apiKeyMask?: string
}

export interface AiSettings {
  enabled: boolean
  switchReason: string
  switchMessage: string
  ready: boolean
  readyMessage?: string
  credentialReady: boolean
  enabledModelCount: number
  defaultModelName?: string
  defaultModelId?: string
  endpointType?: number
  sensitivityLevel?: number
  supportsJsonMode?: boolean
  lastTestStatus?: number
  lastTestTime?: string
  lastTestMsg?: string
  llmDisabledTasks: string[]
  tasks: AiTaskState[]
}

/** ai_task_log 的一行：bizNo/storeName/supplierName/adoptedName 是后端顺着 ID 回查出来的 */
export interface AiTaskLog {
  id: number
  taskType: string
  taskLabel: string
  bizType?: string
  bizId?: number
  bizNo?: string
  storeName?: string
  supplierName?: string
  /** admin/store/supplier */
  endCode?: string
  /** 本次声明的数据分级：1-内部 2-商业敏感 */
  needLevel?: number
  modelId?: number
  model?: string
  promptVersion?: string
  sanitizerVersion?: string
  /** 0-手动点击 1-定时批量 2-上游串联 */
  triggerType?: number
  /** 0-待执行/生成中 1-已生成 2-已采纳 3-已忽略 4-失败或跳过 */
  status: number
  confidence?: number
  durationMs?: number
  promptChars?: number
  replyChars?: number
  tokenInput?: number
  tokenOutput?: number
  maskedChars?: number
  blockedFields?: string
  /** AiErrorCode 枚举名 */
  errorMsg?: string
  errorDetail?: string
  draftValues?: string
  rationale?: string
  adoptedName?: string
  adoptedTime?: string
  createTime?: string
}

/** 调用记录的筛选条件，分页与状态计数共用同一份 */
export interface AiLogQuery {
  taskType?: string
  status?: number
  endCode?: string
  modelId?: number
  keyword?: string
  startTime?: string
  endTime?: string
}

/** 状态计数：只有数量，采纳率另有唯一口径入口 */
export interface AiTaskStatusCount {
  pending: number
  generated: number
  adopted: number
  ignored: number
  failed: number
  total: number
  /** 时间窗被服务端兜底或收敛时的说明，所选区间原样生效时为空 */
  windowNote?: string
}
