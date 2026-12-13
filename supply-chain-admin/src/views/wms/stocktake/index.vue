<template>
  <div class="wms-stocktake-page">
    <PageHeader title="盘点单" description="门店现场清点实盘数量，审核通过后按差异自动写盘盈入库与盘亏出库流水，使账面数量与实物一致" />

    <ContentCard>
      <FilterBar>
        <el-select v-model="filter.storeId" placeholder="全部门店" clearable filterable style="width: 170px">
          <el-option v-for="item in storeList" :key="item.id" :label="item.storeName" :value="item.id" />
        </el-select>
        <el-input
          v-model="filter.keyword"
          placeholder="盘点单号"
          clearable
          style="width: 200px"
          @keyup.enter="handleSearch"
        />
        <el-select v-model="filter.stocktakeType" placeholder="盘点类型" clearable style="width: 140px">
          <el-option
            v-for="item in stocktakeTypeOptions"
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
          type="daterange"
          range-separator="至"
          start-placeholder="清点日期起"
          end-placeholder="清点日期止"
          style="max-width: 280px"
          format="YYYY-MM-DD"
          value-format="YYYY-MM-DD"
        />
        <template #extra>
          <el-button type="primary" :loading="loading" @click="handleSearch">查询</el-button>
          <el-button @click="resetFilter">重置</el-button>
        </template>
      </FilterBar>

      <div class="table-toolbar">
        <div class="toolbar-left">
          <el-button v-permission="'wmsStocktake:create'" type="primary" @click="openCreate">新建盘点单</el-button>
        </div>
      </div>

      <el-table :data="tableData" v-loading="loading" border stripe>
        <el-table-column type="index" label="序号" width="56" align="center" />
        <el-table-column prop="stocktakeNo" label="盘点单号" min-width="180" show-overflow-tooltip />
        <el-table-column prop="storeName" label="门店" min-width="130" show-overflow-tooltip />
        <el-table-column label="盘点类型" min-width="100" align="center">
          <template #default="{ row }">
            <el-tag size="small" effect="plain">{{ getDictLabel('wms_stocktake_type', row.stocktakeType) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="来源" min-width="120" align="center">
          <template #default="{ row }">{{ sourceLabel(row.sourceType) }}</template>
        </el-table-column>
        <el-table-column label="盘点项数" width="140" align="right">
          <template #default="{ row }">
            {{ row.totalItems ?? '-' }}
            <span v-if="row.missedItems > 0" class="text-muted">（未盘 {{ row.missedItems }}）</span>
          </template>
        </el-table-column>
        <el-table-column label="差异项数" width="96" align="right">
          <template #default="{ row }">{{ row.diffItems ?? 0 }}</template>
        </el-table-column>
        <el-table-column label="差异金额(元)" min-width="120" align="right">
          <template #default="{ row }">{{ formatMoney(row.diffAmount) }}</template>
        </el-table-column>
        <el-table-column label="状态" width="100" align="center">
          <template #default="{ row }">
            <el-tag :type="getStatusTagType(WMS_STOCKTAKE_STATUS_TAGS, row.status)" size="small">
              {{ getDictLabel('wms_stocktake_status', row.status) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="清点日期" min-width="110" align="center">
          <template #default="{ row }">{{ row.checkDate || '-' }}</template>
        </el-table-column>
        <el-table-column label="生效时间" min-width="150" align="center">
          <template #default="{ row }">{{ formatDateTimeMinute(row.effectiveTime) || '-' }}</template>
        </el-table-column>
        <el-table-column label="操作" width="150" fixed="right" align="center">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="showDetail(row)">详情</el-button>
            <el-button
              v-if="row.status === '0'"
              v-permission="'wmsStocktake:audit'"
              link
              type="success"
              size="small"
              @click="openAudit(row)"
            >审核</el-button>
            <el-button
              v-if="row.status === '0' || row.status === '4'"
              v-permission="'wmsStocktake:cancel'"
              link
              type="danger"
              size="small"
              @click="handleCancel(row)"
            >作废</el-button>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty :image-size="80" description="暂无盘点单" />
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

    <!-- 新建盘点单 -->
    <el-dialog v-model="createVisible" title="新建盘点单" width="900px" destroy-on-close>
      <el-form :model="createForm" label-width="96px">
        <el-form-item label="盘点门店" required>
          <el-select v-model="createForm.storeId" placeholder="请选择门店" filterable style="width: 260px">
            <el-option v-for="item in storeList" :key="item.id" :label="item.storeName" :value="item.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="盘点类型" required>
          <el-select v-model="createForm.stocktakeType" placeholder="请选择类型" style="width: 260px">
            <el-option
              v-for="item in creatableTypeOptions"
              :key="item.itemValue"
              :label="item.itemLabel"
              :value="item.itemValue"
            />
          </el-select>
          <span class="form-tip">{{ createForm.stocktakeType === FULL_TYPE ? '按门店仓在库批次自动生成明细，需到门店端逐批清点后提交' : '只登记现场清点的差异商品，提交即待审核' }}</span>
        </el-form-item>
        <el-form-item label="清点日期">
          <el-date-picker
            v-model="createForm.checkDate"
            type="date"
            placeholder="默认当天"
            style="width: 260px"
            format="YYYY-MM-DD"
            value-format="YYYY-MM-DD"
          />
        </el-form-item>

        <el-form-item v-if="createForm.stocktakeType === FULL_TYPE" label="全盘范围">
          <el-alert type="info" :closable="false" show-icon>
            <template #title>盘点明细由系统按门店仓当前在库批次自动生成，一个批次一行</template>
            <div class="text-muted">
              账面取该批次可用数量并标注在途占用；生成后需在门店端逐批录入实盘数量再提交，漏盘的批次按账面保留、不改账。
            </div>
          </el-alert>
        </el-form-item>

        <el-form-item v-else label="盘点明细" required>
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
              <el-table-column label="实盘数量" width="130" align="center">
                <template #default="{ row }">
                  <el-input-number v-model="row.actualQty" :min="0" :precision="2" :controls="false" size="small" style="width: 106px" />
                </template>
              </el-table-column>
              <el-table-column label="备注" min-width="150">
                <template #default="{ row }">
                  <el-input v-model="row.remark" size="small" maxlength="100" placeholder="选填，如破损、串货" />
                </template>
              </el-table-column>
              <el-table-column label="操作" width="60" align="center">
                <template #default="{ $index }">
                  <el-button link type="danger" size="small" @click="createForm.items.splice($index, 1)">移除</el-button>
                </template>
              </el-table-column>
            </el-table>
            <el-button size="small" @click="addItemRow">添加一行</el-button>
            <div class="items-hint">账面数量与差异由系统按门店仓当前库存计算，同一商品请勿重复录入</div>
          </div>
        </el-form-item>

        <el-form-item label="备注">
          <el-input v-model="createForm.remark" type="textarea" :rows="2" maxlength="200" show-word-limit placeholder="盘点事由，如周度抽盘、临期核查" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="createVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="handleCreate">提交</el-button>
      </template>
    </el-dialog>

    <!-- 审核 -->
    <el-dialog v-model="auditVisible" title="盘点审核" width="520px" destroy-on-close>
      <el-form :model="auditForm" label-width="96px">
        <el-form-item label="盘点单号">{{ auditForm.stocktakeNo }}</el-form-item>
        <el-form-item label="门店">{{ auditForm.storeName }}</el-form-item>
        <el-form-item label="差异">
          <span>{{ auditForm.diffText }}</span>
        </el-form-item>
        <el-form-item label="结果">
          <el-radio-group v-model="auditForm.pass">
            <el-radio :value="true">通过改账</el-radio>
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
      <div class="audit-tip">通过后以审核时点的实时库存重算差异并写盘盈/盘亏流水，任一行改账失败则整笔回滚</div>
      <template #footer>
        <el-button @click="auditVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="handleAudit">确认</el-button>
      </template>
    </el-dialog>

    <!-- 详情 -->
    <el-dialog v-model="detailVisible" title="盘点单详情" width="1000px" destroy-on-close>
      <el-descriptions :column="3" border class="stocktake-detail">
        <el-descriptions-item label="盘点单号">{{ current.stocktakeNo || '-' }}</el-descriptions-item>
        <el-descriptions-item label="门店">{{ current.storeName || '-' }}</el-descriptions-item>
        <el-descriptions-item label="状态">
          <el-tag :type="getStatusTagType(WMS_STOCKTAKE_STATUS_TAGS, current.status)" size="small">
            {{ getDictLabel('wms_stocktake_status', current.status || '') }}
          </el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="盘点类型">{{ getDictLabel('wms_stocktake_type', current.stocktakeType || '') }}</el-descriptions-item>
        <el-descriptions-item label="来源">{{ sourceLabel(current.sourceType) }}</el-descriptions-item>
        <el-descriptions-item label="清点日期">{{ current.checkDate || '-' }}</el-descriptions-item>
        <el-descriptions-item label="盘点项数">{{ current.totalItems ?? current.items?.length ?? '-' }}</el-descriptions-item>
        <el-descriptions-item v-if="current.stocktakeType === FULL_TYPE" label="未盘项数">
          {{ current.missedItems ?? 0 }}
        </el-descriptions-item>
        <el-descriptions-item label="差异项数">{{ current.diffItems ?? '-' }}</el-descriptions-item>
        <el-descriptions-item label="差异净额">{{ formatMoney(current.diffAmount) }}</el-descriptions-item>
        <el-descriptions-item label="盘盈金额">{{ formatMoney(current.profitAmount) }}</el-descriptions-item>
        <el-descriptions-item label="盘亏金额">{{ formatMoney(current.lossAmount) }}</el-descriptions-item>
        <el-descriptions-item label="生效时间">{{ formatDateTimeMinute(current.effectiveTime) || '-' }}</el-descriptions-item>
        <el-descriptions-item label="登记时间">{{ formatDateTimeMinute(current.createTime) || '-' }}</el-descriptions-item>
        <el-descriptions-item label="登记人">{{ current.operatorName || '-' }}</el-descriptions-item>
        <el-descriptions-item label="审核人">{{ current.auditName || '-' }}</el-descriptions-item>
        <el-descriptions-item label="审核时间">{{ formatDateTimeMinute(current.auditTime) || '-' }}</el-descriptions-item>
        <el-descriptions-item label="审核意见" :span="2">{{ current.auditRemark || '-' }}</el-descriptions-item>
        <el-descriptions-item label="备注" :span="3">{{ current.remark || '-' }}</el-descriptions-item>
      </el-descriptions>

      <el-alert
        v-if="current.status === '4'"
        type="info"
        :closable="false"
        show-icon
        class="stocktake-counting-tip"
      >门店正在清点，实盘数量在门店端录入并提交后才会进入待审核；盘点中不审核、不改账，可作废。</el-alert>

      <el-table :data="current.items || []" border stripe size="small" class="stocktake-items">
        <el-table-column type="index" label="序号" width="56" align="center" />
        <el-table-column prop="productCode" label="商品编码" min-width="110" show-overflow-tooltip />
        <el-table-column prop="productName" label="商品名称" min-width="150" show-overflow-tooltip />
        <el-table-column prop="specification" label="规格" min-width="100" show-overflow-tooltip />
        <el-table-column label="单位" width="70" align="center">
          <template #default="{ row }">{{ getDictLabel('product_unit', row.unit) }}</template>
        </el-table-column>
        <el-table-column label="批次 / 有效期" min-width="170" show-overflow-tooltip>
          <template #default="{ row }">
            <template v-if="row.batchNo != null || row.expiryDate">
              {{ row.batchNo || (row.batchNo === '' ? '未分批' : '-') }}<span v-if="row.expiryDate"> · 效期至 {{ row.expiryDate }}</span>
            </template>
            <span v-else>-</span>
          </template>
        </el-table-column>
        <el-table-column label="账面数量" width="100" align="right">
          <template #default="{ row }">{{ formatQty(row.bookQty) }}</template>
        </el-table-column>
        <el-table-column label="在途占用" width="100" align="right">
          <template #default="{ row }">{{ row.lockedQty ? formatQty(row.lockedQty) : '-' }}</template>
        </el-table-column>
        <el-table-column label="实盘数量" width="100" align="right">
          <template #default="{ row }">
            <span v-if="row.actualQty == null" class="text-muted">未盘</span>
            <span v-else>{{ formatQty(row.actualQty) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="差异数量" width="100" align="right">
          <template #default="{ row }">
            <span v-if="row.actualQty == null" class="text-muted">-</span>
            <span v-else :class="diffClass(row.diffQty)">{{ signedQty(row.diffQty) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="单价(元)" width="96" align="right">
          <template #default="{ row }">{{ formatUnitPrice(row.unitPrice) }}</template>
        </el-table-column>
        <el-table-column label="差异金额(元)" width="120" align="right">
          <template #default="{ row }">
            <span v-if="row.actualQty == null" class="text-muted">-</span>
            <span v-else :class="diffClass(row.diffAmount)">{{ signedMoney(row.diffAmount) }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="remark" label="备注" min-width="140" show-overflow-tooltip />
        <template #empty>
          <el-empty :image-size="60" description="暂无盘点明细" />
        </template>
      </el-table>

      <template #footer>
        <el-button v-if="current.status === '0'" v-permission="'wmsStocktake:audit'" type="success" @click="openAudit(current)">审核</el-button>
        <el-button
          v-if="current.status === '0' || current.status === '4'"
          v-permission="'wmsStocktake:cancel'"
          type="danger"
          plain
          @click="handleCancel(current)"
        >作废</el-button>
        <el-button @click="detailVisible = false">关闭</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
/**
 * 盘点单页：审核门店提交的盘点单，并代登记抽盘差异。
 * 全盘只创建单据、由系统按在库商品生成明细，实盘数量在门店端录入后提交；
 * 审核通过与差异改账同事务，账面数量由后端按审核时点实时库存重算。
 * 数据来源：wmsApi.getStocktakeList / getStocktakeDetail / createStocktake / auditStocktake / cancelStocktake。
 */
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { productApi, storeApi, wmsApi } from '@/api'
import PageHeader from '@/components/PageHeader.vue'
import ContentCard from '@/components/ContentCard.vue'
import FilterBar from '@/components/FilterBar.vue'
import RemoteSelect from '@/components/RemoteSelect.vue'
import { fetchAllPages } from '@/utils/fetchAll'
import { formatDateTimeMinute } from '@/utils/date'
import { formatMoney, formatQty, formatUnitPrice } from '@/utils/format'
import { useDict } from '@/utils/dict'
import { WMS_STOCKTAKE_STATUS_TAGS, getStatusTagType } from '@/utils/status'

interface StocktakeItem {
  id?: number
  productId?: number
  productCode?: string
  productName?: string
  specification?: string
  unit?: string
  batchNo?: string | null
  expiryDate?: string | null
  bookQty?: number
  lockedQty?: number
  actualQty?: number | null
  diffQty?: number
  unitPrice?: number
  diffAmount?: number
  remark?: string
}

interface StocktakeOrder {
  id?: number
  stocktakeNo?: string
  warehouseId?: number
  storeId?: number
  storeName?: string
  stocktakeType?: string
  sourceType?: string
  totalItems?: number
  missedItems?: number
  diffItems?: number
  profitAmount?: number
  lossAmount?: number
  diffAmount?: number
  checkDate?: string
  effectiveTime?: string
  createTime?: string
  status?: string
  operatorName?: string
  auditName?: string
  auditTime?: string
  auditRemark?: string
  remark?: string
  items?: StocktakeItem[]
}

/** 盘点明细行：只录入实盘数量，账面数量与单价由后端取值 */
interface ItemRow {
  productId?: number
  productName: string
  unit?: string
  actualQty?: number
  remark: string
}

interface StocktakeQuery {
  pageNum: number
  pageSize: number
  storeId?: number
  keyword?: string
  stocktakeType?: string
  status?: string
  startTime?: string
  endTime?: string
}

/** 全盘(0) 只生成明细，实盘数量在门店端录入；抽盘(1) 在本页登记差异即待审核 */
const FULL_TYPE = '0'
const SAMPLE_TYPE = '1'
const CREATABLE_TYPES = [FULL_TYPE, SAMPLE_TYPE]

const route = useRoute()
const { getDictLabel, getDictItems, getBuiltinDictItems } = useDict()

const loading = ref(false)
const submitting = ref(false)
const detailVisible = ref(false)
const createVisible = ref(false)
const auditVisible = ref(false)
const total = ref(0)
const tableData = ref<StocktakeOrder[]>([])
const storeList = ref<Array<{ id: number; storeName: string }>>([])
const current = reactive<StocktakeOrder>({})

const pageParam = reactive({ pageNum: 1, pageSize: 10 })
const filter = reactive<{
  storeId?: number
  keyword: string
  stocktakeType: string
  status: string
  dateRange: string[]
}>({ storeId: undefined, keyword: '', stocktakeType: '', status: '', dateRange: [] })

const createForm = reactive<{
  storeId?: number
  stocktakeType: string
  checkDate: string
  remark: string
  items: ItemRow[]
}>({ storeId: undefined, stocktakeType: SAMPLE_TYPE, checkDate: '', remark: '', items: [] })

const auditForm = reactive<{
  id?: number
  stocktakeNo: string
  storeName: string
  diffText: string
  pass: boolean
  auditRemark: string
}>({ id: undefined, stocktakeNo: '', storeName: '', diffText: '', pass: true, auditRemark: '' })

/** 后端字典未建分类时用内置兜底渲染筛选项，否则下拉只剩「全部」 */
const dictOptions = (category: string) => computed(() => {
  const items = getDictItems(category)
  return items && items.length ? items : getBuiltinDictItems(category)
})

const stocktakeTypeOptions = dictOptions('wms_stocktake_type')
const statusOptions = dictOptions('wms_stocktake_status')
const creatableTypeOptions = computed(() =>
  stocktakeTypeOptions.value.filter((item) => CREATABLE_TYPES.includes(String(item.itemValue)))
)

const sourceLabel = (sourceType?: string) => {
  if (sourceType === 'store_submit') return '门店申请'
  if (sourceType === 'manual') return '总部代登记'
  return '-'
}

/** 差异带符号展示，0 差异保持中性色 */
const diffClass = (value?: number) => {
  const num = Number(value ?? 0)
  if (num > 0) return 'diff-profit'
  return num < 0 ? 'diff-loss' : ''
}

const signedQty = (value?: number) => {
  const num = Number(value ?? 0)
  return num > 0 ? `+${formatQty(num)}` : formatQty(num)
}

const signedMoney = (value?: number) => {
  const num = Number(value ?? 0)
  return num > 0 ? `+${formatMoney(num)}` : formatMoney(num)
}

const buildParams = (): StocktakeQuery => {
  const params: StocktakeQuery = { ...pageParam }
  if (filter.storeId) params.storeId = filter.storeId
  if (filter.keyword) params.keyword = filter.keyword.trim()
  if (filter.stocktakeType) params.stocktakeType = filter.stocktakeType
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
    const res = await wmsApi.getStocktakeList(buildParams()) as { records?: StocktakeOrder[]; total?: number } | null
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
  // 不按状态过滤：停售商品同样可能还在架上需要清点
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

const onProductChange = (row: ItemRow, option?: Record<string, unknown>) => {
  row.productName = (option?.productName as string) || ''
  row.unit = (option?.unit as string) || undefined
}

const addItemRow = () => {
  createForm.items.push({ productId: undefined, productName: '', unit: undefined, actualQty: undefined, remark: '' })
}

const today = () => {
  const now = new Date()
  const month = String(now.getMonth() + 1).padStart(2, '0')
  const day = String(now.getDate()).padStart(2, '0')
  return `${now.getFullYear()}-${month}-${day}`
}

const openCreate = () => {
  Object.assign(createForm, { storeId: undefined, stocktakeType: SAMPLE_TYPE, checkDate: today(), remark: '', items: [] })
  addItemRow()
  createVisible.value = true
}

const handleCreate = async () => {
  if (!createForm.storeId) {
    ElMessage.warning('请选择盘点门店')
    return
  }
  if (!createForm.stocktakeType) {
    ElMessage.warning('请选择盘点类型')
    return
  }
  if (createForm.stocktakeType === FULL_TYPE) {
    submitting.value = true
    try {
      await wmsApi.createStocktake({
        storeId: createForm.storeId,
        stocktakeType: FULL_TYPE,
        checkDate: createForm.checkDate || undefined,
        remark: createForm.remark || undefined
      })
      ElMessage.success('全盘单已创建，请在门店端逐项清点后提交')
      createVisible.value = false
      fetchData()
    } catch {
      // 错误提示由 request 拦截器统一弹出
    } finally {
      submitting.value = false
    }
    return
  }
  const rows = createForm.items.filter((row) => row.productId)
  if (createForm.items.some((row) => !row.productId && row.actualQty != null)) {
    ElMessage.warning('存在未选择商品的盘点行')
    return
  }
  if (!rows.length) {
    ElMessage.warning('请至少填写一行盘点明细')
    return
  }
  const productIds = rows.map((row) => Number(row.productId))
  if (new Set(productIds).size !== productIds.length) {
    ElMessage.warning('同一商品不能重复盘点，请合并实盘数量')
    return
  }
  // 实盘 0 是有效清点结果（整品缺货），空值不能默认成 0，否则整品被盘亏
  const missing = rows.find((row) => row.actualQty === undefined || row.actualQty === null)
  if (missing) {
    ElMessage.warning(`请填写「${missing.productName || '该商品'}」的实盘数量，清点为无货请填 0`)
    return
  }
  if (rows.some((row) => !(Number(row.actualQty) >= 0))) {
    ElMessage.warning('实盘数量不能为负数')
    return
  }

  submitting.value = true
  try {
    await wmsApi.createStocktake({
      storeId: createForm.storeId,
      stocktakeType: createForm.stocktakeType,
      checkDate: createForm.checkDate || undefined,
      remark: createForm.remark || undefined,
      items: rows.map((row) => ({
        productId: Number(row.productId),
        actualQty: Number(row.actualQty),
        remark: row.remark || undefined
      }))
    })
    ElMessage.success('盘点单已提交，等待审核')
    createVisible.value = false
    fetchData()
  } catch {
    // 错误提示由 request 拦截器统一弹出
  } finally {
    submitting.value = false
  }
}

const openAudit = (row: StocktakeOrder) => {
  if (!row.id) return
  Object.assign(auditForm, {
    id: row.id,
    stocktakeNo: row.stocktakeNo || '',
    storeName: row.storeName || '',
    diffText: `${row.diffItems ?? 0} 项有差异，净额 ${formatMoney(row.diffAmount)}`,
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
    await wmsApi.auditStocktake(auditForm.id, {
      pass: auditForm.pass,
      auditRemark: auditForm.auditRemark.trim() || undefined
    })
    ElMessage.success(auditForm.pass ? '已通过，账面数量已按差异更新' : '已驳回')
    auditVisible.value = false
    detailVisible.value = false
    fetchData()
  } catch {
    // 单据状态已被其他审核改动等错误由拦截器提示，单据留在待审核
  } finally {
    submitting.value = false
  }
}

const handleCancel = async (row: StocktakeOrder) => {
  if (!row.id) return
  try {
    await ElMessageBox.confirm(
      `作废后盘点单 ${row.stocktakeNo} 不会改账，已生效单据请重新盘点冲回，是否继续？`,
      '作废盘点单',
      { confirmButtonText: '确认作废', cancelButtonText: '取消', type: 'warning' }
    )
  } catch {
    return
  }
  try {
    await wmsApi.cancelStocktake(row.id)
    ElMessage.success('盘点单已作废')
    detailVisible.value = false
    fetchData()
  } catch {
    // 错误提示由 request 拦截器统一弹出
  }
}

/** 列表接口不返回明细，详情单独拉一次 */
const showDetail = async (row: StocktakeOrder) => {
  if (!row.id) return
  try {
    const res = await wmsApi.getStocktakeDetail(row.id) as StocktakeOrder
    Object.assign(current, res)
    detailVisible.value = true
  } catch {
    // 错误提示由 request 拦截器统一弹出
  }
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
  Object.assign(filter, { storeId: undefined, keyword: '', stocktakeType: '', status: '', dateRange: [] })
  pageParam.pageNum = 1
  fetchData()
}

onMounted(() => {
  // 看板卡片的「待审核盘点单」落在 ?status=，不带这个回填就成两口径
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

.stocktake-detail {
  margin-bottom: 16px;

  :deep(.el-descriptions__label) {
    width: 96px;
    font-weight: 600;
  }
}

.stocktake-items {
  margin-top: 8px;
}

.stocktake-counting-tip {
  margin-bottom: 12px;
}

.text-muted {
  color: #8a94a6;
}

.diff-profit {
  font-weight: 600;
  color: #12b76a;
}

.diff-loss {
  font-weight: 600;
  color: #f04438;
}
</style>
