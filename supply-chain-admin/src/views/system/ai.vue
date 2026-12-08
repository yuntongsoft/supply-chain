<template>
  <div class="ai-management">
    <PageHeader
      title="AI 能力管理"
      description="判定链依次是总闸、环节、出口、上送分级，任何一环截断时业务照常只出规则结果"
    >
      <template #extra>
        <el-button :icon="Refresh" :loading="loading" @click="fetchAll">刷新</el-button>
      </template>
    </PageHeader>

    <el-alert
      v-if="settings && !settings.credentialReady"
      type="warning"
      show-icon
      :closable="false"
      class="state-alert"
      title="模型密钥口令未配置"
      description="服务端环境变量 AI_CREDENTIAL_KEY 缺失时无法保存带密钥的模型：本地/内网模型不需要密钥，可先只用本地模型。"
    />

    <ContentCard title="数据出网判定">
      <template #extra>
        <div class="gate">
          <span class="gate-label">允许调用模型</span>
          <el-switch
            :model-value="enabled"
            :disabled="!canEdit"
            :loading="savingGlobal"
            active-text="开"
            inactive-text="关"
            inline-prompt
            @change="handleGlobalChange"
          />
        </div>
      </template>

      <div class="readout" :class="{ flowing: allowEgress }">
        <template v-for="(stage, index) in stages" :key="stage.label">
          <span v-if="index" class="link" :class="{ 'is-live': stages[index - 1].state === 'live' }" aria-hidden="true" />
          <div class="stage" :class="stage.state">
            <span class="k">{{ stage.label }}</span>
            <strong class="v">{{ stage.value }}<em v-if="stage.total">/{{ stage.total }}</em></strong>
            <span class="n" :class="{ 'n--code': stage.mono }">{{ stage.note }}</span>
          </div>
        </template>
      </div>

      <p class="verdict" :class="`verdict--${egressTone}`">{{ verdict }}</p>
    </ContentCard>

    <ContentCard
      title="按环节收紧"
      description="关掉某个环节只是不再为它调用模型，该环节的规则与统计产出照常"
      flush
      class="task-card"
    >
      <el-table :data="tasks" border stripe v-loading="loading" :row-class-name="taskRowClass">
        <el-table-column prop="label" label="环节" min-width="180">
          <template #default="{ row }">
            <div class="task-name">{{ row.label }}</div>
            <code class="task-code">{{ row.code }}</code>
          </template>
        </el-table-column>
        <el-table-column label="调用模型" width="104" align="center">
          <template #default="{ row }">
            <el-switch
              v-if="row.llmUsable"
              :model-value="llmOn(row.code)"
              :disabled="!canEdit"
              :loading="savingTasks"
              @change="handleTaskChange(row.code, $event as boolean)"
            />
            <span v-else class="switch-none">—</span>
          </template>
        </el-table-column>
        <el-table-column label="现在会发生什么" min-width="340">
          <template #default="{ row }">
            <div class="cause-cell">
              <span class="chip" :class="`chip--${taskTone(row)}`">{{ taskText(row) }}</span>
              <span v-if="row.llmUsable && row.message" class="cause-msg">{{ row.message }}</span>
            </div>
          </template>
        </el-table-column>
      </el-table>
    </ContentCard>

    <ContentCard title="模型注册" description="密钥只写不回显；未通过连通测试的模型不能启用，也不能设为默认" flush>
      <div class="model-toolbar">
        <el-input
          v-model="filter.keyword"
          placeholder="模型名称/标识"
          clearable
          style="width:200px"
          @keyup.enter="handleSearch"
          @clear="handleSearch"
        />
        <el-select v-model="filter.status" placeholder="状态" clearable style="width:120px" @change="handleSearch">
          <el-option label="启用" value="0" />
          <el-option label="停用" value="1" />
        </el-select>
        <el-button @click="handleSearch">查询</el-button>
        <el-button v-permission="'system:ai:edit'" type="primary" class="toolbar-add" @click="showDialog()">
          新增模型
        </el-button>
      </div>

      <el-table :data="models" border stripe v-loading="modelLoading" highlight-current-row>
        <template #empty>
          <p class="empty-hint">
            {{ total === 0 ? '还没有登记模型，点「新增模型」登记第一个。' : '没有匹配的模型，换个关键词或清空筛选。' }}
          </p>
        </template>
        <el-table-column label="模型" min-width="170">
          <template #default="{ row }">
            <div class="cell-main">
              {{ row.modelName }}
              <span v-if="row.isDefault === 1" class="chip chip--brand">默认</span>
            </div>
            <code class="cell-sub">{{ row.modelId }}</code>
          </template>
        </el-table-column>
        <el-table-column label="出口" min-width="240">
          <template #default="{ row }">
            <div class="inline-chip-row">
              <span class="chip" :class="`chip--${endpointTone(row.endpointType)}`">
                {{ endpointText(row.endpointType) }}
              </span>
              <span class="cell-url">{{ row.baseUrl }}</span>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="密钥" width="96" align="center">
          <template #default="{ row }">
            <span v-if="row.hasApiKey" class="cell-tech">{{ row.apiKeyMask }}</span>
            <span v-else class="cell-text">未配置</span>
          </template>
        </el-table-column>
        <el-table-column label="上送上限" width="96" align="center">
          <template #default="{ row }">
            <span class="cell-text" :class="{ strong: row.sensitivityLevel === 2 }">
              {{ sensitivityText(row.sensitivityLevel) }}
            </span>
          </template>
        </el-table-column>
        <el-table-column label="能力" min-width="132" align="center">
          <template #default="{ row }">
            <span class="cell-tech">{{ capabilityText(row.capability) }}</span>
            <span class="chip" :class="row.supportsJsonMode === 1 ? 'chip--brand' : 'chip--none'">JSON</span>
          </template>
        </el-table-column>
        <el-table-column label="连通" min-width="250">
          <template #default="{ row }">
            <div class="inline-chip-row">
              <el-tooltip v-if="row.lastTestTime" placement="top" :content="testTip(row)">
                <span class="chip" :class="`chip--${testTone(row.lastTestStatus)}`">
                  {{ testLabel(row.lastTestStatus) }}
                </span>
              </el-tooltip>
              <span v-else class="chip chip--none">未测试</span>
              <span v-if="row.lastTestMsg" class="test-msg">{{ row.lastTestMsg }}</span>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="80" align="center">
          <template #default="{ row }">
            <span class="chip" :class="row.status === '0' ? 'chip--ok' : 'chip--none'">
              {{ row.status === '0' ? '启用' : '停用' }}
            </span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="228" fixed="right" align="center">
          <template #default="{ row }">
            <el-button v-permission="'system:ai:edit'" link type="primary" size="small" @click="showDialog(row)">
              编辑
            </el-button>
            <el-button
              v-permission="'system:ai:edit'"
              link
              type="primary"
              size="small"
              @click="handleToggleStatus(row)"
            >
              {{ row.status === '0' ? '停用' : '启用' }}
            </el-button>
            <el-button
              v-permission="'system:ai:edit'"
              link
              type="primary"
              size="small"
              :disabled="row.isDefault === 1 || row.status !== '0'"
              @click="handleSetDefault(row)"
            >
              设为默认
            </el-button>
            <el-button
              v-permission="'system:ai:test'"
              link
              type="warning"
              size="small"
              :loading="testingId === row.id"
              @click="handleTest(row)"
            >
              连通测试
            </el-button>
            <el-button v-permission="'system:ai:edit'" link type="danger" size="small" @click="handleDelete(row)">
              删除
            </el-button>
          </template>
        </el-table-column>
      </el-table>

      <div class="pagination-bar">
        <el-pagination
          v-model:current-page="pageParam.pageNum"
          v-model:page-size="pageParam.pageSize"
          :total="total"
          :page-sizes="[10, 20, 50]"
          layout="total, sizes, prev, pager, next"
          @size-change="handleSizeChange"
          @current-change="fetchModels"
        />
      </div>
    </ContentCard>

    <el-dialog v-model="dialogVisible" :title="isEdit ? '编辑模型' : '新增模型'" width="560px" destroy-on-close>
      <p class="quick-guide">填四项就能用：接入类型、基址、标识、密钥。保存后马上做一次连通测试，通过才允许启用。</p>
      <el-alert
        v-if="testFeedback"
        type="warning"
        show-icon
        :closable="false"
        class="test-feedback"
        title="模型已保存，但连通测试没通过"
        :description="testFeedback"
      />
      <el-form ref="formRef" :model="formData" :rules="formRules" label-width="92px">
        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item label="接入类型" prop="endpointType">
              <el-select v-model="formData.endpointType" style="width:100%">
                <el-option :value="0" label="本地 / 内网" />
                <el-option :value="1" label="国内云" />
                <el-option :value="2" label="海外云" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="展示名" prop="modelName">
              <el-input v-model="formData.modelName" placeholder="跟着模型标识走，可自己改" @input="nameTouched = true" />
            </el-form-item>
          </el-col>
        </el-row>
        <el-form-item label="模型基址" prop="baseUrl">
          <el-input v-model="formData.baseUrl" :placeholder="baseUrlExample" />
          <p class="form-tip">填到版本段即可，结尾不用带 <code>/chat/completions</code>，保存时会自动剥掉后缀与尾斜杠。</p>
        </el-form-item>
        <el-form-item label="模型标识" prop="modelId">
          <el-input v-model="formData.modelId" placeholder="接口实际收到的 model 值" />
        </el-form-item>
        <el-form-item label="密钥">
          <el-input
            v-model="formData.apiKey"
            type="password"
            show-password
            autocomplete="new-password"
            :placeholder="formData.hasApiKey ? '已配置，留空表示不修改' : '本地/内网可留空'"
          />
          <p class="form-tip">到服务商控制台复制粘贴即可；加密落库、任何接口都不回显，云端模型不填无法启用。</p>
        </el-form-item>

        <el-collapse v-model="advancedPanels" class="advanced-box">
          <el-collapse-item title="高级选项（改分级、能力、超时与排序时才动）" name="advanced">
            <el-form-item label="上送上限">
              <el-select v-model="formData.sensitivityLevel" style="width:100%">
                <el-option :value="1" label="S1 内部数据（不含价格成本）" />
                <el-option :value="2" label="S2 商业敏感（价格/成本）" />
              </el-select>
              <p class="form-tip">
                默认 S1。要让这个模型收价格与成本，得由管理员在这里显式提到 S2。
              </p>
            </el-form-item>
            <el-form-item label="能力">
              <el-checkbox-group v-model="capabilities">
                <el-checkbox value="chat">文本</el-checkbox>
                <el-checkbox value="vision">视觉</el-checkbox>
              </el-checkbox-group>
            </el-form-item>
            <el-form-item label="JSON 输出">
              <el-switch
                v-model="formData.supportsJsonMode"
                :active-value="1"
                :inactive-value="0"
                active-text="支持"
                inactive-text="不支持"
              />
              <p class="form-tip">
                报价识别、评标建议、采购单草稿这些环节只走结构化输出，这一位没开就不会调用模型。
                连通测试会实测它并以实测为准；结论写「未探明」时，按服务商文档在这里显式打开。
              </p>
            </el-form-item>
            <el-form-item label="回复上限">
              <el-input-number
                v-model="formData.maxTokens"
                :min="1"
                :max="200000"
                :step="256"
                controls-position="right"
              />
              <p class="form-tip">
                单次回复的 token 上限，留空用模型默认。思考模型要先花一段预算写思维链才开始写正文，配得太小会得到空回复。
              </p>
            </el-form-item>
            <el-form-item label="超时(ms)">
              <el-input-number
                v-model="formData.timeoutMs"
                :min="0"
                :max="600000"
                :step="1000"
                controls-position="right"
              />
              <p class="form-tip">0 表示沿用系统默认。思考模型一次生成常要十几二十秒，实测报「模型响应超时」就调大这里。</p>
            </el-form-item>
            <el-form-item label="选用顺序">
              <el-input-number
                v-model="formData.priority"
                :min="0"
                :max="9999"
                :step="10"
                controls-position="right"
              />
              <p class="form-tip">同能力下越小越先被选中。</p>
            </el-form-item>
            <el-form-item label="备注">
              <el-input v-model="formData.remark" type="textarea" :rows="2" placeholder="选型原因、部署位置等" />
            </el-form-item>
          </el-collapse-item>
        </el-collapse>
      </el-form>
      <template #footer>
        <el-button :disabled="submitLoading" @click="dialogVisible = false">取消</el-button>
        <el-button v-permission="'system:ai:edit'" type="primary" :loading="submitLoading" @click="handleSubmit">
          保存并检测
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
/**
 * AI 管理页：总开关、按环节收紧与模型注册。
 * 开关写的是 sys_config 两个键（走 /ai/settings 一次写两行），不复用系统参数接口——
 * 分两次保存会留下「总闸已开、环节串保存失败」的半套状态。
 */
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { Refresh } from '@element-plus/icons-vue'
import { aiApi } from '@/api'
import type { AiModel, AiSettings, AiTaskState, PageResult } from '@/types'
import PageHeader from '@/components/PageHeader.vue'
import ContentCard from '@/components/ContentCard.vue'
import { useUserStore } from '@/store/user'
import { formatDateTimeMinute } from '@/utils/date'

