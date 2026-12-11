import { useDictStore } from '@/store'

/**
 * 字典数据未刷新时用内置文案兜底，
 * 避免总部列表把「已撤回」显示成 "3" 或 "-"
 */
const BUILTIN_LABELS: Record<string, Record<string, string>> = {
  audit_status: { '0': '待审核', '1': '已通过', '2': '已驳回', '3': '已撤回' },
  // 明细履约状态与收货语义共用一列，字典未刷新时兜底；0 在发货前表示未配货
  picking_status: { '0': '待收货', '1': '已收货', '2': '部分收货', '3': '异常' },
  receiving_status: { '0': '待收货', '1': '已收货', '2': '部分收货', '3': '异常' },
  // 字典项缺 CAN/CUP/CATTY 或缓存未刷新时兜底，避免商品单位直接露英文码
  product_unit: {
    BOX: '箱', BAG: '袋', BUCKET: '桶', BOTTLE: '瓶', PIECE: '个',
    TRAY: '盘', ROLL: '卷', KG: 'kg', PACK: '包', CASE: '件',
    CAN: '罐', CUP: '杯', CATTY: '斤', ROOT: '根', TOTE: '提',
    '个': '个', '盒': '盒'
  },
  // 异常类型在后端是固定枚举（StatusEnum.AbnormalType），
  // 自动巡检会写入 OVERDUE_PICKING / OVERDUE_SHIPPING，而字典 abnormal_type 历史数据里只有 6 项，
  // 缺项时列表会直接露出英文码。文案与后端枚举保持一致。
  abnormal_type: {
    QUALITY_ISSUE: '质量问题',
    QUANTITY_SHORTAGE: '数量短缺',
    WRONG_PRODUCT: '错发商品',
    DELAY_DELIVERY: '延迟配送',
    OVERDUE_PICKING: '逾期未配货',
    OVERDUE_SHIPPING: '逾期未发货',
    PRICE_DISPUTE: '价格争议',
    OTHER: '其他异常'
  },
  // 业务侧封闭枚举兜底，避免详情页直接露 IQC 这类编码；
  // 文案与库内字典项 qms_inspection_type 保持一致
  qms_inspection_type: { IQC: '来料检验', IPQC: '过程检验', OQC: '出货检验' },
  org_type: {
    GROUP: '集团总部',
    BRANCH: '区域/分公司',
    FRANCHISEE: '加盟商',
    COMPANY: '公司',
    // 历史录入的组织类型存在小写写法（如 company），字典按原值兜底
    company: '公司'
  },
  // 出库类型：统计报表与出库管理页共用同一套文案，避免同一业务在不同页面叫法不一
  // 0-门店配送、2-调拨出库由调拨单审核生成，不出现在手工登记下拉里
  wms_outbound_type: {
    '0': '门店配送',
    '1': '采购退货',
    '2': '调拨出库',
    '3': '其他出库',
    '4': '报损出库',
    '5': '领用出库'
  },
  // 仓储编码是后端封闭枚举（StatusEnum.Wms*），文案与码值必须与枚举逐项一致
  wms_inbound_type: {
    '1': '采购入库',
    '2': '退货入库',
    '3': '盘盈入库',
    '4': '调拨入库',
    '5': '期初入库',
    '6': '其他入库'
  },
  // 0-待收货只出现在调拨入库，门店确认收货后转已入库
  wms_inbound_status: { '0': '待收货', '2': '已入库', '3': '已作废' },
  // 出库是资产流出，门店只发起，总部审核通过才扣减库存
  wms_outbound_status: { '0': '待审核', '1': '已出库', '2': '已驳回', '3': '已作废' },
  // 盘点类型：全盘按在库商品生成清单，抽盘只登记差异商品，与后端 WmsStocktakeType 一致
  wms_stocktake_type: { '0': '全盘', '1': '抽盘' },
  wms_stocktake_status: { '0': '待审核', '1': '已生效', '2': '已驳回', '3': '已作废', '4': '盘点中' },
  // 调拨沿用出库类型码值，0 与 2 流程同构
  wms_transfer_type: { '0': '门店配送', '2': '调拨出库' },
  // 审核通过即两侧入账，调入店确认收货后完成
  wms_transfer_status: { '0': '待审核', '1': '待收货', '2': '已完成', '3': '已驳回', '4': '已作废' },
  wms_change_type: {
    '1': '采购入库',
    '2': '期初入库',
    '3': '盘盈入库',
    '4': '调拨入库',
    '5': '其他入库',
    '6': '退货入库',
    '7': '报损出库',
    '8': '盘亏出库',
    '9': '调拨出库',
    '10': '退供出库',
    '11': '领用出库',
    '12': '其他出库',
    '13': '入库作废回滚',
    '14': '出库作废回滚',
    '15': '销售出库',
    '16': '销售退货入库'
  },
  // 往来台账是后端封闭枚举（StatusEnum.LedgerEntryType），库里没有对应字典分类，
  // 文案与码值必须逐项对齐，否则应付台账会把「2」直接怼给用户
  ledger_entry_type: {
    '1': '采购下单',
    '2': '采购收货',
    '3': '采购退供',
    '4': '折让赔款',
    '5': '发票登记',
    '6': '付款登记',
    '7': '下单作废回滚',
    '8': '收货作废回滚',
    '9': '退供作废回滚',
    '10': '结算单作废回滚'
  },
  // 发票与付款共用一张结算单，只有已确认才进台账
  finance_bill_type: { '1': '发票登记', '2': '付款登记' },
  finance_bill_status: { '0': '待审核', '1': '已确认', '2': '已驳回', '3': '已作废' },
  // 销售单登记即生效，作废只限当日或次日，跨期走销售退货
  sale_status: { '0': '生效', '1': '已作废' },
  sale_source_type: { manual: '总部登记', store: '门店登记', import: '外部导入' },
  // 站内通知的业务分类（sys_notification.notify_type），后端按业务模块直接落码，
  // 未命中时仍原样返回，便于新增业务模块时不改前端
  notify_type: {
    business: '业务通知',
    system: '系统消息',
    purchase_request: '要货申请',
    purchase_order: '采购单',
    purchase_plan: '采购计划',
    purchase_abnormal: '履约异常',
    inquiry: '询价',
    quote: '报价',
    supplier: '供应商',
    supplier_eval: '供应商评估',
    price_change: '商品调价',
    stock: '库存预警',
    cost: '成本核算',
    marketing: '营销活动',
    sales: '销售',
    pos: '门店收银',
    restaurant: '餐饮订单',
    delivery: '配送',
    tms: '运输调度',
    report: '报表',
    qms: '质检',
    wms_inbound: '入库作业',
    wms_outbound: '出库作业',
    wms_pick: '拣货作业',
    wms_transfer: '移库作业',
    wms_check: '盘点作业',
    wms_replenish: '补货建议',
    wms_expiry: '效期预警',
    wms_zone: '库区预警',
    wms_alarm: '仓储告警',
    finance_ar: '应收账款',
    finance_ap: '应付账款',
    finance_pay: '付款',
    finance_invoice: '发票',
    finance_expense: '费用报销',
    finance_statement: '对账结算'
  },
  // 订单渠道（mall_order.channel）友好名兜底。
  // 仅用于展示可读性，不参与任何业务判断：租户可在字典 order_channel 里覆盖，
  // 未命中则原样显示渠道值，新增渠道（新行业、新平台）不需要改前端代码。
  order_channel: {
    pos: '门店收银',
    self_scan: '扫码点餐',
    scan: '扫码点餐',
    dine_in: '堂食',
    takeaway: '外带',
    mall: '线上商城',
    mini: '小程序',
    meituan: '美团',
    eleme: '饿了么',
    jd: '京东到家',
    douyin: '抖音',
    // 后端已把 channel 统一 LOWER() 归一，这里按小写兜底；
    // 历史数据里出现过 WECHAT 这种写法，归一后落在这一条上
    wechat: '微信',
    // 后端把空渠道归入 unknown 桶，不能让老板看到一个英文单词
    unknown: '未标注渠道'
  },
  // AI 调用记录的三个封闭枚举来自后端（AiTaskLedger 的 status、ai_task_log 的 end_code 与
  // trigger_type、need_level），库里没有对应字典分类，文案与码值必须逐项对齐；
  // 环节名不在这里——它由 AiTaskType 随出参下发，前端再存一份就成了第二份真相
  ai_task_status: { '0': '待执行', '1': '已生成', '2': '已采纳', '3': '已忽略', '4': '失败/跳过' },
  ai_end_code: { admin: '管理端', store: '门店端', supplier: '供应商端' },
  ai_trigger_type: { '0': '手动点击', '1': '定时批量', '2': '上游串联' },
  ai_need_level: { '1': 'S1 内部', '2': 'S2 商业敏感' }
}

