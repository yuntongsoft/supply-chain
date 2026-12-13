import request from './request'
import type {
  AiAdoptionMetrics, AiEntrance, AiLogQuery, AiModel, AiSettings, AiTaskLog, AiTaskStatusCount,
  FinanceBill, FinanceBillQuery, FinanceBillSave, LedgerEntry, LedgerEntryQuery,
  PayableAging, PayableQuery, PayableStatement, PayableStatementQuery, ReplenishmentPolicy, ReplenishmentQuery,
  ReplenishmentSuggestion, SupplierPayable
} from '@/types'

// ==================== 通用类型 ====================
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
}

interface ProductSupplierBindingPayload {
  supplierId: number
  supplierName?: string
  supplierType?: string
  supplyPrice?: number | null
  supplyCycle?: number | null
  remark?: string
}

interface StoreSavePayload {
  storeCode: string
  storeName: string
  region?: string
  level?: string
  contactName?: string
  contactPhone?: string
  address?: string
  status?: string
  remark?: string
}

interface StoreUpdatePayload extends Partial<StoreSavePayload> {
  id: number
}

interface StoreAccountSavePayload {
  storeId: number
  username: string
  password: string
  contactName?: string
  phone?: string
  remark?: string
}

interface StoreAccountUpdatePayload {
  id: number
  contactName?: string
  phone?: string
  remark?: string
}

interface SupplierSavePayload {
  supplierCode?: string
  supplierName: string
  shortName?: string
  contactName?: string
  contactPhone?: string
  level?: string
  status?: string
  address?: string
  remark?: string
}

interface SupplierUpdatePayload extends Partial<SupplierSavePayload> {
  id: number
}

interface SupplierAccountPayload {
  id?: number
  supplierId: number
  account: string
  password?: string
  contactName?: string
  contactPhone?: string
  remark?: string
}

// ==================== 认证 Auth ====================
export const authApi = {
  login(data: { username: string; password: string }) {
    return request.post('/auth/login', data)
  },
  logout() {
    return request.post('/auth/logout')
  },
  getUserInfo() {
    return request.get('/auth/user-info')
  },
  changePassword(data: { oldPassword: string; newPassword: string }) {
    return request.put('/auth/change-password', data)
  },
}

// ==================== 数据看板 Dashboard ====================
export const dashboardApi = {
  /** startDate/endDate 缺省时后端取「结束日所在月首日 ~ 今天」 */
  getStatistics(params?: { startDate?: string; endDate?: string }) {
    return request.get('/dashboard/statistics', { params })
  },
}

// ==================== 要货审核 PurchaseRequest ====================
export const purchaseRequestApi = {
  getPendingList(params?: { storeId?: number; keyword?: string; status?: string; urgency?: string; startTime?: string; endTime?: string } & PageParam) {
    return request.get('/purchase-request/pending', { params })
  },
  getDetail(id: number) {
    return request.get(`/purchase-request/${id}`)
  },
  review(data: { id: number; approved: boolean; remark?: string }) {
    return request.post('/purchase-request/review', data)
  },
  batchReview(data: { ids: number[]; approved: boolean; remark?: string }) {
    return request.post('/purchase-request/batch-review', data)
  },
  getAggregate() {
    // 需求汇总是写操作，会消费待汇总数据，必须用 POST
    return request.post('/purchase-request/aggregate')
  },
  getAggregateProductList(params?: {
    pageNum?: number
    pageSize?: number
    productName?: string
    inquiryStatus?: string
  }) {
    return request.get('/purchase-request/aggregate-product-list', { params })
  },
  completePurchase(data: { productIds: number[] }) {
    return request.post('/purchase-request/complete-purchase', data)
  },
  getReviewLog(params?: { requestId?: number }) {
    return request.get('/purchase-request/review-log', { params })
  },
  // 审批风险核对：aiSummary=false 只回规则信号，true 才调用模型并落 ai_task_log，所以整体用 POST
  riskSummary(id: number, aiSummary: boolean) {
    return request.post(`/purchase-request/${id}/risk-summary`, null, { params: { aiSummary } })
  },
  // 导入思迅要货明细Excel
  importAggregate(file: File) {
    const formData = new FormData()
    formData.append('file', file)
    return request.post('/purchase-request/import-aggregate', formData, {
      headers: { 'Content-Type': 'multipart/form-data' }
    })
  },
}