const userStore = useUserStore()
const canEdit = computed(() => userStore.hasPermission('system:ai:edit'))

const loading = ref(false)
const modelLoading = ref(false)
const savingGlobal = ref(false)
const savingTasks = ref(false)
const submitLoading = ref(false)
const testingId = ref<number | null>(null)
const dialogVisible = ref(false)
const isEdit = ref(false)
const formRef = ref<FormInstance>()

const settings = ref<AiSettings | null>(null)
const models = ref<AiModel[]>([])
const total = ref(0)

const filter = reactive({ keyword: '', status: '' })
const pageParam = reactive({ pageNum: 1, pageSize: 10 })

const tasks = computed<AiTaskState[]>(() => settings.value?.tasks || [])
const enabled = computed(() => settings.value?.enabled === true)
const disabledTasks = ref<string[]>([])

/** 判定链的四段状态：live 放行、stop 卡在这里、idle 被上游截断后不必再看 */
type StageState = 'live' | 'stop' | 'idle'

const llmTaskCount = computed(() => tasks.value.filter((task) => task.llmUsable).length)
/** 只算环节级收紧的结果，总闸关闭时不叠加进去——否则一屏会出现两个「关掉 5 个环节」的假象 */
const taskPassCount = computed(() => tasks.value.filter((task) => task.llmUsable && llmOn(task.code)).length)
const gateState = computed<StageState>(() => (!settings.value ? 'idle' : enabled.value ? 'live' : 'stop'))
const taskState = computed<StageState>(() => {
  if (gateState.value !== 'live') {
    return 'idle'
  }
  return taskPassCount.value > 0 ? 'live' : 'stop'
})
const hasExit = computed(() => (settings.value?.enabledModelCount ?? 0) > 0)
const exitState = computed<StageState>(() => {
  if (taskState.value !== 'live') {
    return 'idle'
  }
  return hasExit.value ? 'live' : 'stop'
})
const capState = computed<StageState>(() => (exitState.value === 'live' ? 'live' : 'idle'))
const allowEgress = computed(() => capState.value === 'live' && settings.value?.ready === true)

