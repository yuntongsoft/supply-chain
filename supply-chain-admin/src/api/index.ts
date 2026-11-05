import request from './request'

// ==================== 通用类型 ====================
export interface PageParam {
  page?: number
  size?: number
}

export interface PageResult<T> {
  records: T[]
  total: number
  page: number
  size: number
}

// ==================== 1. 认证 Auth ====================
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

// ==================== 2. 数据看板 Dashboard ====================
export const dashboardApi = {
  getStatistics() {
    return request.get('/dashboard/statistics')
  },
  getIntegration() {
    return request.get('/dashboard/integration')
  },
}

// ==================== 3. 要货审核 PurchaseRequest ====================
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
  // 导入思迅要货明细Excel
  importAggregate(file: File) {
    const formData = new FormData()
    formData.append('file', file)
    return request.post('/purchase-request/import-aggregate', formData, {
      headers: { 'Content-Type': 'multipart/form-data' }
    })
  },
}

// ==================== 3.1 加盟供货 SupplyOrder ====================
export const supplyOrderApi = {
  getPage(params?: { status?: string; storeId?: number; keyword?: string; pageNum?: number; pageSize?: number } & PageParam) {
    return request.get('/supply-order/page', { params })
  },
  getDetail(id: number) {
    return request.get(`/supply-order/${id}`)
  },
  /** 审批：可携带调价明细（id+price），通过后自动生成总部仓出库单 */
  audit(id: number, data: { items?: { id: number; price: number }[]; remark?: string }) {
    return request.post(`/supply-order/${id}/audit`, data)
  },
  cancel(id: number) {
    return request.post(`/supply-order/${id}/cancel`)
  },
  /** 同步推进供货单状态（列表 GET 只读），返回本次推进的单据数 */
  syncStatus() {
    return request.post('/supply-order/sync-status')
  }
}

export const supplyPriceApi = {
  /** 价格本分页：storeId=0 查加盟商通用价，storeId>0 查门店专属价，不传查全部 */
  getPage(params?: { storeId?: number; franchiseeId?: number; keyword?: string; pageNum?: number; pageSize?: number } & PageParam) {
    return request.get('/supply-price/page', { params })
  },
  /** 保存：同范围（门店/加盟商）+ 同商品已存在则更新价格 */
  save(data: any) {
    return request.post('/supply-price/save', data)
  },
  update(data: any) {
    return request.put('/supply-price/update', data)
  },
  delete(id: number) {
    return request.delete(`/supply-price/${id}`)
  }
}

export const supplyStatementApi = {
  /** 对账单分页 */
  getPage(params?: { status?: string; franchiseeId?: number; keyword?: string; pageNum?: number; pageSize?: number } & PageParam) {
    return request.get('/supply-statement/page', { params })
  },
  /** 预览周期内可对账的供货单（生成前确认） */
  preview(params: { franchiseeId: number; periodStart: string; periodEnd: string }) {
    return request.get('/supply-statement/preview', { params })
  },
  getDetail(id: number) {
    return request.get(`/supply-statement/${id}`)
  },
  /** 生成对账单：周期汇总已收货供货单 */
  generate(data: { franchiseeId: number; periodStart: string; periodEnd: string; remark?: string }) {
    return request.post('/supply-statement/generate', data)
  },
  /** 确认对账金额：PENDING → CONFIRMED */
  confirm(id: number) {
    return request.post(`/supply-statement/${id}/confirm`)
  },
  /** 结算：CONFIRMED → SETTLED，回写明细供货单已结算 */
  settle(id: number) {
    return request.post(`/supply-statement/${id}/settle`)
  },
  /** 取消：PENDING/CONFIRMED → CANCELLED，释放明细供货单 */
  cancel(id: number) {
    return request.post(`/supply-statement/${id}/cancel`)
  },
  /** 导出对账单 Excel（按当前筛选条件） */
  export(params?: { status?: string; franchiseeId?: number; keyword?: string }) {
    return request.get('/supply-statement/export', { params, responseType: 'blob' })
  }
}