// ==================== 询价管理 Inquiry ====================
export const inquiryApi = {
  autoCreate(data: { productIds: number[]; deadline: string; validDays?: number; supplyRequirement?: string }) {
    return request.post('/inquiry/auto-create', data)
  },
  manualCreate(data: { productIds: number[]; supplierIds: number[]; deadline: string; validDays?: number; supplyRequirement?: string }) {
    return request.post('/inquiry/manual-create', data)
  },
  // 直接发起供应商询价（不依赖门店要货汇总）
  directCreate(data: { productIds: number[]; productQuantities: Record<number, number>; supplierIds: number[]; deadline: string; validDays?: number; supplyRequirement?: string }) {
    return request.post('/inquiry/direct-create', data)
  },
  // 询价名单与报价截止日建议：绑定关系与历史响应的规则结论，不写 ai_task_log，所以是 GET
  supplierShortlist(productIds: number[]) {
    return request.get('/inquiry/supplier-shortlist', { params: { productIds: productIds.join(',') } })
  },
  getDemandItems(quoteItemId: number, startDate?: string, endDate?: string) {
    const params: { quoteItemId: number; startDate?: string; endDate?: string } = { quoteItemId }
    if (startDate) params.startDate = startDate
    if (endDate) params.endDate = endDate
    return request.get('/inquiry/demand-items', { params })
  },
  // 更新报价明细的采购单价（协商后价格）
  updatePurchasePrice(items: Array<{ quoteItemId: number; purchasePrice: number }>) {
    return request.post('/inquiry/update-purchase-price', { items })
  },
  // 更新报价明细的实际供货数量
  updateActualSupplyQuantity(quoteItemId: number, actualSupplyQuantity: number) {
    return request.post('/inquiry/update-actual-supply-quantity', { items: [{ quoteItemId, actualSupplyQuantity }] })
  },
  // 采购员设定采购价和实际供货量（供应商未报价时也可直接设定）
  manualSetQuoteItemPrice(data: { inquiryId: number; supplierId: number; productId: number; unitPrice: number; actualSupplyQuantity: number }) {
    return request.post('/inquiry/manual-set-quote-item-price', data)
  },
  getList(params: {
    status?: string
    inquiryNo?: string
    deadlineStart?: string
    deadlineEnd?: string
    pageNum?: number
    pageSize?: number
  }) {
    return request.get('/inquiry/list', { params })
  },
  getDetail(id: number) {
    return request.get(`/inquiry/${id}`)
  },
  getQuoteComparison(id: number) {
    return request.get(`/inquiry/${id}/quote-comparison`)
  },
  startEvaluation(id: number) {
    return request.post(`/inquiry/${id}/evaluate`)
  },
  // AI 评标建议：生成要等 5~30 秒并落一条 ai_task_log，所以是 POST；回查只读同一份草稿，不产生调用
  generateAiEvaluation(id: number) {
    return request.post(`/inquiry/${id}/ai-evaluation`)
  },
  latestAiEvaluation(id: number) {
    return request.get(`/inquiry/${id}/ai-evaluation`)
  },
  dismissAiEvaluation(id: number, aiTaskId: number) {
    return request.post(`/inquiry/${id}/ai-evaluation/dismiss`, { aiTaskId })
  },
  selectQuote(data: { quoteId: number; productId: number; purchaseQuantity: number; aiTaskId?: number }) {
    return request.post('/inquiry/quote/select', data)
  },
  cancelQuoteSelection(data: { quoteId: number; productId: number }) {
    return request.post('/inquiry/quote/cancel-selection', data)
  },
  // 自动分配门店需求
  autoAllocateStores(quoteItemId: number) {
    return request.post('/inquiry/quote-item/auto-allocate-stores', null, { params: { quoteItemId } })
  },
  updateQuoteItemStoreAllocation(data: { quoteItemId: number; storeAllocations: Array<{ storeId: number; storeName: string; quantity: number }>; demandItemIds?: number[] }) {
    return request.post('/inquiry/quote-item/update-store-allocation', data)
  },
  close(id: number) {
    return request.post(`/inquiry/${id}/close`)
  },
  // 多维比价报告（价格+交期+供应商评级+综合评分）
  getComparisonReport(id: number) {
    return request.get(`/inquiry/${id}/comparison-report`)
  },
  // 商品历史价格参考（上次采购价/历史最低/近6月均价/成交记录分页）
  getProductPriceHistory(productId: number, page = 1, size = 10) {
    return request.get('/inquiry/product-price-history', { params: { productId, page, size } })
  },
  getStatistics() {
    return request.get('/inquiry/statistics')
  },
}

// ==================== 采购履约 PurchaseOrder ====================
export const purchaseOrderApi = {
  create(data: {
    inquiryId?: number;
    priceUpdates?: Array<{ quoteItemId: number; purchasePrice: number }>;
  }) {
    return request.post('/purchase-order/create', data)
  },
  // 直接询价模式生成采购单（中标后手动填写门店要货数量）
  createFromDirectInquiry(data: {
    inquiryId: number;
    deliveryMode?: number;
    crossDock?: number;
    storeQuantities: Array<{ quoteItemId: number; storeId: number; quantity: number; purchasePrice?: number }>;
    priceUpdates?: Array<{ quoteItemId: number; purchasePrice: number }>;
  }) {
    return request.post('/purchase-order/create-from-direct-inquiry', data)
  },
  getList(params: {
    status?: string
    /** 多状态筛选（逗号分隔），统计卡按跨状态口径展开时使用 */
    statuses?: string
    keyword?: string
    createTimeStart?: string
    createTimeEnd?: string
    /** 按供应商筛单：结算登记挂采购单时用它把别的供应商的单挡在候选之外 */
    supplierId?: number
    pageNum?: number
    pageSize?: number
  }) {
    return request.get('/purchase-order/list', { params })
  },
  getDetail(id: number) {
    return request.get(`/purchase-order/${id}`)
  },
  getFulfillmentProgress(id: number) {
    return request.get(`/purchase-order/${id}/fulfillment-progress`)
  },
  /** 采购单全部门店收货记录：直配单看各门店实收、破损与差异原因 */
  getReceivings(id: number) {
    return request.get(`/purchase-order/${id}/receivings`)
  },
  getStatistics() {
    return request.get('/purchase-order/statistics')
  },
  // 预编辑更新采购单；aiTaskId 只在草稿确实预填了本单时带回，用于采纳回写
  preEditUpdate(data: { orderId: number; expectedDate?: string; remark?: string; aiTaskId?: number; items?: Array<{ id: number; unitPrice: number }> }) {
    return request.post('/purchase-order/pre-edit-update', data)
  },
  // 可直接采购的要货单：需求已买满或已进询价流程的单不在列表里
  manualRequests() {
    return request.get('/purchase-order/manual-requests')
  },
  // 直接采购候选行：按已审核要货单带出该供应商可供、且还有剩余需求的需求明细
  // 编辑时带 orderId，本单已占的数量会算回余量，否则自己占住的行会显示成已被别人买走
  manualCandidates(requestIds: number[], supplierId: number, orderId?: number) {
    return request.get('/purchase-order/manual-candidates', {
      params: { requestIds: requestIds.join(','), supplierId, orderId }
    })
  },
  // 待审核单的编辑回显：本单已有的行，连同同批要货单里还能加购的需求
  manualRows(id: number) {
    return request.get(`/purchase-order/manual/${id}/rows`)
  },
  // 直接采购建单：数量与单价都必填，保存后落在待审核
  manualCreate(data: {
    supplierId: number;
    deliveryTime?: string;
    remark?: string;
    items: Array<{ aggItemId: number; quantity: number; unitPrice: number }>;
  }) {
    return request.post('/purchase-order/manual', data)
  },
  // 编辑待审核单：明细整单替换，服务端先退回旧占用再按新行重新占用
  manualUpdate(id: number, data: {
    supplierId: number;
    deliveryTime?: string;
    remark?: string;
    items: Array<{ aggItemId: number; quantity: number; unitPrice: number }>;
  }) {
    return request.put(`/purchase-order/manual/${id}`, data)
  },
  // 审核直接采购单：通过才补履约记录并通知供应商，驳回会把占用的需求退回
  manualAudit(id: number, data: { pass: boolean; auditRemark?: string }) {
    return request.post(`/purchase-order/${id}/audit`, data)
  },
  // 作废未发货的直接采购单（询价定标生成的单后端会拦，不走这里）
  manualVoid(id: number) {
    return request.post(`/purchase-order/${id}/void`)
  },
  // 回查建单后串联生成的草稿建议：只读同一份草稿，不产生模型调用
  getAiDraft(id: number) {
    return request.get(`/purchase-order/${id}/ai-draft`)
  },
  // 审批风险核对：与要货单同一口径，aiSummary=true 才调用模型
  riskSummary(id: number, aiSummary: boolean) {
    return request.post(`/purchase-order/${id}/risk-summary`, null, { params: { aiSummary } })
  },
}