/** 判定只读这一个键，读数条就把它的当前值摆出来，排障时不必再查库 */
const gateNote = computed(() => {
  const state = settings.value
  if (!state) {
    return '读取中'
  }
  if (state.enabled) {
    return 'ai_global_enabled = 1'
  }
  return state.switchReason === 'VALUE_OFF' ? 'ai_global_enabled = 0' : state.switchMessage
})
const taskNote = computed(() => {
  if (gateState.value !== 'live') {
    return '随总闸一起截断'
  }
  if (llmTaskCount.value === 0) {
    return '登记的环节都不接模型'
  }
  const off = llmTaskCount.value - taskPassCount.value
  return off > 0 ? `环节级收紧了 ${off} 个` : '未做环节级收紧'
})
const exitText = computed(() => {
  if (!settings.value) {
    return '—'
  }
  return hasExit.value ? endpointText(settings.value.endpointType) : '无出口'
})
const exitNote = computed(() => {
  if (!settings.value) {
    return '读取中'
  }
  if (!hasExit.value) {
    return '启用中的模型为 0 个'
  }
  const name = settings.value.defaultModelName || '按优先级自动选模'
  return `${name} · ${settings.value.defaultModelId || '—'}`
})

interface Stage {
  label: string
  value: string
  total?: string
  note: string
  mono?: boolean
  state: StageState
}

