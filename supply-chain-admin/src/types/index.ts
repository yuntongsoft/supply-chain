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