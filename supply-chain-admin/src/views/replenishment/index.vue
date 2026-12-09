<template>
  <div class="replenishment-page">
    <PageHeader
      title="补货建议"
      description="按门店销量、在途与安全库存计算建议补货量；采纳在门店端建要货单，这里只做查看、忽略与策略维护"
    ></PageHeader>

    <ContentCard>
      <FilterBar>
        <el-select v-model="filter.storeId" placeholder="全部门店" clearable filterable style="width: 170px">
          <el-option v-for="item in storeOptions" :key="item.id" :label="item.storeName" :value="item.id" />
        </el-select>
        <el-select v-model="filter.status" placeholder="全部状态" clearable style="width: 130px">
          <el-option v-for="item in STATUS_OPTIONS" :key="item.value" :label="item.label" :value="item.value" />
        </el-select>
        <el-date-picker
          v-model="filter.dateRange"
          type="daterange"
          range-separator="至"
          start-placeholder="基准日从"
          end-placeholder="基准日到"
          format="YYYY-MM-DD"
          value-format="YYYY-MM-DD"
          style="max-width: 260px"
        />
        <el-input
          v-model="filter.keyword"
          placeholder="商品编码 / 商品名称 / 门店名称"
          clearable
          style="width: 240px"
          @keyup.enter="handleSearch"
        />
        <template #extra>
          <el-button type="primary" :loading="loading" @click="handleSearch">查询</el-button>
          <el-button @click="resetFilter">重置</el-button>
        </template>
      </FilterBar>
      <div class="table-toolbar">
        <div class="toolbar-left">
          <el-button :icon="Refresh" :loading="loading" @click="fetchList">刷新</el-button>
          <el-button :loading="exporting" @click="handleExport">导出</el-button>
          <el-button v-permission="'replenishment:policy'" @click="openPolicyDialog">策略维护</el-button>
          <el-button
            v-permission="'replenishment:generate'"
            type="primary"
            :loading="generating"
            @click="handleGenerate"
          >生成建议</el-button>
        </div>
      </div>
      <el-table :data="tableData" v-loading="loading" border stripe>
        <el-table-column type="index" label="序号" width="60" align="center" />
        <el-table-column prop="asOfDate" label="基准日" width="110" align="center" />
        <el-table-column prop="storeName" label="门店" min-width="130" show-overflow-tooltip />
        <el-table-column label="商品" min-width="200">
          <template #default="{ row }">
            <div class="cell-main">{{ row.productName || '—' }}</div>
            <div class="cell-sub">{{ productSub(row) }}</div>
          </template>
        </el-table-column>
        <el-table-column label="建议补货量" width="110" align="right">
          <template #default="{ row }">{{ suggestedText(row) }}</template>
        </el-table-column>
        <el-table-column label="日均需求" width="100" align="right">
          <template #default="{ row }">{{ formatQty(row.avgDailyQty) }}</template>
        </el-table-column>
        <el-table-column label="可用库存" width="100" align="right">
          <template #default="{ row }">{{ formatQty(row.availableQty) }}</template>
        </el-table-column>
        <el-table-column label="待到货" width="90" align="right">
          <template #default="{ row }">{{ formatQty(row.pendingRecvQty) }}</template>
        </el-table-column>
        <el-table-column label="安全库存" width="100" align="right">
          <template #default="{ row }">{{ formatQty(row.safetyQty) }}</template>
        </el-table-column>
        <el-table-column label="状态" min-width="150">
          <template #default="{ row }">
            <el-tag :type="statusTagType(row.status)" size="small">{{ statusLabel(row.status) }}</el-tag>
            <div v-if="row.statusHint" class="cell-sub">{{ row.statusHint }}</div>
            <div v-if="row.status === 3 && row.ignoredUntil" class="cell-sub">
              忽略至 {{ row.ignoredUntil }}
            </div>
            <div v-else-if="row.status === 2 && row.requestNo" class="cell-sub">
              <el-link type="primary" :underline="false" @click="goRequest(row)">{{ row.requestNo }}</el-link>
              <span v-if="row.requestStatus"> · {{ getDictLabel('audit_status', row.requestStatus) }}</span>
              <span v-if="isInvalidRequest(row)" class="invalid-mark">已失效</span>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="AI 依据" min-width="220" show-overflow-tooltip>
          <template #default="{ row }">
            <span v-if="row.reason">{{ row.reason }}</span>
            <span v-else class="text-muted">—</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="110" fixed="right" align="center">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="showDetail(row)">详情</el-button>
            <el-button
              v-if="row.status === 1"
              v-permission="'replenishment:ignore'"
              link
              type="warning"
              size="small"
              @click="handleIgnore(row)"
            >忽略</el-button>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty :image-size="80" description="暂无补货建议，可点击右上角「生成建议」" />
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

    <BaseDialog v-model="detailVisible" title="补货建议详情" width="760px" :show-confirm="false">
      <template v-if="current">
        <el-descriptions :column="2" border>
          <el-descriptions-item label="基准日">{{ current.asOfDate || '—' }}</el-descriptions-item>
          <el-descriptions-item label="门店">{{ current.storeName || '—' }}</el-descriptions-item>
          <el-descriptions-item label="商品">{{ current.productName || '—' }}</el-descriptions-item>
          <el-descriptions-item label="规格">{{ current.specification || '—' }}</el-descriptions-item>
          <el-descriptions-item label="状态">
            <el-tag :type="statusTagType(current.status)" size="small">{{ statusLabel(current.status) }}</el-tag>
            <span v-if="current.status === 3 && current.ignoredUntil" class="cell-sub">
              忽略至 {{ current.ignoredUntil }}
            </span>
            <div v-if="current.statusHint" class="cell-sub">{{ current.statusHint }}</div>
          </el-descriptions-item>
          <el-descriptions-item label="关联要货单">
            <template v-if="current.requestNo">
              <el-link type="primary" :underline="false" @click="goRequest(current)">{{ current.requestNo }}</el-link>
              <span v-if="current.requestStatus"> · {{ getDictLabel('audit_status', current.requestStatus) }}</span>
              <span v-if="isInvalidRequest(current)" class="invalid-mark">已失效</span>
            </template>
            <span v-else class="text-muted">未采纳</span>
          </el-descriptions-item>
          <el-descriptions-item label="建议补货量">{{ suggestedText(current) }}</el-descriptions-item>
          <el-descriptions-item label="日均需求">{{ formatQty(current.avgDailyQty) }}</el-descriptions-item>
          <el-descriptions-item label="需求波动">{{ formatQty(current.dailyStddev) }}</el-descriptions-item>
          <el-descriptions-item label="供货周期">
            {{ current.leadDays == null ? '—' : `${current.leadDays} 天` }}
          </el-descriptions-item>
          <el-descriptions-item label="可用库存">{{ formatQty(current.availableQty) }}</el-descriptions-item>
          <el-descriptions-item label="待到货">{{ formatQty(current.pendingRecvQty) }}</el-descriptions-item>
          <el-descriptions-item label="近期待收">{{ formatQty(current.receivedQty) }}</el-descriptions-item>
          <el-descriptions-item label="近期报损">{{ formatQty(current.damagedQty) }}</el-descriptions-item>
          <el-descriptions-item label="安全库存">{{ formatQty(current.safetyQty) }}</el-descriptions-item>
          <el-descriptions-item label="忽略时间">{{ formatDateTimeMinute(current.ignoreTime) || '—' }}</el-descriptions-item>
        </el-descriptions>
        <div class="reason-block">
          <div class="reason-title">AI 依据</div>
          <p class="reason-text">
            {{ current.reason || '本次未附带说明（AI 关闭或调用失败时仍按规则计算，数量不受影响）' }}
          </p>
        </div>
      </template>
    </BaseDialog>

    <BaseDialog
      v-model="policyVisible"
      :title="policyFormVisible ? (policyForm.id ? '编辑补货策略' : '新增补货策略') : '补货策略'"
      width="920px"
      :show-confirm="false"
    >
      <template v-if="!policyFormVisible">
        <div class="policy-toolbar">
          <span class="text-muted">范围命中优先级：商品 &gt; 分类 &gt; 门店 &gt; 全局；同一范围只允许一条策略</span>
          <el-button v-permission="'replenishment:policy'" type="primary" size="small" @click="openPolicyForm()">
            新增策略
          </el-button>
        </div>
        <el-table :data="policies" v-loading="policyLoading" border size="small">
          <el-table-column label="生效范围" min-width="200">
            <template #default="{ row }">
              <el-tag size="small" effect="plain">{{ SCOPE_LABELS[row.scopeType] || '—' }}</el-tag>
              <span class="scope-name">{{ row.scopeName }}</span>
            </template>
          </el-table-column>
          <el-table-column label="参数" min-width="300">
            <template #default="{ row }">
              回看 {{ row.lookbackDays }} 天，覆盖 {{ row.reviewDays }} 天，服务水平 {{ row.serviceLevel }}%，冷却 {{ row.ignoreCooldownDays }} 天
              <span v-if="row.minOrderQty !== null && row.minOrderQty !== undefined">
                ，起订 {{ formatQty(row.minOrderQty) }}
              </span>
            </template>
          </el-table-column>
          <el-table-column label="状态" width="90" align="center">
            <template #default="{ row }">
              <el-tag :type="row.enabled === 1 ? 'success' : 'info'" size="small">
                {{ row.enabled === 1 ? '启用' : '停用' }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="备注" min-width="140" show-overflow-tooltip>
            <template #default="{ row }">
              <span v-if="row.remark">{{ row.remark }}</span>
              <span v-else class="text-muted">—</span>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="80" align="center">
            <template #default="{ row }">
              <el-button
                v-permission="'replenishment:policy'"
                link
                type="primary"
                size="small"
                @click="openPolicyForm(row)"
              >编辑</el-button>
            </template>
          </el-table-column>
          <template #empty>
            <el-empty :image-size="80" description="暂无策略，将按全局默认参数计算" />
          </template>
        </el-table>
      </template>

      <el-form v-else :model="policyForm" label-width="120px" class="policy-form">
        <el-form-item label="生效范围" required>
          <el-radio-group v-model="policyForm.scopeType" @change="handleScopeTypeChange">
            <el-radio-button :value="0">全局</el-radio-button>
            <el-radio-button :value="1">门店</el-radio-button>
            <el-radio-button :value="2">分类</el-radio-button>
            <el-radio-button :value="3">商品</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item v-if="policyForm.scopeType === 1" label="门店" required>
          <el-select v-model="policyForm.scopeId" placeholder="请选择门店" filterable style="width: 320px">
            <el-option v-for="item in storeOptions" :key="item.id" :label="item.storeName" :value="item.id" />
          </el-select>
        </el-form-item>
        <el-form-item v-else-if="policyForm.scopeType === 2" label="商品分类" required>
          <el-select v-model="policyForm.scopeId" placeholder="请选择分类" filterable style="width: 320px">
            <el-option v-for="item in categoryOptions" :key="item.id" :label="item.label" :value="item.id" />
          </el-select>
        </el-form-item>
        <el-form-item v-else-if="policyForm.scopeType === 3" label="商品" required>
          <RemoteSelect
            v-model="policyForm.scopeId"
            :fetch-data="fetchProductOptions"
            label-key="productLabel"
            value-key="id"
            :initial-label="policyProductLabel"
            placeholder="搜索商品名称或编码"
            width="320px"
          />
        </el-form-item>
        <el-form-item label="回看天数" required>
          <el-input-number v-model="policyForm.lookbackDays" :min="1" :max="365" :step="1" controls-position="right" />
          <span class="form-tip">统计历史销量的天数</span>
        </el-form-item>
        <el-form-item label="覆盖天数" required>
          <el-input-number v-model="policyForm.reviewDays" :min="0" :max="365" :step="1" controls-position="right" />
          <span class="form-tip">建议量覆盖的销售天数，含供货周期</span>
        </el-form-item>
        <el-form-item label="服务水平" required>
          <el-select v-model="policyForm.serviceLevel" style="width: 160px">
            <el-option v-for="item in SERVICE_LEVEL_OPTIONS" :key="item.value" :label="item.label" :value="item.value" />
          </el-select>
          <span class="form-tip">越高越不易缺货，库存与积压也越大</span>
        </el-form-item>
        <el-form-item label="起订量">
          <el-input-number v-model="policyForm.minOrderQty" :min="0" :step="1" :precision="2" controls-position="right" />
          <span class="form-tip">留空表示不设下限</span>
        </el-form-item>
        <el-form-item label="忽略冷却（天）" required>
          <el-input-number v-model="policyForm.ignoreCooldownDays" :min="1" :max="365" :step="1" controls-position="right" />
          <span class="form-tip">忽略建议后多久内不再生成</span>
        </el-form-item>
        <el-form-item label="启用">
          <el-switch :model-value="policyForm.enabled === 1" @update:model-value="(val: boolean) => (policyForm.enabled = val ? 1 : 0)" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="policyForm.remark" type="textarea" :rows="2" maxlength="200" show-word-limit />
        </el-form-item>
      </el-form>

      <template #footer>
        <div class="dialog-footer">
          <template v-if="policyFormVisible">
            <el-button @click="policyFormVisible = false">返回列表</el-button>
            <el-button type="primary" :loading="policySaving" @click="handleSavePolicy">保存</el-button>
          </template>
          <el-button v-else @click="policyVisible = false">关闭</el-button>
        </div>
      </template>
    </BaseDialog>
  </div>
</template>

<script setup lang="ts">
import { reactive, ref, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Refresh } from '@element-plus/icons-vue'
import PageHeader from '@/components/PageHeader.vue'
import ContentCard from '@/components/ContentCard.vue'
import FilterBar from '@/components/FilterBar.vue'
import BaseDialog from '@/components/BaseDialog.vue'
import RemoteSelect from '@/components/RemoteSelect.vue'
import { replenishmentApi, productApi, storeApi } from '@/api'
import type { PageResult, ReplenishmentPolicy, ReplenishmentQuery, ReplenishmentSuggestion } from '@/types'
import { formatQty } from '@/utils/format'
import { formatDateTimeMinute } from '@/utils/date'
import { useDict } from '@/utils/dict'
import { fetchAllPages } from '@/utils/fetchAll'
import { getStatusTagType, REPLENISHMENT_STATUS_TAGS } from '@/utils/status'

const { getDictLabel } = useDict()
const router = useRouter()
const route = useRoute()

const STATUS_OPTIONS = [
  { value: 0, label: '数据不足' },
  { value: 1, label: '待处理' },
  { value: 2, label: '已采纳' },
  { value: 3, label: '已忽略' }
] as const

const SCOPE_LABELS: Record<number, string> = { 0: '全局', 1: '门店', 2: '分类', 3: '商品' }

/** 安全库存只实现了这两档的 Z 系数（1.28 / 1.65），填其他百分比不会改变算量 */
const SERVICE_LEVEL_OPTIONS = [
  { value: 90, label: '90%' },
  { value: 95, label: '95%' }
]

/** 要货单已驳回或已撤回时，采纳行不再代表既成事实 */
const INVALID_REQUEST_STATUS = ['2', '3']

const loading = ref(false)
const exporting = ref(false)
const generating = ref(false)
const tableData = ref<ReplenishmentSuggestion[]>([])
const total = ref(0)
const pageParam = reactive({ pageNum: 1, pageSize: 10 })
const filter = reactive<{
  storeId?: number
  status?: number
  dateRange: string[]
  keyword: string
}>({ storeId: undefined, status: undefined, dateRange: [], keyword: '' })

const storeOptions = ref<Array<{ id: number; storeName: string }>>([])
const categoryOptions = ref<Array<{ id: number; label: string }>>([])

const detailVisible = ref(false)
const current = ref<ReplenishmentSuggestion | null>(null)

const policyVisible = ref(false)
const policyFormVisible = ref(false)
const policyLoading = ref(false)
const policySaving = ref(false)
const policies = ref<ReplenishmentPolicy[]>([])
const policyProductLabel = ref('')
const policyForm = reactive<ReplenishmentPolicy>({
  id: undefined,
  scopeType: 0,
  scopeId: 0,
  lookbackDays: 28,
  reviewDays: 7,
  serviceLevel: 90,
  minOrderQty: null,
  ignoreCooldownDays: 7,
  enabled: 1,
  remark: ''
})

const statusLabel = (status: number) => STATUS_OPTIONS.find((item) => item.value === status)?.label || '—'
const statusTagType = (status: number) => getStatusTagType(REPLENISHMENT_STATUS_TAGS, status)

const productSub = (row: ReplenishmentSuggestion) => {
  const parts = [row.productCode, row.specification].filter(Boolean)
  return parts.length ? parts.join(' / ') : '—'
}

/** 数据不足没有建议量，单位接在占位符后会拼成「-箱」 */
const suggestedText = (row: ReplenishmentSuggestion) => {
  if (row.suggestedQty == null) return formatQty(row.suggestedQty)
  const label = getDictLabel('product_unit', row.unit || '')
  return `${formatQty(row.suggestedQty)}${label === '-' ? '' : label}`
}

const isInvalidRequest = (row: ReplenishmentSuggestion) =>
  !!row.requestStatus && INVALID_REQUEST_STATUS.includes(row.requestStatus)

const buildQuery = (): ReplenishmentQuery => {
  const query: ReplenishmentQuery = {}
  if (filter.storeId !== undefined) query.storeId = filter.storeId
  if (filter.status !== undefined) query.status = filter.status
  if (filter.dateRange?.length === 2) {
    query.startDate = filter.dateRange[0]
    query.endDate = filter.dateRange[1]
  }
  const keyword = filter.keyword.trim()
  if (keyword) query.keyword = keyword
  return query
}

const fetchList = async () => {
  loading.value = true
  try {
    const res = await replenishmentApi.getList({ ...buildQuery(), ...pageParam })
    tableData.value = res.records || []
    total.value = res.total || 0
  } catch {
    tableData.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

const fetchStoreOptions = async () => {
  try {
    storeOptions.value = await fetchAllPages(async (pageNum, pageSize) => {
      return await storeApi.getList({ pageNum, pageSize }) as PageResult<{ id: number; storeName: string }>
    })
  } catch {
    storeOptions.value = []
  }
}

const fetchCategoryOptions = async () => {
  if (categoryOptions.value.length) return
  try {
    const tree = await productApi.getCategoryTree() as Array<CategoryNode>
    categoryOptions.value = flattenCategoryTree(tree || [])
  } catch {
    categoryOptions.value = []
  }
}

interface CategoryNode {
  id: number
  label: string
  children?: CategoryNode[]
}

function flattenCategoryTree(nodes: CategoryNode[], prefix = ''): Array<{ id: number; label: string }> {
  const result: Array<{ id: number; label: string }> = []
  for (const node of nodes) {
    const label = prefix ? `${prefix} / ${node.label}` : node.label
    result.push({ id: node.id, label })
    if (node.children?.length) {
      result.push(...flattenCategoryTree(node.children, label))
    }
  }
  return result
}

const fetchProductOptions = async (params: { pageNum: number; pageSize: number; keyword: string }) => {
  const res = await productApi.getList({
    pageNum: params.pageNum,
    pageSize: params.pageSize,
    keyword: params.keyword
  }) as { records?: Array<Record<string, string | number>>; total?: number }
  const records = (res.records || []).map((item) => ({
    id: item.id,
    productLabel: `${item.productName || ''}${item.specification ? ` / ${item.specification}` : ''}`
  }))
  return { records, total: res.total || 0 }
}

const handleSearch = () => {
  pageParam.pageNum = 1
  fetchList()
}

const handlePageChange = (page: number) => {
  pageParam.pageNum = page
  fetchList()
}

const handleSizeChange = (size: number) => {
  pageParam.pageSize = size
  pageParam.pageNum = 1
  fetchList()
}

const resetFilter = () => {
  Object.assign(filter, { storeId: undefined, status: undefined, dateRange: [], keyword: '' })
  pageParam.pageNum = 1
  fetchList()
}

const handleGenerate = async () => {
  generating.value = true
  try {
    const result = await replenishmentApi.generate()
    if (result.asOfDate) {
      const parts = [`生成 ${result.suggestionCount} 条建议`, `待处理 ${result.pendingCount} 条`]
      if (result.coolingSkipped) parts.push(`冷却期跳过 ${result.coolingSkipped} 条`)
      if (result.aiDisabled) parts.push('AI 已关闭，仅按规则生成')
      else if (result.aiTaskCount) parts.push(`AI 说明 ${result.aiTaskCount} 组稍后回填`)
      ElMessage.success(parts.join('，'))
    }
    pageParam.pageNum = 1
    fetchList()
  } catch {
    // 错误提示由 request 拦截器统一弹出
  } finally {
    generating.value = false
  }
}

const handleExport = async () => {
  exporting.value = true
  try {
    const response = await replenishmentApi.exportSuggestions(buildQuery()) as Blob
    const blob = new Blob([response], { type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet' })
    const url = window.URL.createObjectURL(blob)
    const a = document.createElement('a')
    a.href = url
    a.download = `补货建议_${new Date().toLocaleDateString('sv-SE')}.xlsx`
    document.body.appendChild(a)
    a.click()
    document.body.removeChild(a)
    window.URL.revokeObjectURL(url)
    ElMessage.success('导出成功')
  } catch {
    ElMessage.error('导出失败，请稍后重试')
  } finally {
    exporting.value = false
  }
}

const showDetail = (row: ReplenishmentSuggestion) => {
  current.value = row
  detailVisible.value = true
}

const handleIgnore = async (row: ReplenishmentSuggestion) => {
  try {
    await ElMessageBox.confirm(
      `忽略后，该门店商品将在策略设定的冷却期内不再生成补货建议。确定忽略「${row.storeName} · ${row.productName}」？`,
      '忽略补货建议',
      { type: 'warning' }
    )
  } catch {
    return
  }
  try {
    await replenishmentApi.ignore(row.id)
    ElMessage.success('已忽略')
    fetchList()
  } catch {
    // 错误提示由 request 拦截器统一弹出
  }
}

const goRequest = (row: ReplenishmentSuggestion | null) => {
  if (!row?.requestNo) return
  router.push({ path: '/purchase-request', query: { search: row.requestNo } })
}

const openPolicyDialog = async () => {
  policyVisible.value = true
  policyFormVisible.value = false
  await Promise.all([fetchPolicies(), fetchCategoryOptions(), fetchStoreOptions()])
}

const fetchPolicies = async () => {
  policyLoading.value = true
  try {
    policies.value = await replenishmentApi.getPolicies()
  } catch {
    policies.value = []
  } finally {
    policyLoading.value = false
  }
}

const openPolicyForm = (row?: ReplenishmentPolicy) => {
  policyProductLabel.value = ''
  if (row) {
    Object.assign(policyForm, {
      id: row.id,
      scopeType: row.scopeType,
      scopeId: row.scopeId ?? 0,
      lookbackDays: row.lookbackDays,
      reviewDays: row.reviewDays,
      serviceLevel: row.serviceLevel,
      minOrderQty: row.minOrderQty ?? null,
      ignoreCooldownDays: row.ignoreCooldownDays,
      enabled: row.enabled,
      remark: row.remark || ''
    })
    policyProductLabel.value = row.scopeType === 3 ? (row.scopeName || '') : ''
  } else {
    Object.assign(policyForm, {
      id: undefined,
      scopeType: 0,
      scopeId: 0,
      lookbackDays: 28,
      reviewDays: 7,
      serviceLevel: 90,
      minOrderQty: null,
      ignoreCooldownDays: 7,
      enabled: 1,
      remark: ''
    })
  }
  policyFormVisible.value = true
}

const handleScopeTypeChange = () => {
  policyForm.scopeId = policyForm.scopeType === 0 ? 0 : undefined
  policyProductLabel.value = ''
}

const handleSavePolicy = async () => {
  if (policyForm.scopeType !== 0 && !policyForm.scopeId) {
    ElMessage.warning('请选择策略生效的范围对象')
    return
  }
  policySaving.value = true
  try {
    const payload: ReplenishmentPolicy = {
      ...policyForm,
      scopeId: policyForm.scopeType === 0 ? 0 : policyForm.scopeId
    }
    await replenishmentApi.savePolicy(payload)
    ElMessage.success('策略已保存')
    policyFormVisible.value = false
    await fetchPolicies()
  } catch {
    // 错误提示由 request 拦截器统一弹出
  } finally {
    policySaving.value = false
  }
}

onMounted(() => {
  // 看板「待处理补货建议」按 status=1 下钻；状态下拉绑的是数字，不转类型命中不了选项
  const statusParam = route.query.status
  if (statusParam) filter.status = Number(statusParam)
  fetchList()
  fetchStoreOptions()
})
</script>

<style scoped lang="scss">
$ink: #1b2233;
$sub: #5c6679;
$faint: #8a94a6;
$danger: #f04438;
$neutral-soft: #f1f3f6;

.cell-main {
  font-size: 13px;
  color: $ink;
}

.cell-sub {
  display: block;
  margin-top: 2px;
  font-size: 12px;
  color: $faint;
}

.invalid-mark {
  margin-left: 6px;
  color: $danger;
}

.reason-block {
  margin-top: 16px;
  padding: 12px 14px;
  background: $neutral-soft;
  border-radius: 6px;
}

.reason-title {
  margin-bottom: 6px;
  font-size: 13px;
  font-weight: 600;
  color: $ink;
}

.reason-text {
  margin: 0;
  font-size: 13px;
  line-height: 1.7;
  color: $sub;
  white-space: pre-wrap;
}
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
  gap: 8px;
}

.selection-hint {
  font-size: 12px;
  color: #006be6;
  transition: color 0.16s ease;
}

.selection-hint.is-empty {
  color: #8a94a6;
}

.batch-reject-hint {
  margin-bottom: 12px;
  font-size: 13px;
  color: #5c6679;
}

.policy-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
}

.scope-name {
  margin-left: 8px;
  color: $ink;
}

.policy-form {
  padding-right: 12px;
}

.form-tip {
  margin-left: 12px;
  font-size: 12px;
  color: $faint;
}

.dialog-footer {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}
</style>