/** 读数条按判定链顺序排：任何一段不是 live，后面的段就只是被截断的下游 */
const stages = computed<Stage[]>(() => [
  {
    label: '总闸',
    value: settings.value ? (enabled.value ? '放行' : '截断') : '—',
    note: gateNote.value,
    mono: true,
    state: gateState.value
  },
  {
    label: '环节',
    value: gateState.value === 'live' ? String(taskPassCount.value) : '—',
    total: String(llmTaskCount.value),
    note: taskNote.value,
    state: taskState.value
  },
  { label: '数据去向', value: exitText.value, note: exitNote.value, state: exitState.value },
  {
    label: '上送上限',
    value: sensitivityShort(settings.value?.sensitivityLevel),
    note: '个人信息不分档，任何一档都不外送',
    state: capState.value
  }
])

/** 结论句每个分支给一个处置动作，不能让管理员自己从四段读数里推 */
const verdict = computed(() => {
  const state = settings.value
  if (!state) {
    return '正在读取开关状态。'
  }
  if (!state.enabled) {
    const cause = state.switchReason === 'VALUE_OFF' ? '' : `（${state.switchMessage}）`
    return `总闸处于关闭状态${cause}，系统不会向任何模型发起请求，所有环节只出规则结果。`
  }
  if (llmTaskCount.value === 0) {
    return '总闸已开，但登记的环节都不调用模型，不会产生任何上送。'
  }
  if (taskPassCount.value === 0) {
    return `总闸已开，但 ${llmTaskCount.value} 个环节都在环节级收紧里关了模型，只出规则结果。`
  }
  if (!hasExit.value) {
    return `已放行 ${taskPassCount.value} 个环节，但还没有启用中的模型，实际不会调用模型：先在下方注册并通过连通测试，再启用。`
  }
  if (!state.ready) {
    return `已放行 ${taskPassCount.value} 个环节，但当前不可调用：${state.readyMessage || '请检查模型的能力与上送分级'}`
  }
  const where = state.endpointType === 0 ? '本地/内网模型' : `${endpointText(state.endpointType)}模型`
  const border = state.endpointType === 2 ? '数据会出境' : state.endpointType === 1 ? '数据出企业网络' : '数据不出企业网络'
  return `${taskPassCount.value} 个环节会把业务数据发给${where} ${state.defaultModelName || state.defaultModelId}，上送上限 ${sensitivityShort(state.sensitivityLevel)}，${border}。S2 需在这里逐模型显式放开。`
})