// ==================== 异常管理 PurchaseOrderAbnormal ====================
export const abnormalApi = {
  // 管理员标记异常（通知门店+供应商）
  adminMark(orderId: number, data: { abnormalType: string; description: string; evidenceImages?: string; evidenceFiles?: string }) {
    return request.post(`/purchase-order-abnormal/mark/${orderId}`, data)
  },
  // 供应商响应异常
  supplierRespond(abnormalId: number, data: { response: string; aiTaskId?: number | null }) {
    return request.post(`/purchase-order-abnormal/supplier/respond/${abnormalId}`, data)
  },
  // 管理员处理异常
  adminHandle(abnormalId: number, data: { handleMethod: string; refundAmount?: number; compensationAmount?: number; adminRemark?: string; aiTaskId?: number | null }) {
    return request.post(`/purchase-order-abnormal/handle/${abnormalId}`, data)
  },
  // 生成异常处理草稿：一次模型调用记一行调用日志，所以是 POST
  generateAiDraft(abnormalId: number) {
    return request.post(`/purchase-order-abnormal/${abnormalId}/ai-draft`)
  },
  // 回查最近一条未处置的草稿：只读，重开弹窗时不必再等一次模型
  getAiDraft(abnormalId: number) {
    return request.get(`/purchase-order-abnormal/${abnormalId}/ai-draft`)
  },
  // 管理员关闭异常工单
  close(abnormalId: number, reason?: string) {
    return request.post(`/purchase-order-abnormal/close/${abnormalId}`, null, { params: { reason } })
  },
  // 分页查询异常列表
  page(params: { pageNum?: number; pageSize?: number; abnormalStatus?: string | number; keyword?: string }) {
    return request.get('/purchase-order-abnormal/page', { params })
  },
  // 异常详情
  getById(id: number) {
    return request.get(`/purchase-order-abnormal/${id}`)
  },
  // 异常统计
  getStatistics() {
    return request.get('/purchase-order-abnormal/statistics')
  }
}

// ==================== 商品管理 Product ====================
export const productApi = {
  // 分类
  getCategoryTree() {
    return request.get('/product/category/tree')
  },
  getCategoryList(params: { keyword?: string; pageNum?: number; pageSize?: number }) {
    return request.get('/product/category/list', { params })
  },
  saveCategory(data: { categoryName: string; categoryCode: string; parentId?: number; sortOrder?: number; status?: string }) {
    return request.post('/product/category/save', data)
  },
  updateCategory(data: { id: number; categoryName?: string; categoryCode?: string; sortOrder?: number; status?: string }) {
    return request.put('/product/category/update', data)
  },
  deleteCategory(id: number) {
    return request.delete(`/product/category/${id}`)
  },
  // 商品
  getList(params: { categoryId?: number; keyword?: string; status?: string; pageNum?: number; pageSize?: number; excludeStoreId?: number }) {
    return request.get('/product/list', { params })
  },
  save(data: { productName: string; productCode?: string; brand?: string; specification?: string; unit?: string; categoryId?: number; referencePrice?: number; validDays?: number; remark?: string; status?: string }) {
    return request.post('/product/save', data)
  },
  update(data: { id: number; productName?: string; brand?: string; specification?: string; unit?: string; categoryId?: number; referencePrice?: number; validDays?: number; remark?: string; status?: string }) {
    return request.put('/product/update', data)
  },
  delete(id: number) {
    return request.delete(`/product/${id}`)
  },
  toggleStatus(id: number) {
    return request.post(`/product/${id}/toggle-status`)
  },
  batchToggleStatus(ids: number[], status: string) {
    return request.post('/product/batch-toggle-status', { ids, status })
  },
  batchUpdateCategory(ids: number[], categoryId: number) {
    return request.post('/product/batch-update-category', { ids, categoryId })
  },
  // 供应商绑定
  getBindingList(params: { categoryId?: number; keyword?: string; pageNum?: number; pageSize?: number }) {
    return request.get('/product/binding-list', { params })
  },
  getSupplierBindings(productId: number) {
    return request.get(`/product/${productId}/supplier-bindings`)
  },
  saveSupplierBinding(data: { productId: number; bindings: ProductSupplierBindingPayload[] }) {
    return request.post('/product/supplier-binding/save', data)
  },
  unbindAllSuppliers(productId: number) {
    return request.post(`/product/${productId}/supplier-binding/unbind-all`)
  },
  // 导入
  importProducts(file: File) {
    const formData = new FormData()
    formData.append('file', file)
    return request.post('/product/import', formData, { headers: { 'Content-Type': 'multipart/form-data' } })
  },
  importBindings(file: File) {
    const formData = new FormData()
    formData.append('file', file)
    return request.post('/product/import-bindings', formData, { headers: { 'Content-Type': 'multipart/form-data' } })
  },
}