export function useDict() {
  const dictStore = useDictStore()

  /**
   * 取字典展示文案。
   * @param fallback 字典与内置映射都未命中时的占位文案。配置类页面（如通知类型）传「未分类」，
   * 可避免历史脏数据把原始编码直接怼到用户脸上；不传则原样返回——
   * 渠道、业态这类开放枚举允许租户自定义取值，不能硬编码成「未知」。
   */
  const getDictLabel = (categoryCode: string, itemValue: string, fallback?: string): string => {
    if (!itemValue) return '-'
    const label = dictStore.getItemLabel(categoryCode, itemValue)
    // getItemLabel 未命中时会把原值原样返回，此时再走内置文案兜底（如 CAN→罐），
    // 否则 BUILTIN_LABELS 永远不生效
    if (label && label !== itemValue) return label
    return BUILTIN_LABELS[categoryCode]?.[itemValue] || fallback || itemValue || '-'
  }

  const getDictItems = (categoryCode: string) => {
    return dictStore.getItems(categoryCode)
  }

  /**
   * 内置兜底字典项：后端分类为空（新装库尚未刷种子、或分类刚新建）时用它渲染筛选项，
   * 否则下拉会只剩「全部」一项，用户无法按类型筛选
   */
  const getBuiltinDictItems = (categoryCode: string): Array<{ itemValue: string; itemLabel: string }> => {
    const map = BUILTIN_LABELS[categoryCode]
    if (!map) return []
    return Object.entries(map).map(([itemValue, itemLabel]) => ({ itemValue, itemLabel }))
  }

  const loadDict = async () => {
    await dictStore.loadAllDict()
  }

  return {
    getDictLabel,
    getDictItems,
    getBuiltinDictItems,
    loadDict,
    dictMap: dictStore.dictMap,
    dictLoaded: dictStore.loaded,
  }
}