/** 语气只由「数据落到哪儿」决定，让最该被看见的那一档自然带出色 */
const egressTone = computed(() => (capState.value !== 'live' ? 'none' : endpointTone(settings.value?.endpointType)))

const initFormData = (): AiModel => ({
  modelName: '',
  provider: 'openaiCompatible',
  endpointType: 0,
  baseUrl: '',
  modelId: '',
  apiKey: '',
  capability: 'chat',
  supportsJsonMode: 0,
  sensitivityLevel: 1,
  // 留空即不限制：思考模型要先花一段预算写思维链才开始写正文，写死 1024 会把正文吃成空
  maxTokens: undefined,
  timeoutMs: 0,
  priority: 100,
  status: '1',
  remark: '',
  hasApiKey: false
})

/** 含 `//` 的字面量写在模板属性里会让 vue-tsc 3.3 之后整段的 v-model 类型推断错位，只能从脚本侧绑定 */
const baseUrlExample = 'http://127.0.0.1:11434/v1'

const formData = reactive<AiModel>(initFormData())
const capabilities = ref<string[]>(['chat'])
/** 默认收起：分级、能力与超时是给少数场景留的 */
const advancedPanels = ref<string[]>([])
const nameTouched = ref(false)
const testFeedback = ref('')

watch(
  () => formData.modelId,
  (value) => {
    if (!nameTouched.value) {
      formData.modelName = value
    }
  }
)

const formRules: FormRules = {
  modelName: [{ required: true, message: '请输入展示名', trigger: 'blur' }],
  endpointType: [{ required: true, message: '请选择接入类型', trigger: 'change' }],
  baseUrl: [
    { required: true, message: '请输入模型基址', trigger: 'blur' },
    { pattern: /^https?:\/\/\S+$/, message: '基址需以 http:// 或 https:// 开头', trigger: 'blur' }
  ],
  modelId: [{ required: true, message: '请输入模型标识', trigger: 'blur' }]
}

const llmOn = (code: string) => !disabledTasks.value.includes(code)

const taskRowClass = ({ row }: { row: AiTaskState }) => (row.llmUsable ? '' : 'rule-only-row')

const taskTone = (row: AiTaskState) => {
  if (!row.llmUsable) {
    return 'none'
  }
  if (row.ready) {
    return 'ok'
  }
  return row.reason === 'AI_DISABLED' || row.reason === 'TASK_DISABLED' ? 'none' : 'warn'
}

const taskText = (row: AiTaskState) => {
  if (!row.llmUsable) {
    return '纯规则'
  }
  if (row.ready) {
    return '可调用'
  }
  const MAP: Record<string, string> = {
    AI_DISABLED: '总开关关闭',
    TASK_DISABLED: '本环节已关',
    NO_MODEL: '无可用模型',
    CREDENTIAL: '密钥口令缺失'
  }
  return MAP[row.reason] || '不可用'
}