// ==================== 门店管理 Store ====================
export const storeApi = {
  getList(params: { region?: string; level?: string; keyword?: string; status?: number } & PageParam) {
    return request.get('/store/list', { params })
  },
  getById(id: number) {
    return request.get(`/store/${id}`)
  },
  save(data: StoreSavePayload) {
    return request.post('/store/save', data)
  },
  update(data: StoreUpdatePayload) {
    return request.put('/store/update', data)
  },
  toggleStatus(id: number, status: string) {
    return request.post(`/store/${id}/toggle-status`, null, { params: { status } })
  },
  getStatistics(id: number) {
    return request.get(`/store/${id}/statistics`)
  },
  getRequestList(params: { storeId: number } & PageParam) {
    const { storeId, ...pageParams } = params
    return request.get(`/store/${storeId}/request-list`, { params: pageParams })
  },
  getRequestDetail(id: number) {
    return request.get(`/store/request/${id}`)
  },
  getReceiveList(params: { storeId: number } & PageParam) {
    const { storeId, ...pageParams } = params
    return request.get(`/store/${storeId}/receive-list`, { params: pageParams })
  },
  delete(id: number) {
    return request.delete(`/store/${id}`)
  },
  importStores(file: File) {
    const formData = new FormData()
    formData.append('file', file)
    return request.post('/store/import', formData, { headers: { 'Content-Type': 'multipart/form-data' } })
  },
}

// ==================== 门店账号管理 StoreAccount ====================
export const storeAccountApi = {
  getList(params: { storeId: number } & PageParam) {
    return request.get('/store-account/list', { params })
  },
  save(data: StoreAccountSavePayload) {
    return request.post('/store-account/save', data)
  },
  update(data: StoreAccountUpdatePayload) {
    return request.put('/store-account/update', data)
  },
  toggleStatus(id: number, status: string) {
    return request.post(`/store-account/${id}/toggle-status`, null, { params: { status } })
  },
  resetPassword(id: number) {
    return request.post(`/store-account/${id}/reset-password`)
  }
}

// ==================== 供应商管理 Supplier ====================
export const supplierApi = {
  getList(params: { level?: string; status?: string; keyword?: string; pageNum?: number; pageSize?: number }) {
    return request.get('/supplier/list', { params })
  },
  getByProducts(productIds: number[]) {
    return request.get('/supplier/by-products', { params: { productIds: productIds.join(',') } })
  },
  getById(id: number) {
    return request.get(`/supplier/${id}`)
  },
  save(data: SupplierSavePayload) {
    return request.post('/supplier/save', data)
  },
  update(data: SupplierUpdatePayload) {
    return request.put('/supplier/update', data)
  },
  toggleStatus(id: number, status: string) {
    return request.post(`/supplier/${id}/toggle-status`, null, { params: { status } })
  },
  getBoundProductsPaged(id: number, params: PageParam) {
    return request.get(`/supplier/${id}/bound-products-paged`, { params })
  },
  getAccountList(id: number, params: PageParam) {
    return request.get(`/supplier/${id}/account-list`, { params })
  },
  saveAccount(id: number, data: SupplierAccountPayload) {
    return request.post(`/supplier/${id}/account-save`, data)
  },
  updateAccount(data: SupplierAccountPayload) {
    return request.put('/supplier/account-update', data)
  },
  toggleAccountStatus(accountId: number, status: string) {
    return request.post(`/supplier/account/${accountId}/toggle-status`, null, { params: { status } })
  },
  resetAccountPassword(accountId: number) {
    return request.post(`/supplier/account/${accountId}/reset-password`)
  },
  getStatistics(id: number) {
    return request.get(`/supplier/${id}/statistics`)
  },
  getQuoteRecords(id: number, params: PageParam) {
    return request.get(`/supplier/${id}/quote-records`, { params })
  },
  getOrderRecords(id: number, params: PageParam) {
    return request.get(`/supplier/${id}/order-records`, { params })
  },
  delete(id: number) {
    return request.delete(`/supplier/${id}`)
  },
  importSuppliers(file: File) {
    const formData = new FormData()
    formData.append('file', file)
    return request.post('/supplier/import', formData, {
      headers: { 'Content-Type': 'multipart/form-data' }
    })
  },
  // 全量重算报价数/中标数/评分，矫正历史造数写入的脏计数器
  recalculateStats() {
    return request.post('/supplier/recalculate-stats')
  },
}