// ==================== 4. 询价管理 Inquiry ====================
export const inquiryApi = {
  autoCreate(data: { requestIds: number[]; deadline: string; remark?: string }) {
    return request.post('/inquiry/auto-create', data)
  },
  manualCreate(data: { requestIds: number[]; supplierIds: number[]; deadline: string; remark?: string }) {
    return request.post('/inquiry/manual-create', data)
  },
  // 直接发起供应商询价（不依赖门店要货汇总）
  directCreate(data: { productIds: number[]; productQuantities: Record<number, number>; supplierIds: number[]; deadline: string; validDays?: number; supplyRequirement?: string }) {
    return request.post('/inquiry/direct-create', data)
  },
  // 查询商品要货汇总明细（aggregate_item_ids + 未询价）
  getDemandItems(quoteItemId: number, startDate?: string, endDate?: string) {
    const params: any = { quoteItemId }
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
  selectQuote(data: { quoteId: number; productId: number; purchaseQuantity: number }) {
    return request.post('/inquiry/quote/select', data)
  },
  cancelQuoteSelection(data: { quoteId: number; productId: number }) {
    return request.post('/inquiry/quote/cancel-selection', data)
  },
  // 自动分配门店需求
  autoAllocateStores(quoteItemId: number) {
    return request.post('/inquiry/quote-item/auto-allocate-stores', null, { params: { quoteItemId } })
  },
  // 更新报价明细的门店分配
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

// ==================== 5. 采购履约 PurchaseOrder ====================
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
    includeCompleted?: boolean
    createTimeStart?: string
    createTimeEnd?: string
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
  // 预编辑更新采购单
  preEditUpdate(data: { orderId: number; expectedDate?: string; remark?: string; items?: Array<{ id: number; unitPrice: number }> }) {
    return request.post('/purchase-order/pre-edit-update', data)
  },
}

// ==================== 5.1 异常管理 PurchaseOrderAbnormal ====================
export const abnormalApi = {
  // 管理员标记异常（通知门店+供应商）
  adminMark(orderId: number, data: { abnormalType: string; description: string; evidenceImages?: string; evidenceFiles?: string }) {
    return request.post(`/purchase-order-abnormal/mark/${orderId}`, data)
  },
  // 供应商响应异常
  supplierRespond(abnormalId: number, data: { response: string }) {
    return request.post(`/purchase-order-abnormal/supplier/respond/${abnormalId}`, data)
  },
  // 管理员处理异常
  adminHandle(abnormalId: number, data: { handleMethod: string; refundAmount?: number; compensationAmount?: number; adminRemark?: string }) {
    return request.post(`/purchase-order-abnormal/handle/${abnormalId}`, data)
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

// ==================== 6. 商品管理 Product ====================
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
  save(data: { productName: string; productCode?: string; brand?: string; specification?: string; unit?: string; categoryId?: number; referencePrice?: number; remark?: string; status?: string }) {
    return request.post('/product/save', data)
  },
  update(data: { id: number; productName?: string; brand?: string; specification?: string; unit?: string; categoryId?: number; referencePrice?: number; remark?: string; status?: string }) {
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
  saveSupplierBinding(data: { productId: number; bindings: any[] }) {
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

// ==================== 7.5 商品图片 ProductImage ====================
export const productImageApi = {
  getList(productId: number) {
    return request.get('/product-image/list', { params: { productId } })
  },
  save(data: { productId: number; imageUrl: string; sortOrder?: number; isMain?: number }) {
    return request.post('/product-image', data)
  },
  update(data: { id: number; imageUrl?: string; sortOrder?: number; isMain?: number }) {
    return request.put('/product-image', data)
  },
  delete(id: number) {
    return request.delete(`/product-image/${id}`)
  },
  setMainImage(productId: number, imageId: number) {
    return request.put('/product-image/set-main', null, { params: { productId, imageId } })
  },
}

// ==================== 8. 门店管理 Store ====================
/** 组织管理（集团总部/区域/加盟商组织树，连锁/加盟/单店统一归属） */
export const organizationApi = {
  // 组织类型筛选需透传到后端 /tree，否则控件绑定却从不生效
  tree(keyword?: string, orgType?: string) {
    return request.get('/organization/tree', { params: { keyword, orgType } })
  },
  // 列表节点不含联系人/电话/备注，编辑前需取详情回显
  getDetail(id: number) {
    return request.get(`/organization/${id}`)
  },
  getList(orgType?: string) {
    return request.get('/organization/list', { params: { orgType } })
  },
  save(data: any) {
    return request.post('/organization/save', data)
  },
  update(data: any) {
    return request.put('/organization/update', data)
  },
  delete(id: number) {
    return request.delete(`/organization/${id}`)
  },
  toggleStatus(id: number) {
    return request.post(`/organization/${id}/toggle-status`)
  }
}

export const storeApi = {
  getList(params: { region?: string; level?: string; keyword?: string; status?: string } & PageParam) {
    return request.get('/store/list', { params })
  },
  getById(id: number) {
    return request.get(`/store/${id}`)
  },
  save(data: any) {
    return request.post('/store/save', data)
  },
  update(data: any) {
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

// ==================== 8.1 门店账号管理 StoreAccount ====================
export const storeAccountApi = {
  getList(params: { storeId: number } & PageParam) {
    return request.get('/store-account/list', { params })
  },
  save(data: any) {
    return request.post('/store-account/save', data)
  },
  update(data: any) {
    return request.put('/store-account/update', data)
  },
  toggleStatus(id: number, status: string) {
    return request.post(`/store-account/${id}/toggle-status`, null, { params: { status } })
  },
  resetPassword(id: number) {
    return request.post(`/store-account/${id}/reset-password`)
  }
}

// ==================== 9. 供应商管理 Supplier ====================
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
  save(data: any) {
    return request.post('/supplier/save', data)
  },
  update(data: any) {
    return request.put('/supplier/update', data)
  },
  toggleStatus(id: number, status: string) {
    return request.post(`/supplier/${id}/toggle-status`, null, { params: { status } })
  },
  getBoundProductsPaged(id: number, params: PageParam) {
    return request.get(`/supplier/${id}/bound-products-paged`, { params })
  },
  getAccountList(id: number, params: any) {
    return request.get(`/supplier/${id}/account-list`, { params })
  },
  saveAccount(id: number, data: any) {
    return request.post(`/supplier/${id}/account-save`, data)
  },
  updateAccount(data: any) {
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

// ==================== 9.5 客户管理 Customer ====================
export const customerApi = {
  getList(params: { keyword?: string; customerType?: string; level?: string; status?: string; pageNum?: number; pageSize?: number }) {
    return request.get('/customer/list', { params })
  },
  getById(id: number) {
    return request.get(`/customer/${id}`)
  },
  save(data: any) {
    return request.post('/customer/save', data)
  },
  update(data: any) {
    return request.put('/customer/update', data)
  },
  toggleStatus(id: number) {
    return request.post(`/customer/${id}/toggle-status`)
  },
  /** 批量设置客户状态，直接使用传入的目标状态 */
  batchStatus(ids: number[], status: string) {
    return request.post('/customer/batch-status', { ids, status })
  },
  delete(id: number) {
    return request.delete(`/customer/${id}`)
  },
  // 价格管理
  getPriceList(customerId: number, keyword?: string) {
    return request.get(`/customer/${customerId}/prices`, { params: { keyword } })
  },
  savePrice(customerId: number, data: any) {
    return request.post(`/customer/${customerId}/price`, data)
  },
  batchSavePrices(customerId: number, data: any[]) {
    return request.post(`/customer/${customerId}/prices/batch`, data)
  },
  deletePrice(id: number) {
    return request.delete(`/customer/price/${id}`)
  },
  getCustomerPrice(customerId: number, productId: number) {
    return request.get('/customer/price/query', { params: { customerId, productId } })
  },
}

// ==================== 10. 销售订单 SalesOrder ====================
export const salesOrderApi = {
  getList(params: { keyword?: string; status?: string; paymentStatus?: string; customerId?: number; pageNum?: number; pageSize?: number }) {
    return request.get('/sales-order/list', { params })
  },
  getDetail(id: number) {
    return request.get(`/sales-order/${id}`)
  },
  create(data: any) {
    return request.post('/sales-order/create', data)
  },
  update(data: any) {
    return request.put('/sales-order/update', data)
  },
  delete(id: number) {
    return request.delete(`/sales-order/${id}`)
  },
  submit(id: number) {
    return request.post(`/sales-order/${id}/submit`)
  },
  approve(id: number) {
    return request.post(`/sales-order/${id}/approve`)
  },
  cancel(id: number) {
    return request.post(`/sales-order/${id}/cancel`)
  },
  complete(id: number) {
    return request.post(`/sales-order/${id}/complete`)
  },
}

// ==================== 10.5 销售发货 SalesShipment ====================
export const salesShipmentApi = {
  getList(orderId: number) {
    return request.get(`/sales-shipment/list/${orderId}`)
  },
  getDetail(id: number) {
    return request.get(`/sales-shipment/${id}`)
  },
  create(data: any) {
    return request.post('/sales-shipment/create', data)
  },
  receive(id: number, data: any) {
    return request.post(`/sales-shipment/${id}/receive`, data)
  },
}

// ==================== 10.8 销售退货 SalesReturn ====================
export const salesReturnApi = {
  getList(params: { keyword?: string; status?: string; customerId?: number; pageNum?: number; pageSize?: number }) {
    return request.get('/sales-return/list', { params })
  },
  getDetail(id: number) {
    return request.get(`/sales-return/${id}`)
  },
  create(data: any) {
    return request.post('/sales-return/create', data)
  },
  approve(id: number) {
    return request.post(`/sales-return/${id}/approve`)
  },
  reject(id: number) {
    return request.post(`/sales-return/${id}/reject`)
  },
  confirmInbound(id: number) {
    return request.post(`/sales-return/${id}/inbound`)
  },
  refund(id: number) {
    return request.post(`/sales-return/${id}/refund`)
  },
}

// ==================== 10.9 应收账款 AccountsReceivable ====================
export const accountsReceivableApi = {
  getList(params: { keyword?: string; status?: string; customerId?: number; sourceType?: string; pageNum?: number; pageSize?: number }) {
    return request.get('/accounts-receivable/list', { params })
  },
  getDetail(arId: number) {
    return request.get(`/accounts-receivable/${arId}`)
  },
  recordPayment(data: any) {
    return request.post('/accounts-receivable/payment', data)
  },
  // 收款红冲（误收款撤销）
  reversePayment(receiptId: number) {
    return request.post(`/accounts-receivable/payment/${receiptId}/reverse`)
  },
  // 红字应收核销：余额 ≤ 0 时直接结清，无需再收款
  writeOffNegative(arId: number) {
    return request.post(`/accounts-receivable/${arId}/write-off`)
  },
  getCustomerSummary(customerId: number) {
    return request.get(`/accounts-receivable/customer-summary/${customerId}`)
  },
  getAgingAnalysis() {
    return request.get('/accounts-receivable/aging')
  },
}

// ==================== 10.95 销售报表 SalesReport ====================
export const salesReportApi = {
  getPerformance(params: { startDate?: string; endDate?: string }) {
    return request.get('/sales-report/performance', { params })
  },
  getCustomerAnalysis(params: { startDate?: string; endDate?: string }) {
    return request.get('/sales-report/customer-analysis', { params })
  },
  getProductRanking(params: { startDate?: string; endDate?: string }) {
    return request.get('/sales-report/product-ranking', { params })
  },
}

// ==================== 11. 数据报表 Report ====================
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

// ==================== 营业日报 / 老板看板（全业态通用） ====================
// 渠道取自 mall_order.channel（字典值），前端不做渠道枚举，只负责把原值翻译成友好名
export const businessReportApi = {
  // 营业日报：按日/月 x 门店 x 渠道聚合
  getDaily(params: { startDate?: string; endDate?: string; granularity?: 'day' | 'month'; storeId?: number }) {
    return request.get('/business-report/daily', { params })
  },
  // 老板看板：今日/本月经营指标 + 库存预警 + 供应商欠款 + 待补货
  getDashboard(params: { date?: string; storeId?: number }) {
    return request.get('/business-report/dashboard', { params })
  },
}

// ==================== 11. 数据字典 Dict ====================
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

// ==================== 12. 操作日志 Log ====================
export const logApi = {
  getList(params?: { module?: string; operator?: string; operationType?: string; keyword?: string; startTime?: string; endTime?: string } & PageParam) {
    return request.get('/log/list', { params })
  },
}

// ==================== 13. 文件管理 File ====================
export const fileApi = {
  // 文件配置
  getConfigList(params?: PageParam & { keyword?: string; storage?: string }) {
    return request.get('/file/config/page', { params })
  },
  createConfig(data: { name: string; storage: string; config: Record<string, any>; remark?: string }) {
    return request.post('/file/config/create', data)
  },
  updateConfig(data: { id: number; name?: string; storage?: string; config?: Record<string, any>; remark?: string }) {
    return request.post('/file/config/update', data)
  },
  setMasterConfig(id: number) {
    return request.put('/file/config/update-master', { id })
  },
  deleteConfig(id: number) {
    return request.delete('/file/config/delete', { data: { id } })
  },
  // 文件管理
  getFileList(params?: PageParam & { keyword?: string; objectType?: string; objectId?: string }) {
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
  downloadFile(id: number) {
    // 下载接口路径为 /file/download/{id}
    return request.get(`/file/download/${id}`, { responseType: 'blob' })
  },
}

// ==================== 14. 系统管理 System ====================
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
  getNotificationList(params: { status?: string } & PageParam) {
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
  markAllNotificationRead(params?: { receiverType?: number; receiverId?: number; notifyType?: string; keyword?: string }) {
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

// ==================== 13. WMS 仓库管理 ====================
export const wmsWarehouseApi = {
  // 仓库
  getList(params: { keyword?: string; warehouseType?: number; status?: string; pageNum?: number; pageSize?: number }) {
    return request.get('/wms/warehouse/list', { params })
  },
  listAll(params?: { excludeStoreType?: boolean }) {
    return request.get('/wms/warehouse/all', { params })
  },
  getDetail(id: number) {
    return request.get(`/wms/warehouse/${id}`)
  },
  save(data: any) {
    return request.post('/wms/warehouse/save', data)
  },
  update(data: any) {
    return request.put('/wms/warehouse/update', data)
  },
  toggleStatus(id: number) {
    return request.post(`/wms/warehouse/${id}/toggle-status`)
  },
  delete(id: number) {
    return request.delete(`/wms/warehouse/${id}`)
  },
  // 库区
  getZoneList(params: { warehouseId?: number; keyword?: string; status?: string; pageNum?: number; pageSize?: number }) {
    return request.get('/wms/warehouse/zone/list', { params })
  },
  zoneByWarehouse(warehouseId: number) {
    return request.get('/wms/warehouse/zone/by-warehouse', { params: { warehouseId } })
  },
  zoneSave(data: any) {
    return request.post('/wms/warehouse/zone/save', data)
  },
  zoneUpdate(data: any) {
    return request.put('/wms/warehouse/zone/update', data)
  },
  zoneToggleStatus(id: number) {
    return request.post(`/wms/warehouse/zone/${id}/toggle-status`)
  },
  zoneDelete(id: number) {
    return request.delete(`/wms/warehouse/zone/${id}`)
  },
  // 库位
  getLocationList(params: { warehouseId?: number; zoneId?: number; keyword?: string; status?: string; locationType?: number; pageNum?: number; pageSize?: number }) {
    return request.get('/wms/warehouse/location/list', { params })
  },
  locationByZone(zoneId: number) {
    return request.get('/wms/warehouse/location/by-zone', { params: { zoneId } })
  },
  locationSave(data: any) {
    return request.post('/wms/warehouse/location/save', data)
  },
  locationBatchSave(data: any[]) {
    return request.post('/wms/warehouse/location/batch-save', data)
  },
  locationUpdate(data: any) {
    return request.put('/wms/warehouse/location/update', data)
  },
  locationToggleStatus(id: number) {
    return request.post(`/wms/warehouse/location/${id}/toggle-status`)
  },
  locationDelete(id: number) {
    return request.delete(`/wms/warehouse/location/${id}`)
  },
  locationRecommend(warehouseId: number, productId: number) {
    return request.get('/wms/warehouse/location/recommend', { params: { warehouseId, productId } })
  },
}

// ==================== 14. WMS 入库管理 ====================
export const wmsInboundApi = {
  getList(params: { warehouseId?: number; inboundType?: number; status?: number; keyword?: string; pageNum?: number; pageSize?: number }) {
    return request.get('/wms/inbound/list', { params })
  },
  getDetail(id: number) {
    return request.get(`/wms/inbound/${id}`)
  },
  getItems(id: number) {
    return request.get(`/wms/inbound/${id}/items`)
  },
  save(data: any) {
    return request.post('/wms/inbound/save', data)
  },
  update(data: any) {
    return request.put('/wms/inbound/update', data)
  },
  submit(id: number) {
    return request.post(`/wms/inbound/${id}/submit`)
  },
  audit(id: number, params?: { operatorId?: number; operatorName?: string }) {
    return request.post(`/wms/inbound/${id}/audit`, null, { params })
  },
  putOnShelf(id: number, params?: { operatorId?: number; operatorName?: string }) {
    return request.post(`/wms/inbound/${id}/put-on-shelf`, null, { params })
  },
  cancel(id: number) {
    return request.post(`/wms/inbound/${id}/cancel`)
  },
  delete(id: number) {
    return request.delete(`/wms/inbound/${id}`)
  },
  /** 批量收货（总部到货验收）：逐行落实收数量、生产日期、批次与损耗原因 */
  receiveBatch(id: number, data: {
    items: Array<{ itemId: number; actualQty: number; productionDate?: string; batchNo?: string; lossReason?: string }>
    remark?: string
  }) {
    return request.post(`/wms/inbound/${id}/receive`, data)
  },
  // 快捷收货：越库单走「审核即分拣」；非越库单为审核+上架一步完成（门店端一键收货同样走这里）
  receivePurchaseOrder(id: number) {
    return request.post(`/wms/inbound/${id}/receive-purchase-order`)
  },
  /** 重新触发分拣：审核/上架事务提交后分拣触发失败时的补偿入口，带幂等标记可安全重试 */
  retriggerSort(id: number) {
    return request.post(`/wms/inbound/${id}/retrigger-sort`)
  },
}

// ==================== 15. WMS 出库管理 ====================
export const wmsOutboundApi = {
  getList(params: { warehouseId?: number; outboundType?: number; status?: number; keyword?: string; startDate?: string; endDate?: string; advanceOutboundFlag?: number; reconcileStatus?: number; pageNum?: number; pageSize?: number }) {
    return request.get('/wms/outbound/list', { params })
  },
  getDetail(id: number) {
    return request.get(`/wms/outbound/${id}`)
  },
  getItems(id: number) {
    return request.get(`/wms/outbound/${id}/items`)
  },
  save(data: any) {
    return request.post('/wms/outbound/save', data)
  },
  update(data: any) {
    return request.put('/wms/outbound/update', data)
  },
  confirm(id: number, params?: { operatorId?: number; operatorName?: string }) {
    return request.post(`/wms/outbound/${id}/confirm`, null, { params })
  },
  complete(id: number, params?: { operatorId?: number; operatorName?: string }) {
    return request.post(`/wms/outbound/${id}/complete`, null, { params })
  },
  cancel(id: number) {
    return request.post(`/wms/outbound/${id}/cancel`)
  },
  delete(id: number) {
    return request.delete(`/wms/outbound/${id}`)
  },
  // 先行出库相关接口
  saveAdvance(data: any) {
    return request.post('/wms/outbound/advance-save', data)
  },
  completeAdvance(id: number, params?: { operatorId?: number; operatorName?: string }) {
    return request.post(`/wms/outbound/${id}/advance-complete`, null, { params })
  },
  reconcile(inboundId: number) {
    return request.post(`/wms/outbound/${inboundId}/reconcile`)
  },
  getAdvancePendingList(params?: { warehouseId?: number }) {
    return request.get('/wms/outbound/advance-pending-list', { params })
  },
}

// ==================== 16. WMS 拣货任务 ====================
export const wmsPickTaskApi = {
  getList(params: { warehouseId?: number; status?: number; pickerId?: number; keyword?: string; pageNum?: number; pageSize?: number }) {
    return request.get('/wms/pick-task/list', { params })
  },
  getDetail(id: number) {
    return request.get(`/wms/pick-task/${id}`)
  },
  getItems(id: number) {
    return request.get(`/wms/pick-task/${id}/items`)
  },
  create(data: any) {
    return request.post('/wms/pick-task/save', data)
  },
  generate(outboundId: number, params?: { operatorId?: number; operatorName?: string }) {
    return request.post('/wms/pick-task/generate', null, { params: { outboundId, ...params } })
  },
  claim(id: number, pickerId: number, pickerName?: string) {
    return request.post(`/wms/pick-task/${id}/claim`, null, { params: { pickerId, pickerName } })
  },
  pickItem(itemId: number, pickedQty: number) {
    return request.post(`/wms/pick-task/item/${itemId}/pick`, null, { params: { pickedQty } })
  },
  complete(id: number) {
    return request.post(`/wms/pick-task/${id}/complete`)
  },
  cancel(id: number) {
    return request.post(`/wms/pick-task/${id}/cancel`)
  },
  // 智能任务分配相关接口
  smartAssign(warehouseId: number, taskIds: number[], excludePickerIds?: number[]) {
    return request.post('/wms/pick-task/smart-assign', taskIds, { params: { warehouseId, excludePickerIds } })
  },
  getAssignableList(warehouseId: number, pickerId: number) {
    return request.get('/wms/pick-task/assignable-list', { params: { warehouseId, pickerId } })
  },
  // SKU汇总拣货相关接口
  getSkuPickSummary(warehouseId: number, outboundIds?: number[]) {
    return request.get('/wms/pick-task/sku-pick-summary', { params: { warehouseId, outboundIds } })
  },
  completeSkuPick(warehouseId: number, productId: number, pickedQty: number, params?: { operatorId?: number; operatorName?: string }) {
    return request.post('/wms/pick-task/sku-pick-complete', null, { params: { warehouseId, productId, pickedQty, ...params } })
  },
  bindContainer(itemId: number, containerId: number, containerCode: string) {
    return request.post(`/wms/pick-task/item/${itemId}/bind-container`, null, { params: { containerId, containerCode } })
  },
}

// ==================== 17. WMS 库存管理 ====================
export const wmsInventoryApi = {
  getList(params: { warehouseId?: number; productId?: number; keyword?: string; pageNum?: number; pageSize?: number }) {
    return request.get('/wms/inventory/list', { params })
  },
  getDetail(id: number) {
    return request.get(`/wms/inventory/${id}`)
  },
  getLogList(params: { warehouseId?: number; productId?: number; logType?: number; keyword?: string; startDate?: string; endDate?: string; pageNum?: number; pageSize?: number }) {
    return request.get('/wms/inventory/log/list', { params })
  },
  /** 按仓库 + 商品取全部批次库存，供台账「批次明细」下钻 */
  listByWarehouseProduct(warehouseId: number, productId: number) {
    return request.get('/wms/inventory/by-warehouse-product', { params: { warehouseId, productId } })
  },
}

// ==================== 18. WMS 移库/调拨 ====================
export const wmsTransferApi = {
  getList(params: { warehouseId?: number; transferType?: number; status?: number; keyword?: string; pageNum?: number; pageSize?: number }) {
    return request.get('/wms/transfer/list', { params })
  },
  getDetail(id: number) {
    return request.get(`/wms/transfer/${id}`)
  },
  save(data: any) {
    return request.post('/wms/transfer/save', data)
  },
  audit(id: number, params?: { operatorId?: number; operatorName?: string }) {
    return request.post(`/wms/transfer/${id}/audit`, null, { params })
  },
  complete(id: number, params?: { operatorId?: number; operatorName?: string }) {
    return request.post(`/wms/transfer/${id}/complete`, null, { params })
  },
  /** 跨仓调拨发运（已审核→在途，调出仓扣减库存） */
  ship(id: number) {
    return request.post(`/wms/transfer/${id}/ship`)
  },
  /** 跨仓调拨收货（在途→部分收货/已完成，调入仓增加库存） */
  receive(id: number, receivedQty?: number) {
    return request.post(`/wms/transfer/${id}/receive`, null, { params: { receivedQty } })
  },
  cancel(id: number) {
    return request.post(`/wms/transfer/${id}/cancel`)
  },
  delete(id: number) {
    return request.delete(`/wms/transfer/${id}`)
  },
}

// ==================== 19. WMS 盘点管理 ====================
export const wmsInventoryCheckApi = {
  getList(params: { warehouseId?: number; checkType?: number; status?: number; pageNum?: number; pageSize?: number }) {
    return request.get('/wms/inventory-check/list', { params })
  },
  getDetail(id: number) {
    return request.get(`/wms/inventory-check/${id}`)
  },
  getItems(id: number) {
    return request.get(`/wms/inventory-check/${id}/items`)
  },
  save(data: any) {
    return request.post('/wms/inventory-check/save', data)
  },
  generateItems(id: number) {
    return request.post(`/wms/inventory-check/${id}/generate-items`)
  },
  submitItem(itemId: number, actualQty: number) {
    return request.post(`/wms/inventory-check/item/${itemId}/submit`, null, { params: { actualQty } })
  },
  complete(id: number, params?: { operatorId?: number; operatorName?: string }) {
    return request.post(`/wms/inventory-check/${id}/complete`, null, { params })
  },
  audit(id: number, params?: { operatorId?: number; operatorName?: string }) {
    return request.post(`/wms/inventory-check/${id}/audit`, null, { params })
  },
  cancel(id: number) {
    return request.post(`/wms/inventory-check/${id}/cancel`)
  },
  delete(id: number) {
    return request.delete(`/wms/inventory-check/${id}`)
  },
}

// ==================== 20. WMS 报表管理 ====================
export const wmsReportApi = {
  // 库存汇总统计
  getInventorySummary(params?: PageParam) {
    return request.get('/wms/report/inventory-summary', { params })
  },
  
  // 入库统计
  getInboundSummary(params?: { startDate?: string; endDate?: string }) {
    return request.get('/wms/report/inbound-summary', { params })
  },
  
  // 出库统计
  getOutboundSummary(params?: { startDate?: string; endDate?: string }) {
    return request.get('/wms/report/outbound-summary', { params })
  },
  
  // 库存变动流水
  getInventoryLogs(params?: { warehouseId?: number; productId?: number; logType?: number; startDate?: string; endDate?: string } & PageParam) {
    return request.get('/wms/report/inventory-logs', { params })
  },
  
  // 仓库利用率统计
  getWarehouseUtilization(params?: PageParam) {
    return request.get('/wms/report/warehouse-utilization', { params })
  },
  
  // 盘点统计信息
  getStocktakeSummary() {
    return request.get('/wms/report/stocktake-summary')
  },
  
  // 库存周转率报表（新增 categoryId 分类筛选）
  getInventoryTurnover(params?: { startDate?: string; endDate?: string; categoryId?: number } & PageParam) {
    return request.get('/wms/report/inventory-turnover', { params })
  },
  
  // 低库存预警产品
  getLowStockAlerts() {
    return request.get('/wms/report/low-stock-alerts')
  },
  
  // 滞销品统计
  getSlowMovingProducts(params?: { days?: number }) {
    return request.get('/wms/report/slow-moving-products', { params })
  },
  
  // WMS看板统计数据
  getWmsDashboardStats() {
    return request.get('/wms/report/dashboard-stats')
  },
  
  // 获取各WMS模块的统计数据
  getModuleStats(module: string) {
    return request.get('/wms/report/module-stats', { params: { module } })
  },
  
  // 获取仓库列表（用于下拉选择）；后端 pageSize 上限 100，全量由页面循环拉取
  getWarehouseList(params?: { pageNum?: number; pageSize?: number }) {
    return request.get('/wms/warehouse/list', { params })
  },

  // WMS 报表导出（xlsx），7 个报表页共用；返回 Blob 由页面触发下载
  exportExcel(params: {
    reportType: string
    warehouseId?: number
    productId?: number
    logType?: number
    categoryId?: number
    checkStatus?: number
    startDate?: string
    endDate?: string
  }) {
    return request.get('/wms/report/export', { params, responseType: 'blob' })
  }
}

// ==================== 21. WMS 补货管理 ====================
export const wmsReplenishmentApi = {
  getList(params: { warehouseId?: number; status?: number; pageNum?: number; pageSize?: number }) {
    return request.get('/wms/replenishment/list', { params })
  },
  getDetail(id: number) {
    return request.get(`/wms/replenishment/${id}`)
  },
  getItems(id: number) {
    return request.get(`/wms/replenishment/${id}/items`)
  },
  save(data: any) {
    return request.post('/wms/replenishment/save', data)
  },
  update(data: any) {
    return request.put('/wms/replenishment/update', data)
  },
  complete(id: number) {
    return request.post(`/wms/replenishment/${id}/complete`)
  },
  cancel(id: number) {
    return request.post(`/wms/replenishment/${id}/cancel`)
  },
  autoGenerate() {
    return request.post('/wms/replenishment/auto-generate')
  }
}

// ==================== 22. WMS 越库收货管理 ====================
export const wmsCrossDockApi = {
  getList(params: { supplierId?: number; status?: number; startDate?: string; endDate?: string; keyword?: string; pageNum?: number; pageSize?: number }) {
    return request.get('/wms/cross-dock/list', { params })
  },
  getDetail(id: number) {
    return request.get(`/wms/cross-dock/${id}`)
  },
  getItems(id: number) {
    return request.get(`/wms/cross-dock/${id}/items`)
  },
  save(data: any) {
    return request.post('/wms/cross-dock/save', data)
  },
  /** 完成越库收货（月台验收）：逐行落实收数量、生产日期、批次与损耗原因 */
  complete(id: number, data: {
    items: Array<{ itemId: number; actualQty: number; productionDate?: string; batchNo?: string; lossReason?: string }>
    remark?: string
  }) {
    return request.post(`/wms/cross-dock/${id}/complete`, data)
  },
  cancel(id: number) {
    return request.post(`/wms/cross-dock/${id}/cancel`)
  }
}

// ==================== 23. WMS 分拣线路配置 ====================
export const wmsPickLineApi = {
  getList(params: { warehouseId?: number; lineType?: number; status?: string; keyword?: string; pageNum?: number; pageSize?: number }) {
    return request.get('/wms/pick-line/list', { params })
  },
  getDetail(id: number) {
    return request.get(`/wms/pick-line/${id}`)
  },
  save(data: any) {
    return request.post('/wms/pick-line/save', data)
  },
  update(data: any) {
    return request.put('/wms/pick-line/update', data)
  },
  toggleStatus(id: number) {
    return request.post(`/wms/pick-line/${id}/toggle-status`)
  },
  delete(id: number) {
    return request.delete(`/wms/pick-line/${id}`)
  }
}

// ==================== 24. WMS 系统参数配置 ====================
export const wmsSystemConfigApi = {
  getList(params: { configGroup?: string; status?: string; keyword?: string; pageNum?: number; pageSize?: number }) {
    return request.get('/wms/system-config/list', { params })
  },
  getDetail(id: number) {
    return request.get(`/wms/system-config/${id}`)
  },
  save(data: any) {
    return request.post('/wms/system-config/save', data)
  },
  update(data: any) {
    return request.put('/wms/system-config/update', data)
  },
  toggleStatus(id: number) {
    return request.post(`/wms/system-config/${id}/toggle-status`)
  },
  delete(id: number) {
    return request.delete(`/wms/system-config/${id}`)
  }
}

// ==================== 22. TMS 运输线路 ====================
export const tmsRouteApi = {
  getList(params: { keyword?: string; status?: string; page?: number; size?: number }) {
    return request.get('/tms/route/list', { params })
  },
  getById(id: number) {
    return request.get(`/tms/route/${id}`)
  },
  save(data: any) {
    return request.post('/tms/route/save', data)
  },
  update(data: any) {
    return request.put('/tms/route/update', data)
  },
  delete(id: number) {
    return request.delete(`/tms/route/${id}`)
  },
  toggleStatus(id: number) {
    return request.post(`/tms/route/${id}/toggle-status`)
  }
}

// ==================== 23. TMS 车辆管理 ====================
export const tmsVehicleApi = {
  getList(params: { keyword?: string; vehicleType?: string; status?: string; page?: number; size?: number }) {
    return request.get('/tms/vehicle/list', { params })
  },
  getById(id: number) {
    return request.get(`/tms/vehicle/${id}`)
  },
  save(data: any) {
    return request.post('/tms/vehicle/save', data)
  },
  update(data: any) {
    return request.put('/tms/vehicle/update', data)
  },
  delete(id: number) {
    return request.delete(`/tms/vehicle/${id}`)
  },
  toggleStatus(id: number) {
    return request.post(`/tms/vehicle/${id}/toggle-status`)
  }
}

// ==================== 24. TMS 司机管理 ====================
export const tmsDriverApi = {
  getList(params: { keyword?: string; status?: string; page?: number; size?: number }) {
    return request.get('/tms/driver/list', { params })
  },
  getById(id: number) {
    return request.get(`/tms/driver/${id}`)
  },
  save(data: any) {
    return request.post('/tms/driver/save', data)
  },
  update(data: any) {
    return request.put('/tms/driver/update', data)
  },
  delete(id: number) {
    return request.delete(`/tms/driver/${id}`)
  },
  toggleStatus(id: number) {
    return request.post(`/tms/driver/${id}/toggle-status`)
  }
}

// ==================== 25. TMS 运输单管理 ====================
export const tmsTransportApi = {
  getList(params: { keyword?: string; status?: string; routeId?: number; page?: number; size?: number }) {
    return request.get('/tms/transport/list', { params })
  },
  getDetail(id: number) {
    return request.get(`/tms/transport/detail/${id}`)
  },
  getPendingDispatch(params: { page?: number; size?: number }) {
    return request.get('/tms/transport/pending-dispatch', { params })
  },
  create(data: any) {
    return request.post('/tms/transport/create', data)
  },
  update(data: any) {
    return request.put('/tms/transport/update', data)
  },
  dispatch(id: number, params: { routeId: number; vehicleId: number; driverId: number }) {
    return request.put(`/tms/transport/${id}/dispatch`, null, { params })
  },
  depart(id: number) {
    return request.put(`/tms/transport/${id}/depart`)
  },
  arrive(id: number, params?: { actualDistance?: number }) {
    return request.put(`/tms/transport/${id}/arrive`, null, { params })
  },
  complete(id: number) {
    return request.put(`/tms/transport/${id}/complete`)
  },
  cancel(id: number) {
    return request.put(`/tms/transport/${id}/cancel`)
  },
  getFreightSummary(params?: { startDate?: string; endDate?: string }) {
    return request.get('/tms/transport/freight/summary', { params })
  },
  getFreightByRoute(params?: { startDate?: string; endDate?: string; pageNum?: number; pageSize?: number }) {
    return request.get('/tms/transport/freight/by-route', { params })
  },
  getFreightByPeriod(params?: { startDate?: string; endDate?: string; periodType?: string; pageNum?: number; pageSize?: number }) {
    return request.get('/tms/transport/freight/by-period', { params })
  },
  createFromOutbound(outboundId: number) {
    return request.post('/tms/transport/create-from-outbound', null, { params: { outboundId } })
  },
  // T05：接口返回 PageResult（records/total），分页参数必须显式给出，避免默认 10 条截断
  getPendingOutbounds(params?: { pageNum?: number; pageSize?: number }) {
    return request.get('/tms/transport/pending-outbounds', { params })
  }
}

// ==================== 26. 应付账款 AccountsPayable ====================
export const accountsPayableApi = {
  getList(params: { keyword?: string; status?: string; supplierId?: number; pageNum?: number; pageSize?: number }) {
    return request.get('/accounts-payable/list', { params })
  },
  getDetail(apId: number) {
    return request.get(`/accounts-payable/${apId}`)
  },
  recordPayment(data: any) {
    return request.post('/accounts-payable/payment', data)
  },
  getSupplierSummary(supplierId: number) {
    return request.get(`/accounts-payable/supplier-summary/${supplierId}`)
  },
  // 按供应商汇总（分页）：一行一个供应商，欠多少、什么时候到期
  getSupplierSummaryPage(params: { keyword?: string; onlyUnpaid?: boolean; pageNum?: number; pageSize?: number }) {
    return request.get('/accounts-payable/supplier-summary', { params })
  },
  getAgingAnalysis() {
    return request.get('/accounts-payable/aging')
  },
}

// ==================== 27. 发票管理 Invoice ====================
export const invoiceApi = {
  getList(params: { keyword?: string; direction?: string; status?: string; pageNum?: number; pageSize?: number }) {
    return request.get('/invoice/list', { params })
  },
  getById(id: number) {
    return request.get(`/invoice/${id}`)
  },
  save(data: any) {
    return request.post('/invoice', data)
  },
  update(data: any) {
    return request.put('/invoice', data)
  },
  delete(id: number) {
    return request.delete(`/invoice/${id}`)
  },
  getStatistics() {
    return request.get('/invoice/statistics')
  },
}

// ==================== 28. 对账单 Reconciliation ====================
export const reconciliationApi = {
  getList(params: { keyword?: string; partnerType?: string; status?: string; pageNum?: number; pageSize?: number }) {
    return request.get('/reconciliation/list', { params })
  },
  getDetail(id: number) {
    return request.get(`/reconciliation/${id}`)
  },
  generate(params: { partnerType: string; partnerId: number; periodStart: string; periodEnd: string }) {
    return request.post('/reconciliation/generate', null, { params })
  },
  confirm(id: number, params: { confirmedAmount: number; diffAmount: number }) {
    return request.post(`/reconciliation/${id}/confirm`, null, { params })
  },
  markDiff(id: number, remark: string) {
    return request.post(`/reconciliation/${id}/mark-diff`, null, { params: { remark } })
  },
  /** 作废对账单（仅未确认可作废） */
  delete(id: number) {
    return request.delete(`/reconciliation/${id}`)
  },
}

// ==================== 29. 财务汇总报表 FinanceReport ====================
export const financeReportApi = {
  getOverview() {
    return request.get('/finance-report/overview')
  },
  getCashFlow(params?: { startDate?: string; endDate?: string }) {
    return request.get('/finance-report/cash-flow', { params })
  },
}

// ==================== 效期预警 Expiry Warning ====================
export const expiryWarningApi = {
  getList(params?: { warehouseId?: number; warnDays?: number }) {
    return request.get('/wms/expiry-warning/list', { params })
  },
  getSummary() {
    return request.get('/wms/expiry-warning/summary')
  },
}

// ==================== QMS 质量管理 ====================
export const qmsStandardApi = {
  getList(params?: { inspectionType?: string; keyword?: string } & PageParam) {
    return request.get('/qms/standard/list', { params })
  },
  getStatistics() {
    return request.get('/qms/standard/statistics')
  },
  getDetail(id: number) {
    return request.get(`/qms/standard/${id}`)
  },
  save(data: any) {
    return request.post('/qms/standard/save', data)
  },
  update(data: any) {
    return request.put('/qms/standard/update', data)
  },
  delete(id: number) {
    return request.delete(`/qms/standard/${id}`)
  },
}

export const qmsInspectionApi = {
  getList(params?: { inspectionType?: string; status?: string; keyword?: string } & PageParam) {
    return request.get('/qms/inspection/list', { params })
  },
  getStatistics() {
    return request.get('/qms/inspection/statistics')
  },
  getDetail(id: number) {
    return request.get(`/qms/inspection/${id}`)
  },
  getItems(id: number) {
    return request.get(`/qms/inspection/${id}/items`)
  },
  create(data: { inboundId: number; warehouseId?: number; supplierId?: number; supplierName?: string }) {
    return request.post('/qms/inspection/create', data)
  },
  start(id: number) {
    return request.post(`/qms/inspection/${id}/start`)
  },
  submit(id: number, data: { items: any[]; inspectorName?: string; remark?: string }) {
    return request.post(`/qms/inspection/${id}/submit`, data)
  },
}

export const qmsNonconformingApi = {
  getList(params?: { status?: string; defectType?: string; keyword?: string } & PageParam) {
    return request.get('/qms/nonconforming/list', { params })
  },
  getStatistics() {
    return request.get('/qms/nonconforming/statistics')
  },
  handle(id: number, data: { handleType: string; handlerName?: string; remark?: string }) {
    return request.post(`/qms/nonconforming/${id}/handle`, data)
  },
}

// ==================== 供应商评估 Supplier Evaluation ====================
export const supplierEvalApi = {
  getList(params?: { supplierId?: number; keyword?: string } & PageParam) {
    return request.get('/supplier-eval/management/list', { params })
  },
  getStatistics(params?: { supplierId?: number; keyword?: string }) {
    return request.get('/supplier-eval/management/statistics', { params })
  },
  getDetail(id: number) {
    return request.get(`/supplier-eval/management/${id}`)
  },
  generate(data: { supplierId: number; periodStart: string; periodEnd: string; evaluatorName?: string }) {
    return request.post('/supplier-eval/management/generate', data)
  },
  submit(id: number) {
    return request.post(`/supplier-eval/management/${id}/submit`)
  },
}

// ==================== 智能补货 Replenishment ====================
export const replenishmentApi = {
  getList(params?: { warehouseId?: number; status?: string; keyword?: string } & PageParam) {
    return request.get('/wms/replenishment-suggestion/list', { params })
  },
  getStatistics() {
    return request.get('/wms/replenishment-suggestion/statistics')
  },
  generate(data: { warehouseId?: number; replenishDays?: number }) {
    return request.post('/wms/replenishment-suggestion/generate', data)
  },
  adopt(id: number) {
    return request.post(`/wms/replenishment-suggestion/${id}/adopt`)
  },
  ignore(id: number) {
    return request.post(`/wms/replenishment-suggestion/${id}/ignore`)
  },
}

// ==================== 价格管理 Price ====================
export const priceListApi = {
  getPage(params?: { storeId?: number; keyword?: string } & PageParam) {
    return request.get('/price/list/page', { params })
  },
  getDetail(id: number) {
    return request.get(`/price/list/${id}`)
  },
  // 取商品当前生效价（门店价优先、回落全局价）
  getEffective(productId: number, storeId?: number | null) {
    return request.get('/price/list/effective', { params: { productId, storeId: storeId ?? undefined } })
  },
  save(data: any) {
    return request.post('/price/list/save', data)
  },
  update(data: any) {
    return request.put('/price/list/update', data)
  },
  delete(id: number) {
    return request.delete(`/price/list/${id}`)
  },
  // 专用启停接口，只改状态不提交整行
  updateStatus(id: number, status: string) {
    return request.post(`/price/list/${id}/status`, null, { params: { status } })
  },
}

// ==================== 调价单 PriceChange ====================
export const priceChangeApi = {
  getPage(params?: { status?: string; keyword?: string } & PageParam) {
    return request.get('/price/change/page', { params })
  },
  create(data: any) {
    return request.post('/price/change/create', data)
  },
  // 审批人由后端从登录会话解析，前端不传 approverName
  approve(id: number) {
    return request.post(`/price/change/${id}/approve`)
  },
  reject(id: number) {
    return request.post(`/price/change/${id}/reject`)
  },
  // 作废/删除调价单（仅待审批/已拒绝，已生效需先冲销）
  remove(id: number) {
    return request.delete(`/price/change/${id}`)
  },
}

// ==================== 促销活动 Promotion ====================
export const promotionApi = {
  // 补 businessType，与后端 /promotion/page 入参对齐（此前缺失导致业态筛选失效）
  getPage(params?: { promotionType?: string; status?: string; keyword?: string; businessType?: string } & PageParam) {
    return request.get('/promotion/page', { params })
  },
  getDetail(id: number) {
    return request.get(`/promotion/${id}`)
  },
  getItems(id: number) {
    return request.get(`/promotion/${id}/items`)
  },
  create(data: any) {
    return request.post('/promotion/create', data)
  },
  addItems(id: number, items: any[]) {
    return request.post(`/promotion/${id}/items`, items)
  },
  // 编辑活动（仅未开始/进行中允许）
  update(id: number, data: any) {
    return request.put(`/promotion/${id}`, data)
  },
  // 删除活动（仅已取消/已结束允许）
  remove(id: number) {
    return request.delete(`/promotion/${id}`)
  },
  cancel(id: number) {
    return request.post(`/promotion/${id}/cancel`)
  },
  // 手动启用（补救状态未流转：时间窗已到但仍显示「未开始」）
  start(id: number) {
    return request.post(`/promotion/${id}/start`)
  },
}

// ==================== 商城订单 Mall Order ====================
export const mallOrderApi = {
  getPage(params?: { status?: string; orderType?: string; channel?: string; keyword?: string } & PageParam) {
    return request.get('/mall-order/list', { params })
  },
  getDetail(id: number) {
    return request.get(`/mall-order/${id}`)
  },
  updateStatus(id: number, status: string) {
    return request.put(`/mall-order/${id}/status`, { status })
  },
  /** 商城发货（录入物流公司与运单号，订单流转到配送中） */
  ship(id: number, data: { deliveryCompany: string; deliveryNo: string }) {
    return request.put(`/mall-order/${id}/ship`, data)
  },
  /** 物流轨迹列表 */
  getTracks(id: number) {
    return request.get(`/mall-order/${id}/tracks`)
  },
  /** 回推物流轨迹（sign=true 且订单配送中时联动完成） */
  pushTrack(id: number, data: { status?: string; description: string; location?: string; sign?: boolean }) {
    return request.post(`/mall-order/${id}/tracks`, data)
  },
}

// ==================== 商城售后 Mall After Sale ====================
export const mallAfterSaleApi = {
  getPage(params?: { status?: number; orderNo?: string; storeId?: number } & PageParam) {
    return request.get('/after-sales/list', { params })
  },
  getDetail(id: number) {
    return request.get(`/after-sales/${id}`)
  },
  /** 审核：approve=true 通过并整单退款；false 驳回 */
  audit(id: number, data: { approve: boolean; auditRemark?: string }) {
    return request.post(`/after-sales/${id}/audit`, data)
  },
}

// ==================== 商城评价 Mall Review ====================
export const mallReviewApi = {
  getPage(params?: { productId?: number; rating?: number; status?: number; keyword?: string } & PageParam) {
    return request.get('/reviews/list', { params })
  },
  reply(id: number, reply: string) {
    return request.post(`/reviews/${id}/reply`, { reply })
  },
  /** status: 0-正常 1-隐藏 */
  updateStatus(id: number, status: 0 | 1) {
    return request.put(`/reviews/${id}/status`, null, { params: { status } })
  },
}

// ==================== 商城发票 Mall Invoice ====================
export const mallInvoiceApi = {
  getPage(params?: { status?: number; keyword?: string } & PageParam) {
    return request.get('/invoices/list', { params })
  },
  /** 开具发票：回填发票号码与文件地址 */
  issue(id: number, data: { invoiceNo?: string; fileUrl?: string; remark?: string }) {
    return request.post(`/invoices/${id}/issue`, data)
  },
  /** 驳回申请：需填写驳回原因 */
  reject(id: number, remark: string) {
    return request.post(`/invoices/${id}/reject`, { remark })
  },
}

// ==================== 商城配置 Mall Config ====================
export const mallConfigApi = {
  getPage(params?: PageParam) {
    return request.get('/mall-config/list', { params })
  },
  getByKey(key: string) {
    return request.get('/mall-config/list', { params: { configType: key } })
  },
  save(data: any) {
    return request.post('/mall-config', data)
  },
  update(data: any) {
    return request.put('/mall-config', data)
  },
  delete(id: number) {
    return request.delete(`/mall-config/${id}`)
  },
  getBanners() {
    return request.get('/mall-config/list', { params: { configType: 'banner' } })
  },
}

// ==================== 优惠券模板 Coupon Template ====================
export const couponTemplateApi = {
  getPage(params?: { type?: string; status?: string; couponScene?: string } & PageParam) {
    return request.get('/mall-config/coupon/list', { params })
  },
  save(data: any) {
    return request.post('/mall-config/coupon', data)
  },
  update(data: any) {
    return request.put('/mall-config/coupon', data)
  },
  delete(id: number) {
    return request.delete(`/mall-config/coupon/${id}`)
  },
  distribute(data: { templateId: number; distributeType: 'manual' | 'batch'; customerId?: number; memberLevel?: string }) {
    return request.post('/mall-config/coupon/distribute', data)
  },
  getStatistics(id: number) {
    return request.get(`/mall-config/coupon/statistics/${id}`)
  },
  /** 批量统计，避免列表逐行请求 */
  getStatisticsBatch(ids: number[]) {
    return request.get('/mall-config/coupon/statistics/batch', { params: { ids: ids.join(',') } })
  },
  /** 启用/停用模板 */
  updateStatus(id: number, status: '0' | '1') {
    return request.put(`/mall-config/coupon/${id}/status`, null, { params: { status } })
  },
}

// ==================== 拼团管理 Group Buy ====================
export const groupBuyApi = {
  getList(params?: { status?: string; storeId?: number; pageNum?: number; pageSize?: number }) {
    return request.get('/group-buy/list', { params })
  },
}

// ==================== 饮品配方 Drink Recipe ====================
export const drinkRecipeApi = {
  getList() {
    return request.get('/drink-recipe/list')
  },
  getByDish(dishId: number) {
    return request.get(`/drink-recipe/by-dish/${dishId}`)
  },
  save(data: any) {
    return request.post('/drink-recipe/save', data)
  },
  delete(id: number) {
    return request.delete(`/drink-recipe/${id}`)
  },
}

// ==================== 会员等级配置 Member Level Config ====================
export const memberLevelApi = {
  getList() {
    return request.get('/member-level/list')
  },
  save(data: any) {
    return request.post('/member-level/save', data)
  },
  delete(id: number) {
    return request.delete(`/member-level/${id}`)
  },
  /** 手动触发当日生日券发放（运营补发），返回 { issued } */
  issueBirthdayCoupon() {
    return request.post('/member-level/issue-birthday-coupon')
  },
  recharge(data: { customerId: number; amount: number; storeId?: number; operatorId?: number; remark?: string }) {
    return request.post('/member-level/recharge', data)
  },
  /** 储值退款（余额扣减），remark 为退款原因必填 */
  refund(data: { customerId: number; amount: number; remark: string; storeId?: number; operatorId?: number }) {
    return request.post('/member-level/refund', data)
  },
  // 储值支付必须关联真实订单，orderId 由后端强校验
  storedPay(data: { customerId: number; amount: number; orderId: number; storeId?: number; operatorId?: number }) {
    return request.post('/member-level/stored-pay', data)
  },
  getGrowthProgress(customerId: number) {
    return request.get('/member-level/growth-progress', { params: { customerId } })
  },
}

// ==================== 扫码点位 Scan Spot (餐饮管理) ====================
export const scanSpotApi = {
  getList(params?: { storeId?: number; keyword?: string } & PageParam) {
    return request.get('/restaurant/scan-spot/list', { params })
  },
  save(data: any) {
    return request.post('/restaurant/scan-spot', data)
  },
  update(data: any) {
    return request.put('/restaurant/scan-spot', data)
  },
  delete(id: number) {
    return request.delete(`/restaurant/scan-spot/${id}`)
  },
  generateQrCode(id: number) {
    return request.post(`/restaurant/scan-spot/${id}/qrcode`)
  },
}

// ==================== POS收银台 ====================
export const posApi = {
  openSession(data: { storeId: number; openingCash?: number }) {
    return request.post('/pos/session/open', data)
  },
  closeSession(data: { sessionId: number; closingCash: number; remark?: string }) {
    return request.post('/pos/session/close', data)
  },
  getCurrentSession(storeId: number) {
    return request.get('/pos/session/current', { params: { storeId } })
  },
  getSessionStats(sessionId: number) {
    return request.get('/pos/session/stats', { params: { sessionId } })
  },
  createOrder(data: any) {
    return request.post('/pos/order', data)
  },
  getOrders(params?: { storeId?: number; channel?: string } & PageParam) {
    return request.get('/pos/orders', { params })
  },
  getReceipt(id: number) {
    return request.get(`/pos/orders/${id}/receipt`)
  },
  getStats(storeId: number) {
    return request.get('/pos/stats', { params: { storeId } })
  },
}

// ==================== 外卖管理 ====================
export const deliveryApi = {
  getOrders(params?: { storeId?: number; platform?: string; status?: string } & PageParam) {
    return request.get('/delivery/orders', { params })
  },
  acceptOrder(id: number) {
    return request.post(`/delivery/orders/${id}/accept`)
  },
  readyOrder(id: number) {
    return request.post(`/delivery/orders/${id}/ready`)
  },
  pickedOrder(id: number) {
    return request.post(`/delivery/orders/${id}/picked`)
  },
  cancelOrder(id: number, reason?: string) {
    return request.post(`/delivery/orders/${id}/cancel`, null, { params: { reason } })
  },
  getConfig(params?: { storeId?: number; platform?: string } & PageParam) {
    return request.get('/delivery/config', { params })
  },
  saveConfig(data: any) {
    return request.post('/delivery/config', data)
  },
  updateConfig(data: any) {
    return request.put('/delivery/config', data)
  },
  deleteConfig(id: number) {
    return request.delete(`/delivery/config/${id}`)
  },
  // 菜品映射
  getMappings(params?: { storeId?: number; platform?: string; syncStatus?: string } & PageParam) {
    return request.get('/delivery/mappings', { params })
  },
  deleteMapping(id: number) {
    return request.delete(`/delivery/mappings/${id}`)
  },
  // 同步
  syncDish(params: { storeId: number; dishId: number; platform: string }) {
    return request.post('/delivery/sync/dish', null, { params })
  },
  syncProduct(params: { storeId: number; productId: number; platform: string }) {
    return request.post('/delivery/sync/product', null, { params })
  },
  batchSync(params: { storeId: number; platform: string; syncType?: string }) {
    return request.post('/delivery/sync/batch', null, { params })
  },
  batchSyncStock(params: { storeId: number; platform: string }) {
    return request.post('/delivery/sync/stock', null, { params })
  },
  testConnection(params: { storeId: number; platform: string }) {
    return request.post('/delivery/test-connection', null, { params })
  },
}

// ==================== 餐饮菜品管理 Dish ====================
export const dishApi = {
  listCategories(storeId: number) {
    return request.get('/dish/categories', { params: { storeId } })
  },
  saveCategory(data: any) {
    return request.post('/dish/category', data)
  },
  updateCategory(data: any) {
    return request.put('/dish/category', data)
  },
  deleteCategory(id: number) {
    return request.delete(`/dish/category/${id}`)
  },
  listDishes(storeId: number, categoryId?: number) {
    return request.get('/dish/list', { params: { storeId, categoryId } })
  },
  saveDish(data: any) {
    return request.post('/dish', data)
  },
  updateDish(data: any) {
    return request.put('/dish', data)
  },
  deleteDish(id: number) {
    return request.delete(`/dish/${id}`)
  },
  getDishDetail(id: number) {
    return request.get(`/dish/${id}`)
  },
  listSpecs(dishId: number) {
    return request.get(`/dish/${dishId}/specs`)
  },
  saveSpec(dishId: number, data: any) {
    return request.post(`/dish/${dishId}/spec`, data)
  },
  deleteSpec(id: number) {
    return request.delete(`/dish/spec/${id}`)
  },
  listMethods(dishId: number) {
    return request.get(`/dish/${dishId}/methods`)
  },
  saveMethod(dishId: number, data: any) {
    return request.post(`/dish/${dishId}/method`, data)
  },
  deleteMethod(id: number) {
    return request.delete(`/dish/method/${id}`)
  },
}

// ==================== 餐饮餐台管理 RestaurantTable ====================
export const restaurantTableApi = {
  list(storeId: number) {
    return request.get('/restaurant-table/list', { params: { storeId } })
  },
  save(data: any) {
    return request.post('/restaurant-table', data)
  },
  update(data: any) {
    return request.put('/restaurant-table', data)
  },
  delete(id: number) {
    return request.delete(`/restaurant-table/${id}`)
  },
  open(id: number, orderId?: number) {
    return request.post(`/restaurant-table/${id}/open`, { orderId })
  },
  clear(id: number) {
    return request.post(`/restaurant-table/${id}/clear`)
  },
}

// ==================== 餐饮原料管理 RawMaterial ====================
export const rawMaterialApi = {
  list(params: { storeId?: number; category?: string; keyword?: string }) {
    return request.get('/raw-material/list', { params })
  },
  categories(storeId: number) {
    return request.get('/raw-material/categories', { params: { storeId } })
  },
  lowStock(params: { storeId?: number; keyword?: string }) {
    return request.get('/raw-material/low-stock', { params })
  },
  save(data: any) {
    return request.post('/raw-material', data)
  },
  update(data: any) {
    return request.put('/raw-material', data)
  },
  delete(id: number) {
    return request.delete(`/raw-material/${id}`)
  },
}

// ==================== 餐饮加料主数据 DishAddon ====================
export const dishAddonApi = {
  list(params?: { onlyEnabled?: boolean }) {
    return request.get('/dish/addon/list', { params })
  },
  save(data: { addonName: string; price: number; status?: string; sortOrder?: number; remark?: string }) {
    return request.post('/dish/addon', data)
  },
  update(data: { id: number; addonName: string; price: number; status?: string; sortOrder?: number; remark?: string }) {
    return request.put('/dish/addon', data)
  },
  delete(id: number) {
    return request.delete(`/dish/addon/${id}`)
  },
}

// ==================== 餐饮菜品配方 DishRecipe ====================
export const dishRecipeApi = {
  listByDish(dishId: number) {
    return request.get('/dish-recipe/list', { params: { dishId } })
  },
  save(data: { dishId: number; materialId: number; quantity: number; lossRate?: number; remark?: string }) {
    return request.post('/dish-recipe/save', data)
  },
  delete(id: number) {
    return request.delete(`/dish-recipe/${id}`)
  },
  costCard(params: { storeId: number; keyword?: string }) {
    return request.get('/dish-recipe/cost-card', { params })
  },
  refreshCost(storeId: number) {
    return request.post('/dish-recipe/cost-card/refresh', null, { params: { storeId } })
  },
  deductions(params: { storeId?: number; materialId?: number; keyword?: string; startDate?: string; endDate?: string; pageNum: number; pageSize: number }) {
    return request.get('/dish-recipe/deductions', { params })
  },
}

// ==================== 门店商品管理 StoreProduct ====================
export const storeProductApi = {
  listByStore(storeId: number, status?: string) {
    return request.get('/store-product/list', { params: { storeId, status } })
  },
  getPage(params: { storeId: number; status?: string; keyword?: string; pageNum?: number; pageSize?: number }) {
    return request.get('/store-product/page', { params })
  },
  batchAssign(storeId: number, productIds: number[]) {
    return request.post('/store-product/batch-assign', { storeId, productIds })
  },
  batchRemove(storeId: number, productIds: number[]) {
    return request.post('/store-product/batch-remove', { storeId, productIds })
  },
  update(data: { id: number; status?: string; storePrice?: number }) {
    return request.post('/store-product/update', data)
  },
  listByProduct(productId: number) {
    return request.get(`/store-product/by-product/${productId}`)
  },
  isAvailable(storeId: number, productId: number) {
    return request.get('/store-product/available', { params: { storeId, productId } })
  },
}

// ==================== 支付配置 PaymentConfig ====================
export const payConfigApi = {
  getList(params?: { keyword?: string; status?: string } & PageParam) {
    return request.get('/payment/config/list', { params })
  },
  getEnabled() {
    return request.get('/payment/config/enabled')
  },
  getById(id: number) {
    return request.get(`/payment/config/${id}`)
  },
  save(data: { channelCode: string; channelName: string; configJson?: string; isDefault?: number; status?: string; remark?: string }) {
    return request.post('/payment/config', data)
  },
  update(data: { id: number; channelName?: string; configJson?: string; remark?: string }) {
    return request.put('/payment/config', data)
  },
  delete(id: number) {
    return request.delete(`/payment/config/${id}`)
  },
  toggleStatus(id: number) {
    return request.put(`/payment/config/${id}/toggle`)
  },
  setDefault(id: number) {
    return request.put(`/payment/config/${id}/default`)
  },
}

// ==================== 交付基座 Platform ====================
/** 对外访问地址视图 */
export interface PublicUrlInfo {
  /** 当前生效的对外地址 */
  url: string
  /** 是否已写入系统参数；false 表示仍在用部署时的配置兜底值 */
  configured: boolean
  /** 是否为局域网/本机地址（微信小程序不可用） */
  privateAddress: boolean
  /** 建议值：管理员当前访问运营平台所用的地址 */
  suggestedUrl: string
  /**
   * 部署形态
   * - installer：安装包部署，域名随装机而变，本页可改
   * - manual：手动部署，地址由部署配置决定，本页不提供修改
   * - dev：本地开发环境
   */
  deployMode: 'installer' | 'manual' | 'dev'
  /** 是否允许在本页修改对外地址（仅安装包部署为 true） */
  addressEditable: boolean
  /** 地址维护方式说明，页面直接展示；可编辑时为空串 */
  addressHint: string
}

/** 预检单项结论 */
export interface PreflightCheckItem {
  /** 检查项标识：format / scope / dns / reachable */
  key: string
  /** 检查项名称 */
  label: string
  /** PASS-通过；WARN-可用但有前提；FAIL-不可用 */
  status: 'PASS' | 'WARN' | 'FAIL'
  /** 结论说明与修复建议 */
  detail: string
}

/** 预检结果 */
export interface PreflightResult {
  /** 是否全部通过（WARN 不影响通过） */
  passed: boolean
  items: PreflightCheckItem[]
}

/** 消费者端小程序出包信息 */
export interface MiniProgramPackageInfo {
  /** 编译产物模板是否已随交付包提供 */
  templateReady: boolean
  /** 本次实际查找的模板目录，模板缺失时用于核对交付包是否拷全 */
  templatePath: string
  /** 会被写入小程序的接口地址 */
  publicUrl: string
  /** 地址是否已在系统参数中正式配置 */
  publicUrlConfigured: boolean
  /** 地址是否满足微信上线要求（公网 HTTPS） */
  publicUrlOnline: boolean
  /** 模板版本，便于确认交付包是否已更新 */
  templateVersion: string
  /** 部署形态：installer 安装包部署 / manual 手动部署 / dev 本地开发 */
  deployMode: 'installer' | 'manual' | 'dev'
  /** 对外地址是否允许在运营平台修改；手动部署为 false */
  addressEditable: boolean
}

/** 公网穿透状态 */
export interface FrpTunnelStatus {
  /** 是否运行在客户现场的部署目录；false 表示开发环境 */
  deployed: boolean
  /**
   * 接入方式
   * - tunnel：内网穿透（安装包模式），公网由 frpc 建立，可开关
   * - direct：直连部署（手动部署等原有方式），公网由服务器网络提供，无需也不能开关
   * - none：未检测到部署目录（开发环境）
   */
  accessMode: 'tunnel' | 'direct' | 'none'
  /** 是否由安装程序部署（存在 config\install.json），决定提示里能否让用户双击重配脚本 */
  installerDeployed: boolean
  /** 是否已配置穿透（存在 frpc.toml） */
  configured: boolean
  /** 是否支持在页面上开关 */
  switchable: boolean
  /** 开关意图：true-允许公网访问 */
  enabled: boolean
  /** 公网域名 */
  domain: string
  /** 网关地址 */
  serverAddr: string
  /** 网关端口 */
  serverPort: number
  /** 映射的本机端口 */
  localPort: number
  /** 计划任务是否为守护模式 */
  guardMode: boolean
  /** 守护进程是否在线 */
  guardAlive: boolean
  /** 守护进程最后一次心跳时间 */
  guardHeartbeat: string
  /** frpc 进程是否在运行 */
  frpcRunning: boolean
  /** 最近一次失败的中文原因；无失败记录时为 null */
  lastError: string | null
  /** 最近一次失败的发生时间 */
  lastErrorAt: string
  /** 最近一次成功建链的时间 */
  lastSuccessAt: string
  /** 补充说明 */
  message: string
}

/** 公网可达性探测结果 */
export interface FrpTunnelProbe {
  /** 探测目标地址 */
  target: string
  /** 是否连通 */
  reachable: boolean
  /** HTTP 状态码；0 表示连不上 */
  statusCode: number
  /** 结论说明 */
  message: string
}

/** Windows 安装包下载信息 */
export interface ClientDownloadInfo {
  /** 安装包地址：厂商云服务器上的固定文件名，每次下载都是最新版 */
  url: string
  /** 展示用大小，如「约 195 MB」 */
  sizeText: string
  /** 当前这套系统运行的版本 */
  currentVersion: string
  /** 部署形态：manual 时后台不展示 Windows 安装包入口 */
  deployMode: 'installer' | 'manual' | 'dev'
}

export const platformApi = {
  getPublicUrl() {
    return request.get('/platform/public-url')
  },
  updatePublicUrl(url: string) {
    return request.put('/platform/public-url', { url })
  },
  preflightPublicUrl(url: string) {
    return request.post('/platform/public-url/preflight', { url })
  },
  getMiniProgramInfo() {
    return request.get('/platform/mini-program/info')
  },
  /** Windows 安装包地址：安装包在厂商服务器上，客户本机不放这个包 */
  getClientDownload() {
    return request.get('/platform/client-download')
  },
  /** 出包返回的是 zip 流，拦截器对 responseType=blob 直接返回原始 data */
  downloadMiniProgramPackage() {
    return request.get('/platform/mini-program/package', {
      responseType: 'blob',
      // 包内含当前对外地址，任何一层缓存都会让客户拿到过期地址
      headers: { 'Cache-Control': 'no-store' },
    })
  },
  /** 公网穿透状态：只读本机文件与进程，不发起外部请求 */
  getTunnelStatus() {
    return request.get('/platform/tunnel')
  },
  /** 开关公网穿透：仅内网可操作，公网来源会被后端拒绝 */
  switchTunnel(enabled: boolean) {
    return request.put('/platform/tunnel', { enabled })
  },
  /** 探测公网可达性：服务端主动访问自己的公网域名，最长约 6 秒 */
  probeTunnel() {
    return request.post('/platform/tunnel/probe')
  },
}

// ==================== 药店处方审核 Pharmacy Prescription ====================
export const pharmacyPrescriptionApi = {
  /** 处方分页：reviewStatus 0待审核 1已通过 2已驳回；channel mall/POS */
  getPage(params?: {
    reviewStatus?: string
    orderNo?: string
    storeId?: number
    channel?: string
  } & PageParam) {
    return request.get('/pharmacy/prescription/page', { params })
  },
  /** 按订单查处方详情（含照片签名地址、处方药明细、GSP 批号效期） */
  getByOrder(orderId: number) {
    return request.get(`/pharmacy/prescription/by-order/${orderId}`)
  },
  /** 药师审核：reviewStatus 1通过 2驳回（驳回联动取消订单并退款） */
  review(id: number, data: { reviewStatus: '1' | '2'; reviewRemark?: string }) {
    return request.put(`/pharmacy/prescription/${id}/review`, data)
  },
}

