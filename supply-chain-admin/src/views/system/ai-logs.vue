<template>
  <div class="ai-logs-page">
    <PageHeader
      title="AI 调用记录"
      description="每次起草、拦截与采纳都留一行审计；本页只读，不改任何业务数据"
    >
      <template #extra>
        <el-button
          :icon="Refresh"
          :loading="activeTab === 'adoption' ? adoptionLoading : loading"
          @click="refresh"
        >刷新</el-button>
      </template>
    </PageHeader>

    <!-- 计数卡就是状态筛选器：点一次按该状态筛列表，再点取消；采纳效果页没有列表可筛 -->
    <el-row v-if="activeTab === 'logs'" :gutter="16" class="stat-row">
      <el-col v-for="card in statCards" :key="card.label" :span="4">
        <StatCard
          :label="card.label"
          :value="card.value"
          :color="card.color"
          :icon="card.icon"
          :footer="card.footer"
          :class="{ 'is-active': filter.status === card.status }"
          @click="toggleStatusFilter(card.status)"
        />
      </el-col>
    </el-row>

    <!-- 空区间与超长区间都会被服务端收敛，卡片数字必须说清统计的是哪一段 -->
    <div v-if="activeTab === 'logs' && windowNote" class="window-note">{{ windowNote }}</div>

    <ContentCard>
      <el-tabs v-model="activeTab">
        <el-tab-pane label="调用记录" name="logs">
          <FilterBar>
            <el-select v-model="filter.taskType" placeholder="环节" clearable filterable style="width: 170px" @change="handleSearch">
              <el-option v-for="task in taskOptions" :key="task.code" :label="task.label" :value="task.code" />
            </el-select>
            <el-select v-model="filter.endCode" placeholder="发起端" clearable style="width: 120px" @change="handleSearch">
              <el-option v-for="item in endOptions" :key="item.itemValue" :label="item.itemLabel" :value="item.itemValue" />
            </el-select>
            <el-select v-model="filter.modelId" placeholder="模型" clearable filterable style="width: 170px" @change="handleSearch">
              <el-option v-for="item in modelOptions" :key="item.id" :label="item.modelName" :value="item.id" />
            </el-select>
            <el-input
              v-model="filter.keyword"
              placeholder="业务单号或对象 ID"
              clearable
              style="width: 190px"
              @keyup.enter="handleSearch"
              @clear="handleSearch"
            />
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

          <el-table :data="tableData" border stripe v-loading="loading" highlight-current-row>
            <template #empty>
              <el-empty :image-size="80" :description="emptyHint" />
            </template>
            <el-table-column type="index" label="序号" width="56" align="center" />
            <el-table-column label="调用时间" width="150" align="center">
              <template #default="{ row }">{{ formatDateTimeMinute(row.createTime) || '-' }}</template>
            </el-table-column>
            <el-table-column label="环节" min-width="150">
              <template #default="{ row }">
                <div class="cell-main">{{ row.taskLabel }}</div>
                <code class="cell-sub">{{ row.taskType }}</code>
              </template>
            </el-table-column>
            <el-table-column label="业务对象" min-width="160">
              <template #default="{ row }">
                <el-link v-if="row.bizNo" type="primary" :underline="false" @click="goDocument(row)">
                  {{ row.bizNo }}
                </el-link>
                <el-tooltip v-else :content="row.bizId ? '单据行已不在，只能按 ID 追查' : '本环节不针对具体单据'">
                  <code class="cell-sub">{{ row.bizId ? `#${row.bizId}` : '-' }}</code>
                </el-tooltip>
              </template>
            </el-table-column>
            <el-table-column label="门店 / 供应商" min-width="150">
              <template #default="{ row }">
                <div class="cell-main">{{ row.storeName || '-' }}</div>
                <div v-if="row.supplierName" class="cell-sub">{{ row.supplierName }}</div>
              </template>
            </el-table-column>
            <el-table-column label="发起端" width="100" align="center">
              <template #default="{ row }">
                <el-tag :type="getStatusTagType(AI_END_TAGS, row.endCode)" size="small" effect="plain">
                  {{ dictLabel('ai_end_code', row.endCode) }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="model" label="模型" min-width="130" show-overflow-tooltip>
              <template #default="{ row }">{{ row.model || '-' }}</template>
            </el-table-column>
            <el-table-column label="状态" width="120" align="center">
              <template #default="{ row }">
                <el-tag :type="getStatusTagType(AI_TASK_STATUS_TAGS, row.status)" size="small" effect="plain">
                  {{ dictLabel('ai_task_status', row.status) }}
                </el-tag>
                <code v-if="row.errorMsg" class="cell-sub cell-sub--bad">{{ row.errorMsg }}</code>
              </template>
            </el-table-column>
            <el-table-column label="耗时" width="96" align="center">
              <template #default="{ row }">{{ formatDuration(row.durationMs) }}</template>
            </el-table-column>
            <el-table-column label="操作" width="72" fixed="right" align="center">
              <template #default="{ row }">
                <el-button link type="primary" size="small" @click="showDetail(row)">详情</el-button>
              </template>
            </el-table-column>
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
        </el-tab-pane>

        <!-- 采纳效果是按环节汇总的只读统计，第一次切过来才取数 -->
        <el-tab-pane label="采纳效果" name="adoption" lazy>
          <AiAdoptionPanel ref="adoptionRef" @inspect="inspectTask" />
        </el-tab-pane>
      </el-tabs>
    </ContentCard>

    <el-dialog v-model="detailVisible" title="调用记录详情" width="800px" destroy-on-close>
      <el-descriptions :column="2" border class="log-detail">
        <el-descriptions-item label="环节">
          {{ current.taskLabel }} <code class="cell-sub">{{ current.taskType }}</code>
        </el-descriptions-item>
        <el-descriptions-item label="状态">
          <el-tag :type="getStatusTagType(AI_TASK_STATUS_TAGS, current.status)" size="small" effect="plain">
            {{ dictLabel('ai_task_status', current.status) }}
          </el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="调用时间">{{ formatDateTime(current.createTime) || '-' }}</el-descriptions-item>
        <el-descriptions-item label="触发方式">{{ dictLabel('ai_trigger_type', current.triggerType) }}</el-descriptions-item>
        <el-descriptions-item label="业务对象">
          {{ current.bizNo || (current.bizId ? `#${current.bizId}` : '-') }}
          <code v-if="current.bizType" class="cell-sub">{{ current.bizType }}</code>
        </el-descriptions-item>
        <el-descriptions-item label="门店 / 供应商">
          {{ current.storeName || '-' }}{{ current.supplierName ? ` / ${current.supplierName}` : '' }}
        </el-descriptions-item>
        <el-descriptions-item label="发起端">
          <el-tag :type="getStatusTagType(AI_END_TAGS, current.endCode)" size="small" effect="plain">
            {{ dictLabel('ai_end_code', current.endCode) }}
          </el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="数据分级">
          <el-tag :type="getStatusTagType(AI_NEED_LEVEL_TAGS, current.needLevel)" size="small" effect="plain">
            {{ dictLabel('ai_need_level', current.needLevel) }}
          </el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="模型">{{ current.model || '未选定模型' }}</el-descriptions-item>
        <el-descriptions-item label="耗时">{{ formatDuration(current.durationMs) }}</el-descriptions-item>
        <el-descriptions-item label="提示词/脱敏版本">
          {{ current.promptVersion || '-' }} / {{ current.sanitizerVersion || '-' }}
        </el-descriptions-item>
        <el-descriptions-item label="字符与 token">
          上送 {{ current.promptChars ?? 0 }} · 回复 {{ current.replyChars ?? 0 }} ·
          {{ current.tokenInput ?? 0 }}/{{ current.tokenOutput ?? 0 }}
        </el-descriptions-item>
        <el-descriptions-item label="打码字符数">{{ current.maskedChars ?? 0 }}</el-descriptions-item>
        <el-descriptions-item label="置信度">
          {{ current.confidence == null ? '-' : `${Math.round(current.confidence * 100)}%` }}
        </el-descriptions-item>
        <el-descriptions-item label="被剔除的字段" :span="2">
          <code v-if="current.blockedFields" class="block-list">{{ current.blockedFields }}</code>
          <span v-else>无</span>
        </el-descriptions-item>
        <el-descriptions-item label="结论" :span="2">
          <span v-if="!current.errorMsg && !current.errorDetail">无</span>
          <template v-else>
            <code v-if="current.errorMsg" class="cell-sub cell-sub--bad">{{ current.errorMsg }}</code>
            <div v-if="current.errorDetail" class="pre-wrap">{{ current.errorDetail }}</div>
          </template>
        </el-descriptions-item>
        <el-descriptions-item label="草稿结构化引用" :span="2">
          <pre v-if="draftText" class="pre-block">{{ draftText }}</pre>
          <span v-else>本轮没有草稿</span>
        </el-descriptions-item>
        <el-descriptions-item label="模型依据" :span="2">
          <div v-if="current.rationale" class="pre-wrap">{{ current.rationale }}</div>
          <span v-else>无</span>
        </el-descriptions-item>
        <el-descriptions-item label="采纳人" :span="2">
          {{ current.adoptedName || '-' }}
          <span v-if="current.adoptedTime" class="cell-sub">{{ formatDateTime(current.adoptedTime) }}</span>
        </el-descriptions-item>
      </el-descriptions>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
/**
 * AI 调用记录页：ai_task_log 的只读审计视图，不写任何业务数据。
 * 环节名由后端 AiTaskType 随出参下发，其余封闭枚举文案走 utils/dict 的内置兜底。
 * 数据来源：aiApi.getLogList、aiApi.getLogStatusCount。
 */
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import type { Component } from 'vue'
import { CircleCheck, Clock, MagicStick, Minus, Refresh, Tickets, Warning } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { aiApi } from '@/api'
import PageHeader from '@/components/PageHeader.vue'
import ContentCard from '@/components/ContentCard.vue'
import FilterBar from '@/components/FilterBar.vue'
import StatCard from '@/components/StatCard.vue'
import AiAdoptionPanel from './components/AiAdoptionPanel.vue'
import type { AiLogQuery, AiModel, AiSettings, AiTaskLog, AiTaskStatusCount } from '@/types'
import { formatDateTime, formatDateTimeMinute } from '@/utils/date'
import { fetchAllPages } from '@/utils/fetchAll'
import { useDict } from '@/utils/dict'
import { AI_END_TAGS, AI_NEED_LEVEL_TAGS, AI_TASK_STATUS_TAGS, getStatusTagType } from '@/utils/status'

/** 状态计数缺省全 0：首个响应回来前计数卡不能显示空白 */
const EMPTY_COUNTS: AiTaskStatusCount = {
  pending: 0, generated: 0, adopted: 0, ignored: 0, failed: 0, total: 0
}

/** status 空着的那张是「全部」，count 指向 AiTaskStatusCount 的对应字段 */
const CARD_META: Array<{
  status?: number
  count: Exclude<keyof AiTaskStatusCount, 'windowNote'>
  label: string
  color: string
  icon: Component
  footer: string
}> = [
  { count: 'total', label: '全部', color: '#006be6', icon: Tickets, footer: '点卡片即筛选' },
  { status: 0, count: 'pending', label: '待执行', color: '#f79009', icon: Clock, footer: '已排队或生成中' },
  { status: 1, count: 'generated', label: '已生成', color: '#006be6', icon: MagicStick, footer: '待人工处置' },
  { status: 2, count: 'adopted', label: '已采纳', color: '#12b76a', icon: CircleCheck, footer: '已回写单据' },
  { status: 3, count: 'ignored', label: '已忽略', color: '#8a94a6', icon: Minus, footer: '未进入业务单据' },
  { status: 4, count: 'failed', label: '失败/跳过', color: '#f04438', icon: Warning, footer: '含拦截与降级' }
]

/** 业务对象跳原单据，沿用工作台待办的 search 参数口径 */
const DOC_ROUTES: Record<string, string> = {
  inquiry_order: '/inquiry',
  purchase_order: '/purchase-order',
  purchase_request: '/purchase-request'
}

const router = useRouter()
const { getDictLabel, getDictItems, getBuiltinDictItems } = useDict()

const loading = ref(false)
const total = ref(0)
const tableData = ref<AiTaskLog[]>([])
const taskOptions = ref<AiSettings['tasks']>([])
const modelOptions = ref<Array<{ id: number; modelName: string }>>([])
const detailVisible = ref(false)
const current = reactive<AiTaskLog>({ id: 0, taskType: '', taskLabel: '', status: 0 })

const pageParam = reactive({ pageNum: 1, pageSize: 10 })
const filter = reactive({
  taskType: '',
  endCode: '',
  modelId: undefined as number | undefined,
  keyword: '',
  status: undefined as number | undefined,
  dateRange: [] as string[]
})
const counts = reactive<AiTaskStatusCount>({ ...EMPTY_COUNTS })
/** 服务端收敛时间窗时给的说明，空表示用户选的区间原样生效 */
const windowNote = ref('')
const activeTab = ref<'logs' | 'adoption'>('logs')
const adoptionRef = ref<InstanceType<typeof AiAdoptionPanel>>()
const adoptionLoading = ref(false)

const statCards = computed(() =>
  CARD_META.map((meta) => ({ ...meta, value: counts[meta.count] ?? 0 }))
)

/** 后端没有 ai_end_code 字典分类时用内置兜底渲染筛选项，否则下拉只剩「全部」 */
const endOptions = computed(() => {
  const items = getDictItems('ai_end_code')
  return items && items.length ? items : getBuiltinDictItems('ai_end_code')
})

const hasFilter = computed(() =>
  !!(filter.taskType || filter.endCode || filter.modelId || filter.keyword || filter.status !== undefined)
  || filter.dateRange?.length === 2
)

const emptyHint = computed(() =>
  hasFilter.value
    ? '当前条件下没有记录，换个环节或放宽时间范围再看。'
    : '还没有 AI 调用记录：总闸与模型在「AI 能力管理」配置，业务环节每起草或拦截一次就在这里多一行。'
)

const draftText = computed(() => {
  if (!current.draftValues) return ''
  try {
    return JSON.stringify(JSON.parse(current.draftValues), null, 2)
  } catch {
    return current.draftValues
  }
})

/** 状态码与分级是数字，getDictLabel 只收字符串，这里统一转一次 */
const dictLabel = (category: string, value?: string | number | null) =>
  getDictLabel(category, value === null || value === undefined ? '' : String(value))

/** 未调用模型的行耗时为 0，不能读成「1 毫秒」 */
const formatDuration = (ms?: number) => {
  if (!ms) return '未调用模型'
  return ms < 1000 ? `${ms} ms` : `${(ms / 1000).toFixed(1)} s`
}

/** 计数条件不含 status：状态只由卡片挑列表 */
const baseQuery = (): AiLogQuery => {
  const query: AiLogQuery = {}
  if (filter.taskType) query.taskType = filter.taskType
  if (filter.endCode) query.endCode = filter.endCode
  if (filter.modelId) query.modelId = filter.modelId
  if (filter.keyword) query.keyword = filter.keyword
  if (filter.dateRange?.length === 2) {
    query.startTime = filter.dateRange[0]
    query.endTime = filter.dateRange[1]
  }
  return query
}

/** 请求序号：连续筛选/翻页时只采用最后一次请求的结果，避免旧响应覆盖新条件 */
let fetchSeq = 0

const fetchData = async () => {
  const seq = ++fetchSeq
  loading.value = true
  try {
    const res = await aiApi.getLogList({ ...baseQuery(), status: filter.status, ...pageParam })
    if (seq !== fetchSeq) return
    tableData.value = res.records || []
    total.value = res.total || 0
  } catch {
    // 错误提示由 request 拦截器统一弹出，保留上一次列表让用户知道是加载失败而非无数据
  } finally {
    if (seq === fetchSeq) loading.value = false
  }
}

const fetchStatusCount = async () => {
  try {
    const { windowNote: note, ...buckets } = await aiApi.getLogStatusCount(baseQuery())
    windowNote.value = note ?? ''
    Object.assign(counts, EMPTY_COUNTS, buckets)
  } catch {
    windowNote.value = ''
    Object.assign(counts, EMPTY_COUNTS)
  }
}

const fetchOptions = async () => {
  try {
    // 模型条数少但后端 pageSize 上限 100，仍按页循环拉全量，超 100 个模型时下拉不会缺项
    const [settings, models] = await Promise.all([
      aiApi.getSettings(),
      fetchAllPages<AiModel>((pageNum, pageSize) => aiApi.getModelList({ pageNum, pageSize }))
    ])
    taskOptions.value = settings.tasks || []
    modelOptions.value = models.flatMap((m) =>
      m.id == null ? [] : [{ id: m.id, modelName: m.modelName }]
    )
  } catch {
    taskOptions.value = []
    modelOptions.value = []
  }
}

/** 列表与计数一起刷：两者共用同一段筛选，分开刷会有一瞬间数字对不上列表 */
const fetchAll = () => {
  fetchData()
  fetchStatusCount()
}

const handleSearch = () => {
  pageParam.pageNum = 1
  fetchAll()
}

/** 计数不跟着刷：否则点一次卡片，其余格子会塌成 0 */
const toggleStatusFilter = (status?: number) => {
  filter.status = filter.status === status ? undefined : status
  pageParam.pageNum = 1
  fetchData()
}

const handlePageChange = () => {
  fetchData()
}

const handleSizeChange = () => {
  pageParam.pageNum = 1
  fetchData()
}

const resetFilter = () => {
  Object.assign(filter, {
    taskType: '', endCode: '', modelId: undefined, keyword: '', status: undefined, dateRange: []
  })
  pageParam.pageNum = 1
  fetchAll()
}

/** 刷新只针对当前标签：采纳效果是全表汇总，和列表一起刷没有意义 */
const refresh = async () => {
  if (activeTab.value !== 'adoption') {
    fetchAll()
    return
  }
  adoptionLoading.value = true
  try {
    await adoptionRef.value?.reload()
  } finally {
    adoptionLoading.value = false
  }
}

/** 环节名是入口不是页面：点一下回列表看这一环节的原始行，筛选与计数一起带上 */
const inspectTask = (taskType: string) => {
  filter.taskType = taskType
  activeTab.value = 'logs'
  handleSearch()
}

const showDetail = (row: AiTaskLog) => {
  Object.assign(current, row)
  detailVisible.value = true
}

const goDocument = (row: AiTaskLog) => {
  const path = DOC_ROUTES[row.bizType || '']
  if (!path) {
    ElMessage.info('该记录的业务对象没有对应的列表页')
    return
  }
  router.push({ path, query: { search: row.bizNo || '' } })
}

onMounted(() => {
  fetchAll()
  fetchOptions()
})
</script>

<style scoped lang="scss">
$mono: 'JetBrains Mono', 'SFMono-Regular', Consolas, 'Liberation Mono', monospace;
$ink: #1b2233;
$sub: #5c6679;
$faint: #8a94a6;
$bad: #c62f24;
$neutral-soft: #f1f3f6;

.stat-row {
  margin-bottom: 16px;
}

/* 同一行卡片等高：说明文字换行时不会出现某张卡矮一截 */
.stat-row :deep(.el-col) {
  display: flex;
}

.stat-row :deep(.stat-card) {
  flex: 1;
}

/* 计数卡与列表共用 filter.status：选中的卡加一圈主色描边，
   让用户知道列表为什么变了；再点一次即可取消筛选 */
.stat-row :deep(.stat-card.is-active) {
  border-color: #006be6;
  box-shadow: 0 0 0 3px rgba(0, 107, 230, 0.1);
}

/* 紧贴卡片行下沿，说明这组数字统计的是哪一段 */
.window-note {
  margin: -10px 0 14px;
  font-size: 12px;
  color: $faint;
}

.cell-main {
  font-size: 13px;
  color: $ink;
}

.cell-sub {
  display: block;
  font-family: $mono;
  font-size: 12px;
  color: $faint;
}

.cell-sub--bad {
  margin-top: 2px;
  color: $bad;
}

.pre-wrap {
  white-space: pre-wrap;
  word-break: break-all;
}

.pre-block {
  margin: 0;
  padding: 8px 10px;
  max-height: 220px;
  overflow: auto;
  font-family: $mono;
  font-size: 12px;
  line-height: 1.6;
  white-space: pre-wrap;
  word-break: break-all;
  background: $neutral-soft;
  border-radius: 6px;
}

.block-list {
  font-family: $mono;
  font-size: 12px;
  word-break: break-all;
  color: $sub;
}

.pagination-bar {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}

:deep(.log-detail) {
  .el-descriptions__label {
    width: 120px;
    min-width: 120px;
    font-weight: 600;
  }
}
</style>