// ==================== 数据报表 Report ====================
export const reportApi = {
  getStoreStats(params: { startDate?: string; endDate?: string }) {
    return request.get('/report/store-stats', { params })
  },
  getPurchaseStats(params: { startDate?: string; endDate?: string }) {
    return request.get('/report/purchase-stats', { params })
  },
  getSupplierStats(params: { startDate?: string; endDate?: string }) {
    return request.get('/report/supplier-stats', { params })
  },
  exportReport(params: { reportType: string; startDate?: string; endDate?: string; keyword?: string }) {
    return request.get('/report/export', { params, responseType: 'blob' })
  },
  /** 一次问答会写一行 ai_task_log，按约定用 POST */
  ask(data: { question: string; startDate?: string; endDate?: string }) {
    return request.post('/report/ai-ask', data)
  },
  // 周报只读取数：不写 ai_task_log，所以是 GET
  getWeekly(params: { weekStart?: string }) {
    return request.get('/report/weekly', { params })
  },
  /** 一次摘要会写一行 ai_task_log，按约定用 POST；weekStart 走查询参数与取数接口保持同一形态 */
  weeklySummary(weekStart?: string) {
    return request.post('/report/weekly/ai-summary', null, { params: { weekStart } })
  },
  // 采购价格趋势分析
  getPriceTrend(params: { productId?: number; supplierId?: number; startDate?: string; endDate?: string }) {
    return request.get('/report/price-trend', { params })
  },
  // 供应商比价排名
  getSupplierPriceRank(productId: number) {
    return request.get('/report/supplier-price-rank', { params: { productId } })
  },
  // 采购成本分析（环比/同比）
  getCostAnalysis(params: { startDate?: string; endDate?: string }) {
    return request.get('/report/cost-analysis', { params })
  },
  // 最低报价报表（按商品维度聚合，展示每个商品的最低报价）
  getLowestPriceReport(params: { pageNum?: number; pageSize?: number; keyword?: string; startDate?: string; endDate?: string }) {
    return request.get('/report/lowest-price', { params })
  },
  // 配货明细报表（按门店/时间过滤）
  getPickingDetailReport(params: { pageNum?: number; pageSize?: number; storeId?: number; startDate?: string; endDate?: string }) {
    return request.get('/report/picking-detail', { params })
  },
  // 配货明细报表导出
  exportPickingDetailReport(params: { storeId?: number; startDate?: string; endDate?: string }) {
    return request.get('/report/picking-detail/export', { params, responseType: 'blob' })
  },
  // 餐饮经营总览（营业额/毛利/菜品销量榜/原料消耗榜/按日趋势）
  getRestaurantOverview(params: { storeId?: number; startDate?: string; endDate?: string }) {
    return request.get('/restaurant-report/overview', { params })
  },
}

// ==================== 数据字典 Dict ====================
export const dictApi = {
  getAllDict() {
    return request.get('/dict/all')
  },
  getCategoryList() {
    return request.get('/dict/category/list')
  },
  saveCategory(data: { categoryName: string; categoryCode: string; description?: string; sortOrder?: number }) {
    return request.post('/dict/category/save', data)
  },
  updateCategory(data: { id: number; categoryName?: string; description?: string; sortOrder?: number }) {
    return request.put(`/dict/category/update/${data.id}`, {
      categoryName: data.categoryName,
      description: data.description,
      sortOrder: data.sortOrder
    })
  },
  getItems(categoryCode: string) {
    return request.get(`/dict/${categoryCode}/items`)
  },
  saveItem(data: { categoryId: number; itemLabel: string; itemValue: string; itemCode?: string; sortOrder?: number; status?: string; remark?: string }) {
    return request.post('/dict/item/save', {
      categoryCode: data.categoryId,  // 后端需要 categoryCode，但这里传的是 ID
      label: data.itemLabel,
      value: data.itemValue,
      itemCode: data.itemCode,
      sortOrder: data.sortOrder,
      status: data.status,
      remark: data.remark
    })
  },
  updateItem(data: { id: number; itemLabel?: string; itemValue?: string; itemCode?: string; sortOrder?: number; status?: string; remark?: string }) {
    return request.put(`/dict/item/update/${data.id}`, {
      label: data.itemLabel,
      value: data.itemValue,
      itemCode: data.itemCode,
      sortOrder: data.sortOrder,
      status: data.status,
      remark: data.remark
    })
  },
  deleteItem(id: number) {
    return request.delete(`/dict/item/${id}`)
  },
}

// ==================== 操作日志 Log ====================
export const logApi = {
  getList(params?: { module?: string; operator?: string; operationType?: string; keyword?: string; startTime?: string; endTime?: string } & PageParam) {
    return request.get('/log/list', { params })
  },
}

