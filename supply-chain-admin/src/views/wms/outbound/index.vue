<template>
  <div class="wms-outbound-page">
    <PageHeader title="出库单" description="报损、领用、退供等出库场景，审核通过后按明细扣减门店仓库存，库存不足整笔拦截" />

    <ContentCard>
      <FilterBar>
        <el-select v-model="filter.storeId" placeholder="全部门店" clearable filterable style="width: 170px">
          <el-option v-for="item in storeList" :key="item.id" :label="item.storeName" :value="item.id" />
        </el-select>
        <el-input
          v-model="filter.keyword"
          placeholder="出库单号 / 来源单号"
          clearable
          style="width: 200px"
          @keyup.enter="handleSearch"
        />
        <el-select v-model="filter.outboundType" placeholder="出库类型" clearable style="width: 140px">
          <el-option
            v-for="item in outboundTypeOptions"
            :key="item.itemValue"
            :label="item.itemLabel"
            :value="item.itemValue"
          />
        </el-select>
        <el-select v-model="filter.status" placeholder="状态" clearable style="width: 120px">
          <el-option
            v-for="item in statusOptions"
            :key="item.itemValue"
            :label="item.itemLabel"
            :value="item.itemValue"
          />
        </el-select>
        <el-date-picker
          v-model="filter.dateRange"
          type="datetimerange"
          range-separator="至"
          start-placeholder="开始时间"
          end-placeholder="结束时间"
          style="max-width: 320px"
          format="YYYY-MM-DD HH:mm"
          value-format="YYYY-MM-DD HH:mm:ss"
        />
        <template #extra>
          <el-button type="primary" :loading="loading" @click="handleSearch">查询</el-button>
          <el-button @click="resetFilter">重置</el-button>
        </template>
      </FilterBar>

      <div class="table-toolbar">
        <div class="toolbar-left">
          <el-button v-permission="'wmsOutbound:create'" type="primary" @click="openCreate">新建出库单</el-button>
        </div>
      </div>

      <el-table :data="tableData" v-loading="loading" border stripe>
        <el-table-column type="index" label="序号" width="56" align="center" />
        <el-table-column prop="outboundNo" label="出库单号" min-width="180" show-overflow-tooltip />
        <el-table-column prop="storeName" label="门店" min-width="130" show-overflow-tooltip />
        <el-table-column label="出库类型" min-width="110" align="center">
          <template #default="{ row }">
            <el-tag size="small" effect="plain">{{ getDictLabel('wms_outbound_type', row.outboundType) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="来源" min-width="170" show-overflow-tooltip>
          <template #default="{ row }">
            {{ row.sourceNo || (row.sourceType === 'store_submit' ? '门店申请' : '-') }}
          </template>
        </el-table-column>
        <el-table-column prop="supplierName" label="供应商" min-width="150" show-overflow-tooltip />
        <!-- 明细单位不统一（斤/箱/罐），跨行数量合计没有可比性，列表只给金额 -->
        <el-table-column label="出库金额(元)" min-width="120" align="right">
          <template #default="{ row }">{{ formatMoney(row.totalAmount) }}</template>
        </el-table-column>
        <el-table-column label="状态" width="100" align="center">
          <template #default="{ row }">
            <el-tag :type="getStatusTagType(WMS_OUTBOUND_STATUS_TAGS, row.status)" size="small">
              {{ getDictLabel('wms_outbound_status', row.status) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="出库时间" min-width="150" align="center">
          <template #default="{ row }">{{ formatDateTimeMinute(row.outboundTime) || '-' }}</template>
        </el-table-column>
        <el-table-column label="操作" width="150" fixed="right" align="center">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="showDetail(row)">详情</el-button>
            <el-button
              v-if="row.status === '0'"
              v-permission="'wmsOutbound:audit'"
              link
              type="success"
              size="small"
              @click="openAudit(row)"
            >审核</el-button>
            <el-button
              v-if="canCancel(row)"
              v-permission="'wmsOutbound:cancel'"
              link
              type="danger"
              size="small"
              @click="handleCancel(row)"
            >作废</el-button>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty :image-size="80" description="暂无出库单" />
        </template>
      </el-table>

      <div class="pagination-bar">
        <el-pagination
          v-model:current-page="pageParam.pageNum"
          v-model:page-size="pageParam.pageSize"
          :total="total"
          :page-sizes="[10, 20, 50, 100]"
          layout="total, sizes, prev, pager, next"
          @size-change="handleSizeChange"
          @current-change="handlePageChange"
        />
      </div>
    </ContentCard>

    <!-- 新建出库单 -->
    <el-dialog v-model="createVisible" title="新建出库单" width="960px" destroy-on-close>
      <el-form ref="createFormRef" :model="createForm" label-width="96px">
        <el-form-item label="出库门店" required>
          <el-select v-model="createForm.storeId" placeholder="请选择门店" filterable style="width: 260px" @change="onStoreChange">
            <el-option v-for="item in storeList" :key="item.id" :label="item.storeName" :value="item.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="出库类型" required>
          <el-select v-model="createForm.outboundType" placeholder="请选择类型" style="width: 260px" @change="resetItems">
            <el-option
              v-for="item in creatableTypeOptions"
              :key="item.itemValue"
              :label="item.itemLabel"
              :value="item.itemValue"
            />
          </el-select>
          <span class="form-tip">门店配送与调拨出库请在「调拨单」登记</span>
        </el-form-item>

        <template v-if="isPurchaseReturn">
          <el-form-item label="采购单" required>
            <RemoteSelect
              v-model="createForm.orderId"
              :fetch-data="fetchOrderOptions"
              label-key="orderLabel"
              value-key="id"
              placeholder="按采购单号搜索"
              width="320px"
              @change="loadOrderItems"
            />
          </el-form-item>
          <el-form-item label="退货明细">
            <div class="items-block">
              <el-table :data="returnItems" border size="small" max-height="300">
                <el-table-column type="index" label="序号" width="52" align="center" />
                <el-table-column prop="productName" label="商品名称" min-width="150" show-overflow-tooltip />
                <el-table-column prop="specification" label="规格" min-width="90" show-overflow-tooltip />
                <el-table-column label="采购数量" width="100" align="right">
                  <template #default="{ row }">{{ formatQty(row.quantity) }}</template>
                </el-table-column>
                <el-table-column label="采购单价(元)" width="110" align="right">
                  <template #default="{ row }">{{ formatUnitPrice(row.unitPrice) }}</template>
                </el-table-column>
                <el-table-column label="退货数量" width="130" align="center">
                  <template #default="{ row }">
                    <el-input-number v-model="row.outboundQty" :min="0" :precision="2" :controls="false" size="small" style="width: 100px" />
                  </template>
                </el-table-column>
                <template #empty>
                  <el-empty :image-size="50" :description="orderItemsEmptyTip" />
                </template>
              </el-table>
              <div class="items-hint">退货数量不得超过该明细的合格入库量，超退在登记与审核两道都会拦截</div>
            </div>
          </el-form-item>
        </template>

        <el-form-item v-else label="出库明细" required>
          <div class="items-block">
            <el-table :data="createForm.items" border size="small">
              <el-table-column type="index" label="序号" width="52" align="center" />
              <el-table-column label="商品" min-width="220">
                <template #default="{ row }">
                  <RemoteSelect
                    v-model="row.productId"
                    :fetch-data="fetchProductOptions"
                    label-key="productLabel"
                    value-key="id"
                    placeholder="搜索商品名称或编码"
                    :initial-label="row.productName"
                    @change="(val: unknown, option: Record<string, unknown> | undefined) => onProductChange(row, option)"
                  />
                </template>
              </el-table-column>
              <el-table-column label="单位" width="76" align="center">
                <template #default="{ row }">{{ getDictLabel('product_unit', row.unit) }}</template>
              </el-table-column>
              <el-table-column label="出库数量" width="120" align="center">
                <template #default="{ row }">
                  <el-input-number v-model="row.outboundQty" :min="0" :precision="2" :controls="false" size="small" style="width: 96px" />
                </template>
              </el-table-column>
              <el-table-column label="单价(元)" width="120" align="center">
                <template #default="{ row }">
                  <el-input-number v-model="row.unitPrice" :min="0" :precision="4" :controls="false" size="small" style="width: 96px" />
                </template>
              </el-table-column>
              <el-table-column label="备注" min-width="140">
                <template #default="{ row }">
                  <el-input v-model="row.remark" size="small" maxlength="100" placeholder="选填" />
                </template>
              </el-table-column>
              <el-table-column label="操作" width="60" align="center">
                <template #default="{ $index }">
                  <el-button link type="danger" size="small" @click="createForm.items.splice($index, 1)">移除</el-button>
                </template>
              </el-table-column>
            </el-table>
            <el-button size="small" @click="addItemRow">添加一行</el-button>
            <div class="items-hint">单价留空时按最近一次合格入库价、再按商品参考成本取值</div>
          </div>
        </el-form-item>

        <el-form-item label="凭证图片">
          <el-upload
            v-model:file-list="evidenceFileList"
            list-type="picture-card"
            accept="image/*"
            :limit="6"
            :on-exceed="onEvidenceExceed"
            :http-request="uploadEvidence"
          >
            <el-icon><Plus /></el-icon>
          </el-upload>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="createForm.remark" type="textarea" :rows="2" maxlength="200" show-word-limit placeholder="领用/报损事由等" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="createVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="handleCreate">提交</el-button>
      </template>
    </el-dialog>

    <!-- 审核 -->
    <el-dialog v-model="auditVisible" title="出库审核" width="520px" destroy-on-close>
      <el-form :model="auditForm" label-width="96px">
        <el-form-item label="出库单号">{{ auditForm.outboundNo }}</el-form-item>
        <el-form-item label="门店">{{ auditForm.storeName }}</el-form-item>
        <el-form-item label="结果">
          <el-radio-group v-model="auditForm.pass">
            <el-radio :value="true">通过出库</el-radio>
            <el-radio :value="false">驳回</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="审核意见" :required="auditForm.pass === false">
          <el-input
            v-model="auditForm.auditRemark"
            type="textarea"
            :rows="3"
            maxlength="200"
            show-word-limit
            :placeholder="auditForm.pass ? '选填' : '驳回必填'"
          />
        </el-form-item>
      </el-form>
      <div class="audit-tip">通过后按明细扣减门店仓库存，任一行库存不足则整笔失败，单据留在待审核</div>
      <template #footer>
        <el-button @click="auditVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="handleAudit">确认</el-button>
      </template>
    </el-dialog>

    <!-- 详情 -->
    <el-dialog v-model="detailVisible" title="出库单详情" width="1000px" destroy-on-close>
      <el-descriptions :column="3" border class="outbound-detail">
        <el-descriptions-item label="出库单号">{{ current.outboundNo || '-' }}</el-descriptions-item>
        <el-descriptions-item label="门店">{{ current.storeName || '-' }}</el-descriptions-item>
        <el-descriptions-item label="状态">
          <el-tag :type="getStatusTagType(WMS_OUTBOUND_STATUS_TAGS, current.status)" size="small">
            {{ getDictLabel('wms_outbound_status', current.status || '') }}
          </el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="出库类型">{{ getDictLabel('wms_outbound_type', current.outboundType || '') }}</el-descriptions-item>
        <el-descriptions-item label="来源单号">{{ current.sourceNo || '-' }}</el-descriptions-item>
        <el-descriptions-item label="供应商">{{ current.supplierName || '-' }}</el-descriptions-item>
        <el-descriptions-item label="明细项数">{{ current.items?.length ?? '-' }}</el-descriptions-item>
        <el-descriptions-item label="出库金额">{{ formatMoney(current.totalAmount) }}</el-descriptions-item>
        <el-descriptions-item label="出库时间">{{ formatDateTimeMinute(current.outboundTime) || '-' }}</el-descriptions-item>
        <el-descriptions-item label="登记时间">{{ formatDateTimeMinute(current.createTime) || '-' }}</el-descriptions-item>
        <el-descriptions-item label="登记人">{{ current.operatorName || '-' }}</el-descriptions-item>
        <el-descriptions-item label="审核人">{{ current.auditName || '-' }}</el-descriptions-item>
        <el-descriptions-item label="审核时间">{{ formatDateTimeMinute(current.auditTime) || '-' }}</el-descriptions-item>
        <el-descriptions-item label="审核意见" :span="2">{{ current.auditRemark || '-' }}</el-descriptions-item>
        <el-descriptions-item label="备注" :span="3">{{ current.remark || '-' }}</el-descriptions-item>
      </el-descriptions>

      <div v-if="evidenceImageUrls.length" class="evidence-block">
        <div class="evidence-title">凭证图片</div>
        <el-image
          v-for="(url, idx) in evidenceImageUrls"
          :key="url"
          :src="url"
          :preview-src-list="evidenceImageUrls"
          :initial-index="idx"
          fit="cover"
          class="evidence-img"
        />
      </div>

      <el-table :data="current.items || []" border stripe size="small" class="outbound-items">
        <el-table-column type="index" label="序号" width="56" align="center" />
        <el-table-column prop="productCode" label="商品编码" min-width="110" show-overflow-tooltip />
        <el-table-column prop="productName" label="商品名称" min-width="150" show-overflow-tooltip />
        <el-table-column prop="specification" label="规格" min-width="100" show-overflow-tooltip />
        <el-table-column label="单位" width="70" align="center">
          <template #default="{ row }">{{ getDictLabel('product_unit', row.unit) }}</template>
        </el-table-column>
        <!-- 审核时按先到期先出消耗批次，跨批次会拆成多行，这里给出实际出库的批次与效期 -->
        <el-table-column label="批次 / 有效期" min-width="170" show-overflow-tooltip>
          <template #default="{ row }">
            <template v-if="row.batchNo || row.expiryDate">
              {{ row.batchNo || '-' }}<span v-if="row.expiryDate"> · 效期至 {{ row.expiryDate }}</span>
            </template>
            <span v-else>-</span>
          </template>
        </el-table-column>
        <el-table-column label="出库数量" width="100" align="right">
          <template #default="{ row }">{{ formatQty(row.outboundQty) }}</template>
        </el-table-column>
        <el-table-column label="单价(元)" width="100" align="right">
          <template #default="{ row }">{{ formatUnitPrice(row.unitPrice) }}</template>
        </el-table-column>
        <el-table-column label="金额(元)" width="110" align="right">
          <template #default="{ row }">{{ formatMoney(row.amount) }}</template>
        </el-table-column>
        <el-table-column prop="remark" label="备注" min-width="140" show-overflow-tooltip />
        <template #empty>
          <el-empty :image-size="60" description="暂无出库明细" />
        </template>
      </el-table>

      <template #footer>
        <el-button v-if="current.status === '0'" v-permission="'wmsOutbound:audit'" type="success" @click="openAudit(current)">审核</el-button>
        <el-button
          v-if="canCancel(current)"
          v-permission="'wmsOutbound:cancel'"
          type="danger"
          @click="handleCancel(current)"
        >作废</el-button>
        <el-button @click="detailVisible = false">关闭</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
/**
 * 出库单页：总部代登记报损/领用/其他/退供出库，并审核门店发起的申请。
 * 审核通过与库存扣减同事务，数量不足由后端整笔拦截，本页不做库存预校验；
 * 待审核单据作废只改状态，已出库单据作废按明细反向加回库存。
 * 数据来源：wmsApi.getOutboundList / getOutboundDetail / createOutbound / auditOutbound / cancelOutbound。
 */
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus } from '@element-plus/icons-vue'
import { fileApi, productApi, purchaseOrderApi, storeApi, wmsApi } from '@/api'
import PageHeader from '@/components/PageHeader.vue'
import ContentCard from '@/components/ContentCard.vue'
import FilterBar from '@/components/FilterBar.vue'
import RemoteSelect from '@/components/RemoteSelect.vue'
import { fetchAllPages } from '@/utils/fetchAll'
import { formatDateTimeMinute } from '@/utils/date'
import { formatMoney, formatQty, formatUnitPrice } from '@/utils/format'
import { useDict } from '@/utils/dict'
import { WMS_OUTBOUND_STATUS_TAGS, getStatusTagType } from '@/utils/status'

interface OutboundItem {
  id?: number
  orderItemId?: number
  productId?: number
  productCode?: string
  productName?: string
  specification?: string
  unit?: string
  batchNo?: string
  expiryDate?: string
  outboundQty?: number
  unitPrice?: number
  amount?: number
  remark?: string
}

interface OutboundOrder {
  id?: number
  outboundNo?: string
  storeId?: number
  storeName?: string
  outboundType?: string
  sourceType?: string
  sourceNo?: string
  orderId?: number
  supplierName?: string
  totalQty?: number
  totalAmount?: number
  outboundTime?: string
  createTime?: string
  status?: string
  operatorName?: string
  auditName?: string
  auditTime?: string
  auditRemark?: string
  evidenceImages?: string
  remark?: string
  items?: OutboundItem[]
}

/** 手工明细行：单价留空由后端按入库价/参考成本兜底 */
interface ItemRow {
  productId?: number
  productName: string
  unit?: string
  outboundQty?: number
  unitPrice?: number
  remark: string
}

/** 采购明细行：orderItemId 定位采购单明细，退货数量落到 outboundQty */
interface ReturnRow {
  orderItemId: number
  productId: number
  productName: string
  specification?: string
  unit?: string
  quantity?: number
  unitPrice?: number
  outboundQty?: number
}

interface OutboundQuery {
  pageNum: number
  pageSize: number
  storeId?: number
  keyword?: string
  outboundType?: string
  status?: string
  startTime?: string
  endTime?: string
}

/** 门店配送(0)与调拨出库(2)由调拨单审核生成，手工登记不开放，与后端 requireInitiable 保持一致 */
const CREATABLE_TYPES = ['1', '3', '4', '5']
const PURCHASE_RETURN_TYPE = '1'

const route = useRoute()
const { getDictLabel, getDictItems, getBuiltinDictItems } = useDict()

const loading = ref(false)
const submitting = ref(false)
const detailVisible = ref(false)
const createVisible = ref(false)
const auditVisible = ref(false)
const total = ref(0)
const tableData = ref<OutboundOrder[]>([])
const storeList = ref<Array<{ id: number; storeName: string }>>([])
const current = reactive<OutboundOrder>({})
const evidenceImageUrls = ref<string[]>([])
const evidenceFileList = ref<Array<{ uid?: number; name?: string; url?: string; response?: { id?: number } }>>([])
const returnItems = ref<ReturnRow[]>([])

const pageParam = reactive({ pageNum: 1, pageSize: 10 })
const filter = reactive<{
  storeId?: number
  keyword: string
  outboundType: string
  status: string
  dateRange: string[]
}>({ storeId: undefined, keyword: '', outboundType: '', status: '', dateRange: [] })

const createForm = reactive<{
  storeId?: number
  outboundType: string
  orderId?: number
  remark: string
  items: ItemRow[]
}>({ storeId: undefined, outboundType: '', orderId: undefined, remark: '', items: [] })

const auditForm = reactive<{
  id?: number
  outboundNo: string
  storeName: string
  pass: boolean
  auditRemark: string
}>({ id: undefined, outboundNo: '', storeName: '', pass: true, auditRemark: '' })

/** 后端字典未建分类时用内置兜底渲染筛选项，否则下拉只剩「全部」 */
const dictOptions = (category: string) => computed(() => {
  const items = getDictItems(category)
  return items && items.length ? items : getBuiltinDictItems(category)
})

const outboundTypeOptions = dictOptions('wms_outbound_type')
const statusOptions = dictOptions('wms_outbound_status')
const creatableTypeOptions = computed(() =>
  outboundTypeOptions.value.filter((item) => CREATABLE_TYPES.includes(String(item.itemValue)))
)

const isPurchaseReturn = computed(() => createForm.outboundType === PURCHASE_RETURN_TYPE)

const orderItemsEmptyTip = computed(() => {
  if (!createForm.orderId) return '请先选择采购单'
  if (!createForm.storeId) return '请先选择出库门店'
  return '该采购单在此门店没有采购明细'
})

const buildParams = (): OutboundQuery => {
  const params: OutboundQuery = { ...pageParam }
  if (filter.storeId) params.storeId = filter.storeId
  if (filter.keyword) params.keyword = filter.keyword.trim()
  if (filter.outboundType) params.outboundType = filter.outboundType
  if (filter.status) params.status = filter.status
  if (filter.dateRange?.length === 2) {
    params.startTime = filter.dateRange[0]
    params.endTime = filter.dateRange[1]
  }
  return params
}

/** 请求序号：连续筛选/翻页时只采用最后一次请求的结果，避免旧响应覆盖新条件 */
let fetchSeq = 0

const fetchData = async () => {
  const seq = ++fetchSeq
  loading.value = true
  try {
    const res = await wmsApi.getOutboundList(buildParams()) as { records?: OutboundOrder[]; total?: number } | null
    if (seq !== fetchSeq) return
    tableData.value = res?.records || []
    total.value = res?.total || 0
  } catch {
    // 错误提示由 request 拦截器统一弹出，保留上一次列表让用户知道是加载失败而非无数据
  } finally {
    if (seq === fetchSeq) loading.value = false
  }
}

const fetchStoreList = async () => {
  try {
    // 后端 pageSize 上限 100，按页循环拉全量
    storeList.value = await fetchAllPages<{ id: number; storeName: string }>((pageNum, pageSize) =>
      storeApi.getList({ pageNum, pageSize }) as Promise<{ records?: { id: number; storeName: string }[]; total?: number }>)
  } catch {
    storeList.value = []
  }
}

const fetchProductOptions = async (params: { pageNum: number; pageSize: number; keyword: string }) => {
  // 不按状态过滤：停售商品同样可能还有库存需要报损
  const res = await productApi.getList({
    pageNum: params.pageNum,
    pageSize: params.pageSize,
    keyword: params.keyword
  }) as { records?: Array<Record<string, string | number>>; total?: number }
  const records = (res.records || []).map((item) => ({
    ...item,
    productLabel: `${item.productName}${item.specification ? ` / ${item.specification}` : ''}`
  }))
  return { records, total: res.total || 0 }
}

const fetchOrderOptions = async (params: { pageNum: number; pageSize: number; keyword: string }) => {
  const res = await purchaseOrderApi.getList({
    pageNum: params.pageNum,
    pageSize: params.pageSize,
    keyword: params.keyword
  }) as { records?: Array<Record<string, string | number>>; total?: number }
  const records = (res.records || []).map((item) => ({
    ...item,
    orderLabel: `${item.orderNo}${item.supplierName ? ` / ${item.supplierName}` : ''}`
  }))
  return { records, total: res.total || 0 }
}

const onProductChange = (row: ItemRow, option?: Record<string, unknown>) => {
  row.productName = (option?.productName as string) || ''
  row.unit = (option?.unit as string) || undefined
}

/** 退货明细只能来自所选采购单在本门店的采购行 */
const loadOrderItems = async () => {
  returnItems.value = []
  if (!createForm.orderId || !createForm.storeId) return
  try {
    const res = await purchaseOrderApi.getDetail(createForm.orderId) as { items?: Array<Record<string, unknown>> } | null
    returnItems.value = (res?.items || [])
      .filter((item) => Number(item.storeId) === Number(createForm.storeId))
      .map((item) => ({
        orderItemId: Number(item.id),
        productId: Number(item.productId),
        productName: (item.productName as string) || '',
        specification: item.specification as string,
        unit: item.unit as string,
        quantity: item.quantity as number,
        unitPrice: item.unitPrice as number,
        outboundQty: 0
      }))
  } catch {
    // 错误提示由 request 拦截器统一弹出
  }
}

/** 换门店后退货明细要按新门店重取，否则会拿着上一家门店的采购行提交 */
const onStoreChange = () => {
  if (isPurchaseReturn.value) loadOrderItems()
}

const resetItems = () => {
  createForm.orderId = undefined
  createForm.items = []
  returnItems.value = []
  evidenceFileList.value = []
}

const addItemRow = () => {
  createForm.items.push({ productId: undefined, productName: '', unit: undefined, outboundQty: undefined, unitPrice: undefined, remark: '' })
}

const openCreate = () => {
  Object.assign(createForm, { storeId: undefined, outboundType: '', orderId: undefined, remark: '', items: [] })
  returnItems.value = []
  evidenceFileList.value = []
  createVisible.value = true
}

const onEvidenceExceed = () => {
  ElMessage.warning('凭证图片最多 6 张')
}

/** 走后端上传接口换取文件 ID，picture-card 用返回地址做本图预览 */
const uploadEvidence = async (options: {
  file: File
  onSuccess: (res: unknown) => void
  onError: (err: Error) => void
}) => {
  try {
    const res = await fileApi.uploadFile(options.file) as { id: number; url?: string }
    options.onSuccess(res)
  } catch (e) {
    options.onError(e as Error)
  }
}

const handleCreate = async () => {
  if (!createForm.storeId) {
    ElMessage.warning('请选择出库门店')
    return
  }
  if (!createForm.outboundType) {
    ElMessage.warning('请选择出库类型')
    return
  }
  let items: Array<{ productId: number; orderItemId?: number; outboundQty: number; unitPrice?: number; remark?: string }>
  if (isPurchaseReturn.value) {
    if (!createForm.orderId) {
      ElMessage.warning('采购退货必须选择采购单')
      return
    }
    items = returnItems.value
      .filter((row) => Number(row.outboundQty) > 0)
      .map((row) => ({
        productId: row.productId,
        orderItemId: row.orderItemId,
        outboundQty: Number(row.outboundQty),
        remark: undefined
      }))
  } else {
    items = createForm.items
      .filter((row) => row.productId && Number(row.outboundQty) > 0)
      .map((row) => ({
        productId: Number(row.productId),
        outboundQty: Number(row.outboundQty),
        unitPrice: row.unitPrice != null && Number(row.unitPrice) > 0 ? Number(row.unitPrice) : undefined,
        remark: row.remark || undefined
      }))
    if (createForm.items.some((row) => !row.productId && Number(row.outboundQty) > 0)) {
      ElMessage.warning('存在未选择商品的出库行')
      return
    }
  }
  if (!items.length) {
    ElMessage.warning('请至少填写一行出库明细')
    return
  }

  const fileIds = evidenceFileList.value
    .map((file) => file.response?.id)
    .filter((id): id is number => Boolean(id))

  submitting.value = true
  try {
    await wmsApi.createOutbound({
      storeId: createForm.storeId,
      outboundType: createForm.outboundType,
      orderId: isPurchaseReturn.value ? createForm.orderId : undefined,
      evidenceImages: fileIds.length ? JSON.stringify(fileIds) : undefined,
      remark: createForm.remark || undefined,
      items
    })
    ElMessage.success('出库单已提交，等待审核')
    createVisible.value = false
    fetchData()
  } catch {
    // 错误提示由 request 拦截器统一弹出
  } finally {
    submitting.value = false
  }
}

const openAudit = (row: OutboundOrder) => {
  if (!row.id) return
  Object.assign(auditForm, {
    id: row.id,
    outboundNo: row.outboundNo || '',
    storeName: row.storeName || '',
    pass: true,
    auditRemark: ''
  })
  auditVisible.value = true
}

const handleAudit = async () => {
  if (!auditForm.id) return
  if (!auditForm.pass && !auditForm.auditRemark.trim()) {
    ElMessage.warning('驳回时必须填写审核意见')
    return
  }
  submitting.value = true
  try {
    await wmsApi.auditOutbound(auditForm.id, {
      pass: auditForm.pass,
      auditRemark: auditForm.auditRemark.trim() || undefined
    })
    ElMessage.success(auditForm.pass ? '已通过，库存已扣减' : '已驳回')
    auditVisible.value = false
    detailVisible.value = false
    fetchData()
  } catch {
    // 库存不足等错误由拦截器提示，单据保持在待审核
  } finally {
    submitting.value = false
  }
}

/** 调拨审核自动生成的凭证，库存随调拨单成对入账，不支持单据级作废 */
const canCancel = (row: OutboundOrder) =>
  row.status === '0' || (row.status === '1' && row.sourceType !== 'wms_transfer_order')

const handleCancel = async (row: OutboundOrder) => {
  if (!row.id) return
  const reversed = row.status === '1'
  try {
    await ElMessageBox.confirm(
      reversed
        ? `作废后将按出库明细把库存加回，出库单 ${row.outboundNo} 无法恢复，是否继续？`
        : `作废后出库单 ${row.outboundNo} 不再扣减库存，是否继续？`,
      '作废出库单',
      { confirmButtonText: '确认作废', cancelButtonText: '取消', type: 'warning' }
    )
  } catch {
    return
  }
  try {
    await wmsApi.cancelOutbound(row.id)
    ElMessage.success(reversed ? '出库单已作废，库存已冲回' : '出库单已作废')
    detailVisible.value = false
    fetchData()
  } catch {
    // 错误提示由 request 拦截器统一弹出
  }
}

/** 列表接口不返回明细，详情单独拉一次 */
const showDetail = async (row: OutboundOrder) => {
  if (!row.id) return
  try {
    const res = await wmsApi.getOutboundDetail(row.id) as OutboundOrder
    Object.assign(current, res)
    evidenceImageUrls.value = []
    await parseEvidenceImages(res.evidenceImages)
    detailVisible.value = true
  } catch {
    // 错误提示由 request 拦截器统一弹出
  }
}

/** 凭证字段存的是文件 ID 的 JSON 数组，逐个换取预览地址 */
const parseEvidenceImages = async (raw?: string) => {
  if (!raw) return
  let ids: unknown
  try {
    ids = JSON.parse(raw)
  } catch {
    return
  }
  if (!Array.isArray(ids)) return
  const urls = await Promise.all((ids as number[]).map(async (id) => {
    try {
      const res = await fileApi.getFilePreviewUrl(Number(id))
      return (res as unknown as string) || ''
    } catch {
      return ''
    }
  }))
  evidenceImageUrls.value = urls.filter((url) => url)
}

const handleSearch = () => {
  pageParam.pageNum = 1
  fetchData()
}

const handlePageChange = (page: number) => {
  pageParam.pageNum = page
  fetchData()
}

const handleSizeChange = (size: number) => {
  pageParam.pageSize = size
  pageParam.pageNum = 1
  fetchData()
}

const resetFilter = () => {
  Object.assign(filter, { storeId: undefined, keyword: '', outboundType: '', status: '', dateRange: [] })
  pageParam.pageNum = 1
  fetchData()
}

onMounted(() => {
  // 首页看板的「待审核出库单」卡片按 ?status= 下钻，落点要与卡片同一筛选
  const statusParam = route.query.status as string
  if (statusParam) filter.status = statusParam
  fetchData()
  fetchStoreList()
})
</script>

<style scoped lang="scss">
.table-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
}

.toolbar-left {
  display: flex;
  align-items: center;
}

.items-block {
  width: 100%;
}

.items-hint {
  margin-top: 8px;
  font-size: 12px;
  color: #8a94a6;
}

.form-tip {
  margin-left: 12px;
  font-size: 12px;
  color: #8a94a6;
}

.audit-tip {
  padding-left: 96px;
  font-size: 12px;
  color: #8a94a6;
}

.outbound-detail {
  margin-bottom: 16px;

  :deep(.el-descriptions__label) {
    width: 96px;
    font-weight: 600;
  }
}

.evidence-block {
  margin-bottom: 16px;
}

.evidence-title {
  margin-bottom: 8px;
  font-size: 13px;
  font-weight: 600;
  color: #344054;
}

.evidence-img {
  width: 84px;
  height: 84px;
  margin-right: 8px;
  border-radius: 6px;
}

.outbound-items {
  margin-top: 8px;
}
</style>