const endpointText = (type?: number) => ['本地/内网', '国内云', '海外云'][type ?? 0]
/** 出口颜色说的是「数据离企业网络有多远」，读数条、环节表与模型表共用这一档 */
const endpointTone = (type?: number) => ['ok', 'warn', 'bad'][type ?? 0]
const sensitivityText = (level?: number) => (level === 2 ? 'S2 商业敏感' : 'S1 内部')
const sensitivityShort = (level?: number) => (level === 2 ? 'S2' : level === 1 ? 'S1' : '—')
const capabilityList = (capability?: string) =>
  (capability || '')
    .split(',')
    .map((item) => item.trim())
    .filter(Boolean)
const capabilityText = (capability?: string) => capabilityList(capability).join(' · ')

const testLabel = (status?: number) => ({ 1: '通过', 2: '失败' } as Record<number, string>)[status ?? 0] || '未测试'
const testTone = (status?: number) => (status === 1 ? 'ok' : status === 2 ? 'bad' : 'none')
const testTip = (row: AiModel) =>
  `${formatDateTimeMinute(row.lastTestTime)}${row.lastTestMsg ? ` · ${row.lastTestMsg}` : ''}`

const fetchSettings = async () => {
  loading.value = true
  try {
    settings.value = await aiApi.getSettings()
    disabledTasks.value = settings.value?.llmDisabledTasks || []
  } catch {
    // 失败提示由 request 拦截器统一弹出，页面不重复 toast；下方各接口的空 catch 同理
  } finally {
    loading.value = false
  }
}

const fetchModels = async () => {
  modelLoading.value = true
  try {
    const params: Record<string, unknown> = { ...pageParam }
    if (filter.keyword) params.keyword = filter.keyword
    if (filter.status) params.status = filter.status
    const res = (await aiApi.getModelList(params)) as PageResult<AiModel> | null
    models.value = res?.records || []
    total.value = res?.total || 0
  } catch {
  } finally {
    modelLoading.value = false
  }
}

const fetchAll = () => {
  fetchSettings()
  fetchModels()
}

const saveSwitches = async (enabledFlag: string, nextTasks: string[]) => {
  settings.value = await aiApi.saveSettings({ enabled: enabledFlag, llmDisabledTasks: nextTasks })
  disabledTasks.value = settings.value?.llmDisabledTasks || []
}

/** 两个开关都是受控组件：保存失败时 settings.value 没被覆盖，Element Plus 会按 model-value 自己复位 */
const handleGlobalChange = async (value: string | number | boolean) => {
  const next = value ? '1' : '0'
  savingGlobal.value = true
  try {
    await saveSwitches(next, disabledTasks.value)
    ElMessage.success(next === '1' ? 'AI 已开启' : 'AI 已关闭，不再调用模型')
  } catch {
  } finally {
    savingGlobal.value = false
  }
}

const handleTaskChange = async (code: string, checked: boolean) => {
  const next = checked
    ? disabledTasks.value.filter((item) => item !== code)
    : [...disabledTasks.value, code]
  savingTasks.value = true
  try {
    await saveSwitches(settings.value?.enabled ? '1' : '0', next)
    ElMessage.success(checked ? `${labelOf(code)} 已恢复调用模型` : `${labelOf(code)} 已改为只出规则结果`)
  } catch {
  } finally {
    savingTasks.value = false
  }
}

const labelOf = (code: string) => tasks.value.find((task) => task.code === code)?.label || code

const handleSearch = () => {
  pageParam.pageNum = 1
  fetchModels()
}

const handleSizeChange = (size: number) => {
  pageParam.pageSize = size
  pageParam.pageNum = 1
  fetchModels()
}

const showDialog = (row?: AiModel) => {
  Object.assign(formData, initFormData())
  capabilities.value = ['chat']
  advancedPanels.value = []
  testFeedback.value = ''
  if (row) {
    isEdit.value = true
    Object.assign(formData, { ...row, apiKey: '' })
    capabilities.value = capabilityList(row.capability)
    // 已经起过名就别再被标识改动顶掉
    nameTouched.value = true
  } else {
    isEdit.value = false
    nameTouched.value = false
  }
  dialogVisible.value = true
}