// ==================== 门店仓储 WMS ====================
export const wmsApi = {
  getInventoryList(params?: PageParam & { storeId?: number; keyword?: string; batchNo?: string }) {
    return request.get('/wms/inventory/list', { params })
  },
  getInventoryLogList(params?: PageParam & {
    storeId?: number
    productId?: number
    changeType?: string
    startTime?: string
    endTime?: string
  }) {
    return request.get('/wms/inventory/log/list', { params })
  },
  getCostReport(params?: { storeId?: number; startTime?: string; endTime?: string }) {
    return request.get('/wms/inventory/cost-report', { params })
  },
  getExpiryWarningList(params?: PageParam & { warnDays?: number }) {
    return request.get('/wms/expiry-warning/list', { params })
  },
  getExpiryWarningSummary(params?: { warnDays?: number }) {
    return request.get('/wms/expiry-warning/summary', { params })
  },
  getInboundList(params?: PageParam & {
    storeId?: number
    inboundType?: string
    status?: string
    keyword?: string
    startTime?: string
    endTime?: string
  }) {
    return request.get('/wms/inbound/list', { params })
  },
  getInboundDetail(id: number) {
    return request.get(`/wms/inbound/${id}`)
  },
  cancelInbound(id: number) {
    return request.post(`/wms/inbound/${id}/cancel`)
  },
  getOutboundList(params?: PageParam & {
    storeId?: number
    outboundType?: string
    status?: string
    keyword?: string
    startTime?: string
    endTime?: string
  }) {
    return request.get('/wms/outbound/list', { params })
  },
  getOutboundDetail(id: number) {
    return request.get(`/wms/outbound/${id}`)
  },
  createOutbound(data: {
    storeId?: number
    outboundType: string
    orderId?: number
    evidenceImages?: string
    remark?: string
    items: Array<{ productId: number; orderItemId?: number; outboundQty: number; unitPrice?: number; remark?: string }>
  }) {
    return request.post('/wms/outbound/create', data)
  },
  auditOutbound(id: number, data: { pass: boolean; auditRemark?: string }) {
    return request.post(`/wms/outbound/${id}/audit`, data)
  },
  cancelOutbound(id: number) {
    return request.post(`/wms/outbound/${id}/cancel`)
  },
  getStocktakeList(params?: PageParam & {
    storeId?: number
    stocktakeType?: string
    status?: string
    keyword?: string
    startTime?: string
    endTime?: string
  }) {
    return request.get('/wms/stocktake/list', { params })
  },
  getStocktakeDetail(id: number) {
    return request.get(`/wms/stocktake/${id}`)
  },
  createStocktake(data: {
    storeId?: number
    stocktakeType: string
    checkDate?: string
    remark?: string
    /** 抽盘必填；全盘由系统生成明细，不传 */
    items?: Array<{ productId: number; actualQty: number; remark?: string }>
  }) {
    return request.post('/wms/stocktake/create', data)
  },
  auditStocktake(id: number, data: { pass: boolean; auditRemark?: string }) {
    return request.post(`/wms/stocktake/${id}/audit`, data)
  },
  cancelStocktake(id: number) {
    return request.post(`/wms/stocktake/${id}/cancel`)
  },
  getTransferList(params?: PageParam & {
    fromStoreId?: number
    toStoreId?: number
    transferType?: string
    status?: string
    keyword?: string
    startTime?: string
    endTime?: string
  }) {
    return request.get('/wms/transfer/list', { params })
  },
  getTransferDetail(id: number) {
    return request.get(`/wms/transfer/${id}`)
  },
  createTransfer(data: {
    fromStoreId: number
    toStoreId: number
    transferType: string
    remark?: string
    items: Array<{ productId: number; transferQty: number; remark?: string }>
  }) {
    return request.post('/wms/transfer/create', data)
  },
  auditTransfer(id: number, data: { pass: boolean; auditRemark?: string }) {
    return request.post(`/wms/transfer/${id}/audit`, data)
  },
  cancelTransfer(id: number) {
    return request.post(`/wms/transfer/${id}/cancel`)
  },
}

// ==================== 文件管理 File ====================
export const fileApi = {
  // 文件配置
  getConfigList(params?: PageParam & { keyword?: string; storage?: string }) {
    return request.get('/file/config/page', { params })
  },
  createConfig(data: { name: string; storage: string; config: Record<string, unknown>; remark?: string; master?: boolean }) {
    return request.post('/file/config/create', data)
  },
  updateConfig(data: { id: number; name?: string; storage?: string; config?: Record<string, unknown>; remark?: string; master?: boolean }) {
    return request.post('/file/config/update', data)
  },
  setMasterConfig(id: number) {
    return request.put('/file/config/update-master', { id })
  },
  deleteConfig(id: number) {
    return request.delete('/file/config/delete', { data: { id } })
  },
  // 文件管理
  getFileList(params?: PageParam & { originalFilename?: string; startTime?: string; endTime?: string; ext?: string; contentType?: string }) {
    return request.get('/file/page', { params })
  },
  uploadFile(file: File) {
    const formData = new FormData()
    formData.append('file', file)
    return request.post('/file/upload', formData, {
      headers: { 'Content-Type': 'multipart/form-data' }
    })
  },
  deleteFiles(ids: number[]) {
    const fileIdVOList = ids.map(id => ({ id }))
    return request.delete('/file/delete', { data: fileIdVOList })
  },
  getFilePreviewUrl(id: number) {
    return request.get('/file/getFilePreviewUrl', { params: { id } })
  },
  getFileDownloadUrl(id: number) {
    return request.get('/file/getFileDownloadUrl', { params: { id } })
  },
}

