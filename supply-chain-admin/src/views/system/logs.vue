  <template>
    <div class="logs-page">
      <PageHeader title="操作日志" description="系统关键业务及管理操作的全程留痕与审计记录" />

      <ContentCard>
        <FilterBar>
          <el-select v-model="filter.source" placeholder="操作来源" clearable style="width:140px">
            <el-option label="管理后台" value="admin">
              <el-tag type="primary" size="small">管理后台</el-tag>
            </el-option>
            <el-option label="门店小程序" value="store">
              <el-tag type="success" size="small">门店小程序</el-tag>
            </el-option>
            <el-option label="供应商小程序" value="supplier">
              <el-tag type="warning" size="small">供应商小程序</el-tag>
            </el-option>
          </el-select>
          <el-select v-model="filter.module" placeholder="操作模块" clearable style="width:140px">
            <el-option label="用户管理" value="用户管理" />
            <el-option label="角色管理" value="角色管理" />
            <el-option label="菜单管理" value="菜单管理" />
            <el-option label="门店管理" value="门店管理" />
            <el-option label="供应商管理" value="供应商管理" />
            <el-option label="商品管理" value="商品管理" />
            <el-option label="要货审核" value="要货审核" />
            <el-option label="询价管理" value="询价管理" />
            <el-option label="采购管理" value="采购管理" />
            <el-option label="门店要货" value="门店要货" />
            <el-option label="门店收货" value="门店收货" />
            <el-option label="门店异常" value="门店异常" />
            <el-option label="供应商报价" value="供应商报价" />
            <el-option label="供应商履约" value="供应商履约" />
            <el-option label="供应商异常" value="供应商异常" />
            <el-option label="异常管理" value="异常管理" />
            <el-option label="认证管理" value="认证管理" />
            <el-option label="系统" value="系统" />
            <el-option label="消息管理" value="消息管理" />
            <el-option label="通知配置" value="通知配置" />
            <el-option label="文件配置" value="文件配置" />
            <el-option label="文件管理" value="文件管理" />
          </el-select>
          <el-select v-model="filter.operationType" placeholder="操作类型" clearable style="width:120px">
            <el-option label="登录" value="登录" />
            <el-option label="登出" value="登出" />
            <el-option label="新增" value="新增" />
            <el-option label="修改" value="修改" />
            <el-option label="删除" value="删除" />
            <el-option label="审核" value="审核" />
            <el-option label="下单" value="下单" />
            <el-option label="配货" value="配货" />
            <el-option label="发货" value="发货" />
            <el-option label="收货" value="收货" />
            <el-option label="状态切换" value="状态切换" />
            <el-option label="权限分配" value="权限分配" />
            <el-option label="密码重置" value="密码重置" />
            <el-option label="密码修改" value="密码修改" />
            <el-option label="提交报价" value="提交报价" />
            <el-option label="异常标记" value="异常标记" />
            <el-option label="异常提交" value="异常提交" />
            <el-option label="处理" value="处理" />
            <el-option label="响应" value="响应" />
            <el-option label="发送" value="发送" />
            <el-option label="批量发送" value="批量发送" />
            <el-option label="发送通知" value="发送通知" />
            <el-option label="设为主配置" value="设为主配置" />
          </el-select>
          <el-input v-model="filter.operator" placeholder="操作人" clearable style="width:120px" @keyup.enter="handleSearch" />
          <el-date-picker
            v-model="filter.dateRange"
            type="datetimerange"
            range-separator="至"
            start-placeholder="开始时间"
            end-placeholder="结束时间"
            style="max-width:320px"
            format="YYYY-MM-DD HH:mm"
            value-format="YYYY-MM-DD HH:mm:ss"
          />
          <template #extra>
            <el-button type="primary" :loading="loading" @click="handleSearch">查询</el-button>
            <el-button @click="resetFilter">重置</el-button>
          </template>
        </FilterBar>

        <el-table :data="tableData" border stripe v-loading="loading" highlight-current-row>
          <el-table-column type="index" label="序号" width="60" align="center" />
          <el-table-column prop="source" label="操作来源" width="130" align="center">
            <template #default="{ row }">
              <el-tag v-if="row.source === 'admin'" type="primary" size="small" effect="plain">管理后台</el-tag>
              <el-tag v-else-if="row.source === 'store'" type="success" size="small" effect="plain">门店小程序</el-tag>
              <el-tag v-else-if="row.source === 'supplier'" type="warning" size="small" effect="plain">供应商小程序</el-tag>
              <el-tag v-else type="info" size="small" effect="plain">{{ getSourceText(row.source) }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="operatorName" label="操作人" width="120" />
          <el-table-column prop="operationType" label="操作类型" width="110" align="center">
            <template #default="{ row }">
              <el-tag :type="getTypeTag(row.operationType)" size="small" effect="plain">
                {{ row.operationType }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="module" label="操作模块" width="140" />
          <el-table-column prop="operationContent" label="操作内容" min-width="300" show-overflow-tooltip />
          <el-table-column prop="ip" label="IP地址" width="140" align="center" />
          <el-table-column label="结果" width="80" align="center">
            <template #default="{ row }">
              <el-tag :type="row.result === '0' ? 'success' : 'danger'" size="small">
                {{ row.result === '0' ? '成功' : '失败' }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="operationTime" label="操作时间" width="170" align="center" />
          <el-table-column label="操作" width="80" fixed="right" align="center">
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
      </ContentCard>

      <el-dialog v-model="detailVisible" title="日志详情" width="800px" destroy-on-close>
        <el-descriptions :column="1" border class="log-detail">
          <el-descriptions-item label="操作来源">
            <el-tag v-if="currentLog.source === 'admin'" type="primary" size="small">管理后台</el-tag>
            <el-tag v-else-if="currentLog.source === 'store'" type="success" size="small">门店小程序</el-tag>
            <el-tag v-else-if="currentLog.source === 'supplier'" type="warning" size="small">供应商小程序</el-tag>
            <el-tag v-else type="info" size="small">{{ getSourceText(currentLog.source) }}</el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="操作人">{{ currentLog.operatorName }}</el-descriptions-item>
          <el-descriptions-item label="操作类型">
            <el-tag :type="getTypeTag(currentLog.operationType)" size="small">{{ currentLog.operationType }}</el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="操作模块">{{ currentLog.module }}</el-descriptions-item>
          <el-descriptions-item label="操作结果">
            <el-tag :type="currentLog.result === '0' ? 'success' : 'danger'" size="small">
              {{ currentLog.result === '0' ? '成功' : '失败' }}
            </el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="IP地址">{{ currentLog.ip }}</el-descriptions-item>
          <el-descriptions-item label="关联业务ID">{{ currentLog.businessId || '-' }}</el-descriptions-item>
          <el-descriptions-item label="操作时间">{{ formatTime(currentLog.operationTime) }}</el-descriptions-item>
          <el-descriptions-item label="操作内容" :span="1">
            <div style="white-space: pre-wrap; word-break: break-all;">
              {{ currentLog.operationContent || '-' }}
            </div>
          </el-descriptions-item>
        </el-descriptions>
      </el-dialog>
    </div>
  </template>

  <script setup lang="ts">
  /**
   * 操作日志页：系统关键业务与管理操作的全链路留痕审计。
   * 支持按来源、模块、操作类型、操作人与时间范围组合筛选，并可查看日志详情。
   * 数据来源：logApi.getList。
   */
  import { ref, reactive, onMounted } from 'vue'
  import { ElMessage } from 'element-plus'
  import { logApi } from '@/api'
  import PageHeader from '@/components/PageHeader.vue'
  import ContentCard from '@/components/ContentCard.vue'
  import FilterBar from '@/components/FilterBar.vue'

  /** el-tag 支持的语义色 */
  type TagType = 'success' | 'warning' | 'info' | 'danger' | 'primary'

  interface SysLog {
    id?: number
    operatorId?: number
    operatorName: string
    operationType: string
    operationContent: string  // 操作内容
    module: string
    businessId?: number
    ip: string
    source?: string  // admin-管理后台, store-门店小程序, supplier-供应商小程序
    operationTime?: string  // 操作时间
    result: string  // 0-成功 1-失败
  }

  /** 操作日志查询参数 */
  interface LogQuery {
    pageNum: number
    pageSize: number
    source?: string
    module?: string
    operationType?: string
    operator?: string
    startTime?: string
    endTime?: string
  }

  /** 分页响应 */
  interface PageResult<T> {
    records?: T[]
    total?: number
  }

  const loading = ref(false)
  const detailVisible = ref(false)
  const total = ref(0)

  const pageParam = reactive({
    pageNum: 1,
    pageSize: 10
  })

  const filter = reactive({
    source: '',
    module: '',
    operationType: '',
    operator: '',
    dateRange: [] as string[]
  })

  const initLog = (): SysLog => ({
    operatorName: '',
    operationType: '',
    operationContent: '',
    module: '',
    ip: '',
    result: '0'
  })

  const currentLog = reactive<SysLog>(initLog())
  const tableData = ref<SysLog[]>([])

  /** 操作类型 → 标签语义色（el-tag 仅接受 TagType 中的取值） */
  const OPERATION_TYPE_TAGS: Record<string, TagType> = {
    '登录': 'info',
    '登出': 'info',
    '新增': 'success',
    '修改': 'warning',
    '删除': 'danger',
    '审核': 'primary',
    '下单': 'primary',
    '配货': 'warning',
    '发货': 'warning',
    '收货': 'success',
    '状态切换': 'info',
    '权限分配': 'primary',
    '密码重置': 'warning',
    '密码修改': 'warning',
    '提交报价': 'success',
    '异常标记': 'danger',
    '异常提交': 'danger',
    '处理': 'primary',
    '响应': 'primary',
    '发送': 'info',
    '批量发送': 'info',
    '发送通知': 'info',
    '设为主配置': 'success'
  }

  /** 操作类型 → 标签语义色（未匹配默认无样式） */
  const getTypeTag = (type?: string): TagType => OPERATION_TYPE_TAGS[type || ''] || 'info'

  /** 操作来源编码 → 中文文案 */
  const SOURCE_LABELS: Record<string, string> = {
    'admin': '管理后台',
    'store': '门店小程序',
    'supplier': '供应商小程序'
  }

  /** 操作来源编码 → 中文文案（未知来源兜底） */
  const getSourceText = (source?: string) => SOURCE_LABELS[source || ''] || '未知'

  /** 格式化操作时间（后端已返回可读时间串，空值兜底） */
  const formatTime = (time?: string) => {
    if (!time) return '-'
    // 如果已经是格式化好的字符串，直接返回
    return time
  }

  /** 组合筛选与分页条件拉取操作日志 */
  const fetchData = async () => {
    loading.value = true
    try {
      const params: LogQuery = { ...pageParam }
      if (filter.source) params.source = filter.source
      if (filter.module) params.module = filter.module
      if (filter.operationType) params.operationType = filter.operationType
      if (filter.operator) params.operator = filter.operator
      if (filter.dateRange && filter.dateRange.length === 2) {
        params.startTime = filter.dateRange[0]
        params.endTime = filter.dateRange[1]
      }
      const res = (await logApi.getList(params)) as PageResult<SysLog> | null
      tableData.value = res?.records || []
      total.value = res?.total || 0
    } catch {
      tableData.value = []
    } finally {
      loading.value = false
    }
  }

  /** 查询按钮统一把页码归到第一页 */
  const handleSearch = () => {
    pageParam.pageNum = 1
    fetchData()
  }

  /** 翻页：按所选页码重新拉取 */
  const handlePageChange = (page: number) => {
    pageParam.pageNum = page
    fetchData()
  }

  /** 改变每页条数：回到第一页重新拉取 */
  const handleSizeChange = (size: number) => {
    pageParam.pageSize = size
    pageParam.pageNum = 1
    fetchData()
  }

  /** 重置筛选条件并重新查询 */
  const resetFilter = () => {
    Object.assign(filter, { source: '', module: '', operationType: '', operator: '', dateRange: [] })
    pageParam.pageNum = 1
    fetchData()
  }

  /** 打开日志详情弹窗并回填当前行 */
  const showDetail = (row: SysLog) => {
    Object.assign(currentLog, row)
    detailVisible.value = true
  }

  onMounted(() => {
    fetchData()
  })
  </script>

  <style scoped lang="scss">
  // 日志详情弹窗样式
  :deep(.log-detail) {
    .el-descriptions__label {
      width: 120px !important;
      min-width: 120px !important;
      font-weight: 600;
    }
  }
  </style>