/** 保存与检测合成一步：连通没过就留着弹窗给原因，不让管理员去列表里找刚建的那一行 */
const handleSubmit = async () => {
  if (!formRef.value) return
  await formRef.value.validate(async (valid) => {
    if (!valid) return
    submitLoading.value = true
    testFeedback.value = ''
    try {
      const payload: AiModel = {
        ...formData,
        provider: formData.provider || 'openaiCompatible',
        capability: capabilities.value.join(','),
        // 留空即「不变更」，服务端按密文列是否回写判断，前端不猜旧值
        apiKey: formData.apiKey?.trim() || undefined
      }
      let savedId: number
      if (isEdit.value) {
        await aiApi.updateModel(payload)
        savedId = formData.id!
      } else {
        savedId = await aiApi.saveModel(payload)
      }
      const result = await aiApi.testModel(savedId)
      if (result?.lastTestStatus === 1) {
        ElMessage.success('已保存并通过连通测试，在列表点「启用」即可使用')
        dialogVisible.value = false
      } else {
        testFeedback.value = result?.lastTestMsg || '连接未通过，可核对基址与密钥后再点一次'
      }
    } catch {
    } finally {
      fetchAll()
      submitLoading.value = false
    }
  })
}

const handleToggleStatus = async (row: AiModel) => {
  const next = row.status === '0' ? '1' : '0'
  try {
    await aiApi.toggleModelStatus(row.id!, next)
    ElMessage.success(next === '0' ? '模型已启用' : '模型已停用')
    fetchAll()
  } catch {
    // 启用被拒只有两种：未通过连通测试、云端模型缺密钥，都由拦截器给出原文
  }
}

const handleSetDefault = async (row: AiModel) => {
  try {
    await aiApi.setDefaultModel(row.id!)
    ElMessage.success(`已把 ${row.modelName} 设为默认，仅替换能力相同的模型`)
    fetchAll()
  } catch {
  }
}

const handleTest = async (row: AiModel) => {
  testingId.value = row.id!
  try {
    const result = await aiApi.testModel(row.id!)
    if (result?.lastTestStatus === 1) {
      ElMessage.success(result.lastTestMsg || '连通测试通过')
    } else {
      ElMessage.warning(result?.lastTestMsg || '连通测试未通过')
    }
    fetchAll()
  } catch {
  } finally {
    testingId.value = null
  }
}

const handleDelete = (row: AiModel) => {
  ElMessageBox.confirm(`确认删除模型【${row.modelName}】吗？`, '警告', { type: 'warning' })
    .then(async () => {
      try {
        await aiApi.deleteModel(row.id!)
        ElMessage.success('模型已删除')
        fetchAll()
      } catch {
      }
    })
    .catch(() => {})
}

onMounted(() => {
  fetchAll()
})
</script>

<style scoped lang="scss">
$mono: 'JetBrains Mono', 'SFMono-Regular', Consolas, 'Liberation Mono', monospace;
$ink: #1b2233;
$sub: #5c6679;
$faint: #8a94a6;
$brand: #006be6;
$amber: #f79009;
$ok: #0f9b5c;
$ok-soft: #e7f8f1;
$warn: #b96a06;
$warn-soft: #fef4e6;
$bad: #c62f24;
$bad-soft: #feedec;
$neutral-soft: #f1f3f6;

/* 状态位用自绘 chip 而不是 el-tag：三处状态要和读数条共用同一档色值，el-tag 的预设 type 对不上 */
.chip {
  display: inline-block;
  padding: 1px 7px;
  font-size: 12px;
  line-height: 18px;
  border-radius: 4px;
  white-space: nowrap;
  background: $neutral-soft;
  color: $sub;
}

.chip--ok {
  background: $ok-soft;
  color: $ok;
}

.chip--warn {
  background: $warn-soft;
  color: $warn;
}

.chip--bad {
  background: $bad-soft;
  color: $bad;
}

.chip--brand {
  background: #e8f2fd;
  color: $brand;
}

.chip--none {
  color: $faint;
}

.gate {
  display: flex;
  align-items: center;
  gap: 10px;
}

.gate-label {
  font-size: 13px;
  color: $sub;
}

.readout {
  display: flex;
  align-items: stretch;
  gap: 12px;
  padding: 2px 0 0;
}

.stage {
  position: relative;
  flex: 1 1 0;
  min-width: 128px;
  padding-left: 12px;

  &::before {
    content: '';
    position: absolute;
    left: 0;
    top: 2px;
    bottom: 2px;
    width: 3px;
    border-radius: 2px;
    background: #e4e7ee;
  }
}

.stage.live::before {
  background: $brand;
}

.stage.stop::before {
  background: $amber;
}

.stage.stop .v {
  color: $warn;
}

.stage.idle {
  opacity: 0.6;
}