// ==================== 系统管理 System ====================
export const systemApi = {
  // 用户
  getUserList(params: { keyword?: string; username?: string; phone?: string; roleId?: number; status?: string } & PageParam) {
    return request.get('/system/user/list', { params })
  },
  saveUser(data: { username: string; password?: string; realName?: string; phone?: string; email?: string; roleId?: number; status?: string }) {
    return request.post('/system/user/save', data)
  },
  updateUser(data: { id: number; realName?: string; phone?: string; email?: string; roleId?: number; status?: string }) {
    return request.put('/system/user/update', data)
  },
  toggleUserStatus(id: number) {
    return request.post(`/system/user/${id}/toggle-status`)
  },
  resetPassword(id: number) {
    return request.post(`/system/user/${id}/reset-password`)
  },
  deleteUser(id: number) {
    return request.delete(`/system/user/${id}`)
  },
  // 角色
  getRoleList(params?: PageParam & { keyword?: string; status?: string }) {
    return request.get('/system/role/list', { params })
  },
  getAllRoles() {
    return request.get('/system/role/all')
  },
  saveRole(data: { roleName: string; roleCode: string; description?: string; status?: string; sortOrder?: number }) {
    return request.post('/system/role/save', data)
  },
  updateRole(data: { id: number; roleName?: string; description?: string; status?: string; sortOrder?: number }) {
    return request.put('/system/role/update', data)
  },
  toggleRoleStatus(id: number) {
    return request.post(`/system/role/${id}/toggle-status`)
  },
  assignPermissions(id: number, menuIds: number[]) {
    return request.post(`/system/role/${id}/assign-permissions`, menuIds)
  },
  getAssignedMenus(id: number) {
    return request.get<number[]>(`/system/role/${id}/assigned-menus`)
  },
  // 菜单
  getMenuTree() {
    return request.get('/system/menu/tree')
  },
  getUserMenuTree() {
    return request.get('/system/menu/user-tree')
  },
  getUserPermissions() {
    return request.get('/system/menu/user-permissions')
  },
  saveMenu(data: { menuName: string; menuCode: string; menuType?: string; parentId?: number; icon?: string; path?: string; component?: string; permission?: string; sortOrder?: number; visible?: string; status?: string; remark?: string }) {
    return request.post('/system/menu/save', data)
  },
  updateMenu(data: { id: number; menuName?: string; menuCode?: string; menuType?: string; parentId?: number; icon?: string; path?: string; component?: string; permission?: string; sortOrder?: number; visible?: string; status?: string; remark?: string }) {
    return request.put('/system/menu/update', data)
  },
  deleteMenu(id: number) {
    return request.delete(`/system/menu/${id}`)
  },
  // 系统参数
  getConfigList(params?: PageParam & { configGroup?: string; keyword?: string }) {
    return request.get('/system/config/list', { params })
  },
  saveConfig(data: { configKey: string; configName: string; configValue: string; configGroup?: string; remark?: string; status?: string }) {
    return request.post('/system/config/save', data)
  },
  updateConfig(data: { id: number; configKey?: string; configName?: string; configValue?: string; configGroup?: string; remark?: string; status?: string }) {
    return request.put('/system/config/update', data)
  },
  deleteConfig(id: number) {
    return request.delete(`/system/config/${id}`)
  },
  // 消息通知
  getNotificationList(params: { keyword?: string; isRead?: string; notifyType?: string; receiverType?: string } & PageParam) {
    return request.get('/system/notification/list', { params })
  },
  // 简化发送通知（支持 all/store/supplier 接收范围）
  sendNotice(data: { title: string; content: string; notifyCode?: string; receiverType?: string; receiverIds?: number[] }) {
    return request.post('/system/notification/send-notice', data)
  },
  // 后台无「当前接收人」概念，标记已读按消息 id 直接操作
  markNotificationRead(id: number) {
    return request.post(`/system/notification/${id}/read`)
  },
  // 按当前筛选条件批量标记已读（keyword/notifyType 与列表同口径）
  markAllNotificationRead(params?: { receiverType?: string; notifyType?: string; keyword?: string }) {
    return request.post('/system/notification/read-all', null, { params })
  },
  // 消息通知配置
  getNoticeConfigList(params?: { noticeType?: string; keyword?: string } & PageParam) {
    return request.get('/system/notice-config/list', { params })
  },
  saveNoticeConfig(data: { noticeName: string; noticeCode: string; noticeType?: string; smsEnabled?: string; sysEnabled?: string; emailEnabled?: string; triggerRule?: string; remark?: string; status?: string }) {
    return request.post('/system/notice-config/save', data)
  },
  updateNoticeConfig(data: { id: number; noticeName?: string; noticeCode?: string; noticeType?: string; smsEnabled?: string; sysEnabled?: string; emailEnabled?: string; triggerRule?: string; remark?: string; status?: string }) {
    return request.put('/system/notice-config/update', data)
  },
  deleteNoticeConfig(id: number) {
    return request.delete(`/system/notice-config/${id}`)
  },
  toggleNoticeChannel(id: number, channel: string, enabled: string) {
    return request.post(`/system/notice-config/${id}/toggle-channel`, null, { params: { channel, enabled } })
  },
}

// ==================== 销售 Sales ====================
export interface SaleImportMappingItem {
  sourceHeader: string
  targetColumn: string
}

export interface SaleImportRowOverride {
  rowNum: number
  productId: number
}

export interface SaleImportMapping {
  mappings: SaleImportMappingItem[]
  overrides: SaleImportRowOverride[]
}

export interface SaleImportPreviewRow {
  rowNum: number
  status: 'INVALID' | 'PRODUCT_UNMATCHED'
  message: string
  externalNo?: string
  storeCode?: string
  productCode?: string
  productName?: string
  specification?: string
  qtyText?: string
}

export interface SaleImportPreview {
  readyToImport: boolean
  totalRows: number
  okRows: number
  invalidRows: number
  unmatchedRows: number
  mappings: SaleImportMappingItem[]
  unmappedHeaders: string[]
  missingColumns: string[]
  problemRows: SaleImportPreviewRow[]
  aiStatus?: string
  aiMessage?: string
  message?: string
}

export const saleApi = {
  getOrderList(params?: PageParam & {
    storeId?: number
    status?: string
    sourceType?: string
    keyword?: string
    startTime?: string
    endTime?: string
  }) {
    return request.get('/sales/order/list', { params })
  },
  getOrderDetail(id: number) {
    return request.get(`/sales/order/${id}`)
  },
  createOrder(data: {
    storeId?: number
    saleTime?: string
    discountAmount?: number
    remark?: string
    items: Array<{ productId: number; qty: number; salePrice?: number; discountAmount?: number; remark?: string }>
  }) {
    return request.post('/sales/order/create', data)
  },
  cancelOrder(id: number) {
    return request.post(`/sales/order/${id}/cancel`)
  },
  previewImportOrders(file: File) {
    const formData = new FormData()
    formData.append('file', file)
    return request.post('/sales/order/import/preview', formData, {
      headers: { 'Content-Type': 'multipart/form-data' }
    })
  },
  importOrders(file: File, mapping?: SaleImportMapping) {
    const formData = new FormData()
    formData.append('file', file)
    if (mapping) {
      formData.append('mapping', new Blob([JSON.stringify(mapping)], { type: 'application/json' }))
    }
    return request.post('/sales/order/import', formData, {
      headers: { 'Content-Type': 'multipart/form-data' }
    })
  },
  getReturnList(params?: PageParam & {
    storeId?: number
    status?: string
    keyword?: string
    startTime?: string
    endTime?: string
  }) {
    return request.get('/sales/return/list', { params })
  },
  getReturnDetail(id: number) {
    return request.get(`/sales/return/${id}`)
  },
  createReturn(data: {
    saleOrderId: number
    returnTime?: string
    reason?: string
    remark?: string
    items: Array<{ saleItemId: number; qty: number; remark?: string }>
  }) {
    return request.post('/sales/return/create', data)
  },
  cancelReturn(id: number) {
    return request.post(`/sales/return/${id}/cancel`)
  },
  getMarginReport(params?: {
    storeId?: number
    keyword?: string
    startTime?: string
    endTime?: string
  }) {
    return request.get('/sales/report/margin', { params })
  },
}

// ==================== AI 能力 Ai ====================
export const aiApi = {
  getSettings() {
    return request.get<AiSettings>('/ai/settings')
  },
  /** 两个开关键一次写回，避免「总闸已开、环节串没保存」的半套状态 */
  saveSettings(data: { enabled: string; llmDisabledTasks: string[] }) {
    return request.put<AiSettings>('/ai/settings', data)
  },
  /** 显隐判定的唯一接口：只要本端登录态，业务页不要改用 getSettings */
  getEntrances() {
    return request.get<AiEntrance>('/ai/entrances')
  },
  getModelList(params: { keyword?: string; status?: string; endpointType?: number } & PageParam) {
    return request.get<PageResult<AiModel>>('/ai/model/list', { params })
  },
  saveModel(data: AiModel) {
    return request.post<number>('/ai/model/save', data)
  },
  updateModel(data: AiModel) {
    return request.put<void>('/ai/model/update', data)
  },
  deleteModel(id: number) {
    return request.delete<void>(`/ai/model/${id}`)
  },
  toggleModelStatus(id: number, status: string) {
    return request.put<void>(`/ai/model/${id}/status`, null, { params: { status } })
  },
  setDefaultModel(id: number) {
    return request.put<void>(`/ai/model/${id}/default`)
  },
  /** 连通测试是关闸后唯一仍然调用模型的动作：探针不含业务数据，否则配置页会被自己锁死 */
  testModel(id: number) {
    // 后端两条探针各给 20 秒（本地模型首次加载权重就要十几秒），最坏 40 秒才回结论；
    // 沿用全局 30 秒会让浏览器先断开，管理员看到的是「请求超时」而不是探针真正报出的原因
    return request.post<AiModel>(`/ai/model/${id}/test`, null, { timeout: 50000 })
  },
  getLogList(params: AiLogQuery & PageParam) {
    return request.get<PageResult<AiTaskLog>>('/ai/log/list', { params })
  },
  getLogStatusCount(params: AiLogQuery) {
    return request.get<AiTaskStatusCount>('/ai/log/status-count', { params })
  },
  /** 采纳效果与安全审计：只认时间窗，环节与模型那些筛选属于调用记录列表 */
  getAdoptionMetrics(params: { startTime?: string; endTime?: string }) {
    return request.get<AiAdoptionMetrics>('/ai/log/adoption-metrics', { params })
  },
}

// ==================== 补货建议 Replenishment ====================
export const replenishmentApi = {
  getList(params: ReplenishmentQuery & PageParam) {
    return request.get<PageResult<ReplenishmentSuggestion>>('/replenishment/list', { params })
  },
  generate() {
    return request.post<{
      asOfDate: string
      suggestionCount: number
      pendingCount: number
      coolingSkipped: number
      settledRows: number
      aiTaskCount: number
      aiDisabled: boolean
    }>('/replenishment/generate')
  },
  /** 忽略单行并进入冷却；不做批量忽略，避免忽略率在一次点击里跳变 */
  ignore(id: number) {
    return request.post<void>(`/replenishment/${id}/ignore`)
  },
  getPolicies() {
    return request.get<ReplenishmentPolicy[]>('/replenishment/policies')
  },
  savePolicy(data: ReplenishmentPolicy) {
    return request.post<number>('/replenishment/policy', data)
  },
  exportSuggestions(params: ReplenishmentQuery) {
    return request.get('/replenishment/export', { params, responseType: 'blob' })
  },
}

// ==================== 往来台账与结算 Finance ====================
export const financeApi = {
  getBillList(params: FinanceBillQuery & PageParam) {
    return request.get<PageResult<FinanceBill>>('/finance/bill/list', { params })
  },
  getBillDetail(id: number) {
    return request.get<FinanceBill>(`/finance/bill/${id}`)
  },
  createBill(data: FinanceBillSave) {
    return request.post<number>('/finance/bill/create', data)
  },
  auditBill(id: number, data: { pass: boolean; auditRemark?: string }) {
    return request.post<void>(`/finance/bill/${id}/audit`, data)
  },
  cancelBill(id: number) {
    return request.post<void>(`/finance/bill/${id}/cancel`)
  },
  getPayableList(params: PayableQuery & PageParam) {
    return request.get<PageResult<SupplierPayable>>('/finance/payable/list', { params })
  },
  /** 账龄卡片与供应商汇总共用同一次筛选，否则卡片与列表必然对不上 */
  getPayableAging(params: PayableQuery) {
    return request.get<PayableAging>('/finance/payable/aging', { params })
  },
  getLedgerEntryList(params: LedgerEntryQuery & PageParam) {
    return request.get<PageResult<LedgerEntry>>('/finance/payable/entry/list', { params })
  },
  getStatement(params: PayableStatementQuery) {
    return request.get<PayableStatement>('/finance/statement/detail', { params })
  },
  exportStatement(params: PayableStatementQuery) {
    return request.get<Blob>('/finance/statement/export', { params, responseType: 'blob' })
  },
}