.k {
  display: block;
  font-size: 12px;
  color: $faint;
}

.v {
  display: block;
  margin-top: 3px;
  font-family: $mono;
  font-size: 16px;
  font-weight: 600;
  line-height: 1.25;
  color: $ink;
  font-variant-numeric: tabular-nums;

  em {
    margin-left: 1px;
    font-size: 12px;
    font-style: normal;
    font-weight: 400;
    color: $faint;
  }
}

.n {
  display: block;
  margin-top: 3px;
  font-size: 12px;
  line-height: 1.45;
  color: $faint;
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}

.n--code {
  font-family: $mono;
  letter-spacing: -0.2px;
}

.link {
  flex: 0 0 22px;
  position: relative;
  align-self: center;
  height: 1px;
  background: #e4e7ee;

  &.is-live {
    background: #99c9f5;
  }
}

/* 只有一条动效：数据确实会流出去时，连线上的高光才走起来 */
.readout.flowing .link.is-live::after {
  content: '';
  position: absolute;
  inset: -1px 0;
  background: linear-gradient(90deg, rgba($brand, 0), rgba($brand, 0.8), rgba($brand, 0));
  animation: egress-flow 2.6s linear infinite;
}

@keyframes egress-flow {
  0% {
    transform: translateX(-100%);
  }

  100% {
    transform: translateX(100%);
  }
}

@media (prefers-reduced-motion: reduce) {
  .readout.flowing .link.is-live::after {
    display: none;
  }
}

@media (max-width: 900px) {
  .readout {
    display: grid;
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 14px;
  }

  .link {
    display: none;
  }
}

.verdict {
  margin: 16px 0 0;
  padding: 10px 12px;
  font-size: 13px;
  line-height: 1.65;
  color: $sub;
  background: #fafbfc;
  border-left: 3px solid #cfd5e0;
  border-radius: 0 6px 6px 0;
}

.verdict--warn {
  border-left-color: $amber;
  background: #fffbf4;
}

.verdict--bad {
  border-left-color: #f04438;
  background: #fff8f7;
}

.verdict--ok {
  border-left-color: #12b76a;
}

.state-alert {
  margin-bottom: 16px;
}

.task-card {
  margin-top: 16px;
}

.task-name {
  font-size: 13px;
  color: $ink;
}

.task-code,
.cell-sub {
  font-family: $mono;
  font-size: 12px;
  color: $faint;
}

.cell-sub {
  display: block;
}

.switch-none {
  color: #c3c9d4;
}

.cause-cell {
  display: flex;
  align-items: flex-start;
  gap: 8px;
}

.cause-cell .chip {
  flex: 0 0 auto;
  margin-top: 1px;
}

.cause-msg {
  font-size: 13px;
  line-height: 1.6;
  color: $sub;
}

.model-toolbar {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 16px 20px;
}

.toolbar-add {
  margin-left: auto;
}

.cell-main {
  font-size: 13px;
  color: $ink;
}

.cell-main .chip {
  margin-left: 6px;
}

.cell-tech + .chip {
  margin-left: 6px;
}

.inline-chip-row {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;

  .chip {
    flex: 0 0 auto;
  }
}

.test-msg,
.cell-url {
  min-width: 0;
  font-size: 12px;
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}

.test-msg {
  color: $faint;
}

.cell-url {
  font-family: $mono;
  color: $sub;
}

.cell-tech {
  font-family: $mono;
  font-size: 12px;
  color: $sub;
}

.cell-text {
  font-size: 13px;
  color: $sub;

  &.strong {
    font-weight: 600;
    color: $warn;
  }
}

.empty-hint {
  margin: 0;
  padding: 10px 0 26px;
  font-size: 13px;
  line-height: 1.6;
  color: $faint;
}

.form-tip {
  margin: 4px 0 0;
  font-size: 12px;
  line-height: 1.5;
  color: $faint;
}

.quick-guide {
  margin: 0 0 14px;
  padding: 8px 12px;
  font-size: 12px;
  line-height: 1.6;
  color: $sub;
  background: #f5f7fa;
  border-radius: 4px;
}

.test-feedback {
  margin-bottom: 14px;
}

.advanced-box {
  margin-top: 4px;
  border-top: none;
}

.advanced-box :deep(.el-collapse-item__content) {
  padding-bottom: 4px;
}

.pagination-bar {
  display: flex;
  justify-content: flex-end;
  padding: 14px 20px;
}

:deep(.rule-only-row) {
  background: #fafbfc;
}
</style>
