<template>
  <div class="message-management">
    <PageHeader title="消息管理" description="管理系统消息通知" />

    <ContentCard>
      <!-- 筛选与操作 -->
      <FilterBar>
        <el-input v-model="notificationFilter.keyword" placeholder="标题/内容" style="width:220px" clearable @keyup.enter="resetAndFetch" />
        <el-select v-model="notificationFilter.readStatus" placeholder="状态" style="width:130px" clearable>
          <el-option label="全部" value="" />
          <el-option
              v-for="item in getDictItems('read_status')"
              :key="item.itemCode"
              :label="item.itemLabel"
              :value="item.itemValue"
          />
        </el-select>
        <el-select v-model="notificationFilter.notifyType" placeholder="通知类型" style="width:150px" clearable>
          <el-option label="全部" value="" />
          <!-- 站内通知按业务分类落码（purchase_request/wms_inbound…），筛选项必须取 notify_type，
               原先取的是通知配置的 business/warning/system，选任何值都筛不出数据 -->
          <el-option
              v-for="item in notifyTypeOptions"
              :key="item.itemValue"
              :label="item.itemLabel"
              :value="item.itemValue"
          />
        </el-select>
        <template #extra>
          <el-button type="primary" @click="resetAndFetch">查询</el-button>
          <el-button @click="resetNotificationFilter">重置</el-button>
          <!-- 按消息 id 标记已读，读过的消息不再计入未读 -->
          <el-button @click="handleMarkAllRead" :loading="markingAll">全部标记已读</el-button>
          <el-button v-permission="'system:message:send'" type="success" @click="showSendDialog()">发送通知</el-button>
        </template>
      </FilterBar>

      <!-- 通知列表 -->
      <el-table :data="notificationList" border stripe v-loading="notificationLoading" @row-click="handleNotificationClick">
        <el-table-column type="index" label="序号" width="60" align="center" />
        <el-table-column prop="title" label="标题" min-width="200" />
        <el-table-column prop="content" label="内容" min-width="300">
          <template #default="{ row }">
            <span class="content-text">{{ row.content }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="notifyType" label="通知类型" width="120">
          <template #default="{ row }">
            <el-tag size="small">{{ getDictLabel('notify_type', row.notifyType) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="notifyCode" label="通知编码" min-width="200" />
        <el-table-column label="接收人" width="180">
          <template #default="{ row }">
            <div v-if="row.receiverName" class="receiver-info">
              <span class="receiver-name">{{ row.receiverName }}</span>
              <span v-if="row.receiverAccount" class="receiver-account">{{ row.receiverAccount }}</span>
            </div>
            <span v-else class="receiver-unknown">{{  getDictLabel('receiver_type', row.receiverType)  }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="isRead" label="状态" width="100" align="center">
          <template #default="{ row }">
            <el-tag :type="row.isRead === '0' ? 'warning' : 'success'" size="small">
              {{ getDictLabel('read_status', row.isRead) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="createTime" label="创建时间" width="180" align="center">
          <template #default="{ row }">
            {{ formatTime(row.createTime) }}
          </template>
        </el-table-column>
      </el-table>
      <el-empty v-if="!notificationLoading && notificationList.length === 0" description="暂无通知" />

      <!-- 分页始终显示，筛空后仍能改页码 -->
      <div class="pagination-bar">
        <el-pagination
          v-model:current-page="notificationPage.pageNum"
          v-model:page-size="notificationPage.pageSize"
          :total="notificationTotal"
          layout="total, sizes, prev, pager, next"
          @size-change="handleSizeChange"
          @current-change="fetchNotificationList"
        />
      </div>
    </ContentCard>

    <!-- 发送通知弹窗 -->
    <el-dialog v-model="sendDialogVisible" title="发送通知" width="800px" destroy-on-close class="send-notification-dialog">
      <el-form ref="sendFormRef" :model="sendForm" :rules="sendFormRules" label-width="100px">
        <!-- 通知基本信息 -->
        <div class="form-section">
          <div class="section-title">
            <el-icon><Bell /></el-icon>
            <span>基本信息</span>
          </div>
          
          <el-form-item label="通知标题" prop="title" required>
            <el-input 
              v-model="sendForm.title" 
              placeholder="请输入通知标题，建议简洁明了" 
              maxlength="100"
              show-word-limit
            />
          </el-form-item>

          <el-form-item label="通知类型" prop="notifyCode" required>
            <el-select 
              v-model="sendForm.notifyCode" 
              placeholder="请选择通知类型" 
              style="width: 100%"
              :loading="noticeConfigLoading"
              @visible-change="handleSelectVisibleChange"
            >
              <el-option
                  v-for="item in noticeConfigList"
                  :key="item.noticeCode"
                  :label="item.noticeName"
                  :value="item.noticeCode"
              >
                <div class="notice-option">
                  <span>{{ item.noticeName }}</span>
                  <span class="option-code">{{ item.noticeCode }}</span>
                </div>
              </el-option>
              
              <!-- 加载更多提示 -->
              <div v-if="noticeConfigHasMore && !noticeConfigLoading" class="load-more-trigger" @click="handleScrollLoadMore">
                <el-icon><ArrowDown /></el-icon>
                <span>点击加载更多</span>
              </div>
              <div v-if="!noticeConfigHasMore && noticeConfigList.length > 0" class="no-more-tip">
                已加载全部配置
              </div>
            </el-select>
            <div class="input-tip">
              <el-icon><InfoFilled /></el-icon>
              <span>选择后将使用对应的通知配置（发送渠道、启用状态等）</span>
            </div>
          </el-form-item>
        </div>

        <!-- 接收范围 -->
        <div class="form-section">
          <div class="section-title">
            <el-icon><User /></el-icon>
            <span>接收范围</span>
          </div>
          
          <el-form-item label="接收对象" required>
            <el-radio-group v-model="sendForm.receiverType" class="receiver-type-group">
              <el-radio-button value="all">
                <el-icon><UserFilled /></el-icon>
                全部用户
              </el-radio-button>
              <el-radio-button 
                v-for="item in getDictItems('receiver_type')"
                :key="item.itemCode"
                :value="item.itemValue"
              >
                {{ item.itemLabel }}
              </el-radio-button>
            </el-radio-group>
          </el-form-item>

          <!-- 动态显示接收者配置 -->
          <el-alert
            v-if="sendForm.receiverType === 'all'"
            title="将发送给所有门店账号和供应商账号"
            type="info"
            :closable="false"
            show-icon
            class="receiver-tip"
          />

          <el-form-item 
            v-if="sendForm.receiverType !== 'all'" 
            label="选择接收者" 
            prop="receiverIds"
            :rules="[{ required: true, message: '请选择接收者', trigger: 'change' }]"
          >
            <!-- 门店账号选择 -->
            <template v-if="sendForm.receiverType === '0'">
              <RemoteSelect
                v-model="selectedStoreId"
                :fetch-data="fetchStores"
                label-key="storeName"
                value-key="id"
                placeholder="先选择门店，再选择账号"
                style="width: 100%; margin-bottom: 10px"
                @change="onStoreChange"
              />
              <el-select
                v-model="sendForm.receiverIds"
                multiple filterable
                placeholder="选择门店账号（可多选）"
                :loading="accountLoading"
                style="width: 100%"
              >
                <el-option v-for="a in storeAccountOptions" :key="a.id" :label="`${a.contactName || a.username}（${a.phone || '-'}）`" :value="a.id" />
              </el-select>
            </template>
            <!-- 供应商选择 -->
            <template v-else-if="sendForm.receiverType === '1'">
              <RemoteSelect
                v-model="sendForm.receiverIds"
                :fetch-data="fetchSuppliers"
                label-key="supplierName"
                value-key="id"
                placeholder="输入供应商名称搜索（可多选）"
                :multiple="true"
              />
            </template>
            <!-- 管理员选择 -->
            <template v-else-if="sendForm.receiverType === '2'">
              <RemoteSelect
                v-model="sendForm.receiverIds"
                :fetch-data="fetchAdmins"
                label-key="realName"
                value-key="id"
                placeholder="输入用户名搜索（可多选）"
                :multiple="true"
              />
            </template>
            <div class="input-tip">
              <el-icon><InfoFilled /></el-icon>
              <span>选择接收者，支持滚动加载更多</span>
            </div>
          </el-form-item>
        </div>

        <!-- 通知内容 -->
        <div class="form-section">
          <div class="section-title">
            <el-icon><Document /></el-icon>
            <span>通知内容</span>
          </div>
          
          <el-form-item label="详细内容" prop="content" required>
            <el-input 
              v-model="sendForm.content" 
              type="textarea" 
              :rows="6" 
              placeholder="请输入通知详细内容...\n\n支持换行显示，建议分段描述，让用户更容易理解"
              maxlength="500"
              show-word-limit
              class="content-textarea"
            />
            <div class="content-tip">
              <el-icon><InfoFilled /></el-icon>
              <span>提示：清晰的内容描述有助于接收者快速理解通知意图</span>
            </div>
          </el-form-item>
        </div>

        <!-- 预览区域 -->
        <div class="form-section" v-if="sendForm.title || sendForm.content">
          <div class="section-title">
            <el-icon><View /></el-icon>
            <span>消息预览</span>
          </div>
          <div class="preview-card">
            <div class="preview-header">
              <el-tag size="small" :type="getTypeTagTypeByCode(sendForm.notifyCode)">
                {{ getNoticeNameByCode(sendForm.notifyCode) }}
              </el-tag>
              <span class="preview-title">{{ sendForm.title || '未填写标题' }}</span>
            </div>
            <div class="preview-content">
              {{ sendForm.content || '未填写内容' }}
            </div>
            <div class="preview-footer">
              <el-icon><Clock /></el-icon>
              <span>预计发送时间：{{ formatTime(new Date().toISOString()) }}</span>
            </div>
          </div>
        </div>
      </el-form>
      
      <template #footer>
        <div class="dialog-footer">
          <el-button @click="handleCancel">取消</el-button>
          <el-button @click="resetSendForm">重置表单</el-button>
          <el-button type="primary" :loading="sendLoading" @click="handleSendNotification">
            <el-icon><Promotion /></el-icon>
            立即发送
          </el-button>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, onMounted, computed } from 'vue'
import { ElMessage, FormInstance, FormRules, ElMessageBox } from 'element-plus'
import { systemApi, storeApi, storeAccountApi, supplierApi } from '@/api'
import PageHeader from '@/components/PageHeader.vue'
import ContentCard from '@/components/ContentCard.vue'
import FilterBar from '@/components/FilterBar.vue'
import RemoteSelect from '@/components/RemoteSelect.vue'
import { 
  Bell, 
  Document,
  User,
  UserFilled,
  InfoFilled,
  View,
  Clock,
  Promotion,
  Setting,
  ArrowDown // 加载更多图标
} from '@element-plus/icons-vue'
import { useDict } from '@/utils/dict'
import type { PageResult } from '@/types'
import type { StatusTagType } from '@/utils/status'

const { getDictLabel, getDictItems, getBuiltinDictItems } = useDict()
import { useRouter } from 'vue-router'

const router = useRouter()

/** 通知列表行 */
interface NotificationRow {
  id: number
  title: string
  content: string
  notifyType: string
  notifyCode?: string
  receiverType?: string
  receiverName?: string
  receiverAccount?: string
  isRead: string
  createTime: string
}

/** 通知配置（发送通知下拉用） */
interface NoticeConfigRow {
  id: number
  noticeName: string
  noticeCode: string
  noticeType: string
  status: string
}

/** 门店账号选项 */
interface StoreAccountRow {
  id: number
  username: string
  contactName?: string
  phone?: string
}

/** RemoteSelect 远程查询参数 */
interface RemoteQuery {
  pageNum: number
  pageSize: number
  keyword: string
  [key: string]: unknown
}

/** RemoteSelect 选项：类型别名带隐式索引签名，可直接作为 Record<string, string | number> */
type StoreOption = { id: number; storeName: string }
type SupplierOption = { id: number; supplierName: string }
type AdminOption = { id: number; realName: string }

/** 通知类型筛选项：优先用后端字典 notify_type，分类为空时回落到内置文案，避免下拉只剩「全部」 */
const notifyTypeOptions = computed(() => {
  const items = getDictItems('notify_type')
  return items && items.length ? items : getBuiltinDictItems('notify_type')
})

// 通知列表
const notificationLoading = ref(false)
const notificationList = ref<NotificationRow[]>([])
const notificationTotal = ref(0)
const notificationPage = reactive({ pageNum: 1, pageSize: 10 })
const notificationFilter = reactive({ keyword: '', readStatus: '', notifyType: '' })

// 配置信息缓存
const configCache = ref<Map<string, NoticeConfigRow>>(new Map())

// 客户端过滤
// 发送通知
const sendDialogVisible = ref(false)
const sendFormRef = ref<FormInstance>()
const sendLoading = ref(false)
const noticeConfigLoading = ref(false) // 通知配置加载状态
const noticeConfigList = ref<NoticeConfigRow[]>([]) // 通知配置列表
const noticeConfigPage = reactive({ pageNum: 1, pageSize: 20, total: 0 }) // 分页参数
const noticeConfigHasMore = ref(true) // 是否还有更多数据

const sendForm = reactive({
  title: '',
  content: '',
  notifyCode: 'PURCHASE_REQUEST', // 默认使用要货审核
  receiverType: 'all',
  receiverIds: [] as number[]
})

// 接收者选择相关
const selectedStoreId = ref<number | null>(null)
const storeAccountOptions = ref<StoreAccountRow[]>([])
const accountLoading = ref(false)

const fetchStores = async (params: RemoteQuery) => {
  const res = await storeApi.getList({ keyword: params.keyword || undefined, status: 0, pageNum: params.pageNum, pageSize: params.pageSize }) as PageResult<StoreOption>
  return { records: res?.records || [], total: res?.total || 0 }
}

const fetchSuppliers = async (params: RemoteQuery) => {
  const res = await supplierApi.getList({ keyword: params.keyword || undefined, status: '0', pageNum: params.pageNum, pageSize: params.pageSize }) as PageResult<SupplierOption>
  return { records: res?.records || [], total: res?.total || 0 }
}

const fetchAdmins = async (params: RemoteQuery) => {
  const res = await systemApi.getUserList?.({ keyword: params.keyword || undefined, status: '0', pageNum: params.pageNum, pageSize: params.pageSize }) as PageResult<AdminOption>
  return { records: res?.records || [], total: res?.total || 0 }
}

const onStoreChange = async (storeId: number) => {
  sendForm.receiverIds = []
  storeAccountOptions.value = []
  if (!storeId) return
  accountLoading.value = true
  try {
    const res = await storeAccountApi.getList({ storeId, pageNum: 1, pageSize: 100 }) as PageResult<StoreAccountRow> | StoreAccountRow[]
    // 接口历史上存在直接返回数组的分支
    storeAccountOptions.value = Array.isArray(res) ? res : (res?.records || [])
  } finally { accountLoading.value = false }
}
const sendFormRules: FormRules = {
  title: [{ required: true, message: '请输入通知标题', trigger: 'blur' }],
  content: [{ required: true, message: '请输入通知内容', trigger: 'blur' }],
  notifyCode: [{ required: true, message: '请选择通知类型', trigger: 'change' }]
}

const formatTime = (time: string) => {
  if (!time) return ''
  const date = new Date(time)
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')} ${String(date.getHours()).padStart(2, '0')}:${String(date.getMinutes()).padStart(2, '0')}`
}

/**
 * 获取通知类型标签颜色
 */
const getTypeTagType = (type: string) => {
  const types: Record<string, StatusTagType> = {
    PURCHASE_REQUEST: 'warning',
    INQUIRY: 'primary',
    PURCHASE_ORDER: 'success',
    SYSTEM: 'info'
  }
  return types[type] || 'info'
}

// ==================== 配置关联功能 ====================

/**
 * 加载通知配置列表（用于发送通知下拉框）
 */
const loadNoticeConfigList = async (isLoadMore = false) => {
  // 如果没有更多数据，直接返回
  if (!noticeConfigHasMore.value && isLoadMore) return
  
  noticeConfigLoading.value = true
  try {
    const params = {
      pageNum: noticeConfigPage.pageNum,
      pageSize: noticeConfigPage.pageSize
    }
    
    const res = await systemApi.getNoticeConfigList(params) as PageResult<NoticeConfigRow>
    const records = res.records || []

    // 只显示启用的配置
    const enabledConfigs = records.filter(item => item.status === '0')
    
    if (isLoadMore) {
      // 加载更多：追加到列表
      noticeConfigList.value.push(...enabledConfigs)
    } else {
      // 首次加载：替换列表
      noticeConfigList.value = enabledConfigs
    }
    
    // 按总页数判断是否还有更多：列表只保留启用配置，不能与总数直接比较
    noticeConfigPage.total = res.total || 0
    const totalPages = Math.ceil(noticeConfigPage.total / noticeConfigPage.pageSize)
    noticeConfigHasMore.value = noticeConfigPage.pageNum < totalPages
    noticeConfigPage.pageNum++
    
    // 如果有配置且未设置默认值，设置第一个为默认
    if (noticeConfigList.value.length > 0 && !sendForm.notifyCode) {
      sendForm.notifyCode = noticeConfigList.value[0].noticeCode
    }
  } catch (error) {
    console.error('加载通知配置失败:', error)
    ElMessage.warning('加载通知配置失败，使用默认配置')
    // 降级：使用默认配置
    if (!isLoadMore) {
      noticeConfigList.value = []
      noticeConfigHasMore.value = false
    }
  } finally {
    noticeConfigLoading.value = false
  }
}

/**
 * 滚动加载更多配置
 */
const handleScrollLoadMore = async () => {
  if (noticeConfigLoading.value || !noticeConfigHasMore.value) return
  await loadNoticeConfigList(true)
}

/**
 * 根据 notifyCode 获取配置名称
 */
const getNoticeNameByCode = (code: string) => {
  const config = noticeConfigList.value.find(item => item.noticeCode === code)
  return config ? config.noticeName : code
}

/**
 * 根据 notifyCode 获取标签类型
 */
const getTypeTagTypeByCode = (code: string) => {
  // 可以根据 noticeType 或其他字段来设置不同的颜色
  const config = noticeConfigList.value.find(item => item.noticeCode === code)
  if (!config) return 'info'
  
  // 根据 noticeType 设置颜色
  const typeColors: Record<string, StatusTagType> = {
    business: 'warning',
    system: 'primary',
    warning: 'danger'
  }
  return typeColors[config.noticeType] || 'info'
}



const fetchNotificationList = async () => {
  notificationLoading.value = true
  try {
    const params: { pageNum: number; pageSize: number; keyword?: string; isRead?: string; notifyType?: string } = { ...notificationPage }
    // 传递过滤参数到后端
    if (notificationFilter.keyword) params.keyword = notificationFilter.keyword
    if (notificationFilter.readStatus) params.isRead = notificationFilter.readStatus
    if (notificationFilter.notifyType) params.notifyType = notificationFilter.notifyType
    const res = await systemApi.getNotificationList(params) as PageResult<NotificationRow>
    notificationList.value = res.records || []
    notificationTotal.value = res.total || 0
  } catch (error) {
    console.error('获取通知列表失败:', error)
  } finally {
    notificationLoading.value = false
  }
}

const resetAndFetch = () => {
  // 筛选条件变化后回第一页，否则当前页可能已超出结果范围
  notificationPage.pageNum = 1
  fetchNotificationList()
}

const resetNotificationFilter = () => {
  Object.assign(notificationFilter, { keyword: '', readStatus: '', notifyType: '' })
  notificationPage.pageNum = 1
  fetchNotificationList()
}

const handleSizeChange = () => {
  notificationPage.pageNum = 1
  fetchNotificationList()
}

const handleNotificationClick = async (row: NotificationRow) => {
  // isRead 是字符串 '0'/'1'，点击时调后端置为已读并同步本地状态
  if (row.isRead !== '0') return
  try {
    await systemApi.markNotificationRead(row.id)
    row.isRead = '1'
  } catch (e) {
    // 错误提示由 request 拦截器统一弹出，页面不再重复 toast
  }
}

const markingAll = ref(false)

/** 按当前筛选条件批量标记已读（与列表同口径） */
const handleMarkAllRead = async () => {
  try {
    await ElMessageBox.confirm('将当前筛选条件下的未读消息全部标记为已读？', '批量已读', { type: 'warning' })
  } catch {
    return
  }
  markingAll.value = true
  try {
    const params: { keyword?: string; notifyType?: string } = {}
    if (notificationFilter.keyword) params.keyword = notificationFilter.keyword
    if (notificationFilter.notifyType) params.notifyType = notificationFilter.notifyType
    const count = (await systemApi.markAllNotificationRead(params)) as number | null
    ElMessage.success(`已标记 ${count ?? 0} 条为已读`)
    fetchNotificationList()
  } catch (e) {
    // 错误提示由 request 拦截器统一弹出，页面不再重复 toast
  } finally {
    markingAll.value = false
  }
}

const showSendDialog = async () => {
  sendDialogVisible.value = true
  // 首次加载通知配置列表
  if (noticeConfigList.value.length === 0) {
    await loadNoticeConfigList(false)
  }
}

/**
 * 处理下拉框显示/隐藏
 */
const handleSelectVisibleChange = async (visible: boolean) => {
  if (visible && noticeConfigList.value.length === 0) {
    // 打开下拉框时，如果还没有数据，加载第一页
    await loadNoticeConfigList(false)
  }
}

/**
 * 取消发送
 */
const handleCancel = () => {
  if (sendForm.title || sendForm.content) {
    ElMessageBox.confirm('表单内容未保存，确定要取消吗？', '提示', {
      confirmButtonText: '确定',
      cancelButtonText: '再想想',
      type: 'warning'
    }).then(() => {
      sendDialogVisible.value = false
      resetSendForm()
    }).catch(() => {})
  } else {
    sendDialogVisible.value = false
  }
}

const handleSendNotification = async () => {
  if (!sendFormRef.value) return
  await sendFormRef.value.validate(async (valid) => {
    if (!valid) return
    
    // 二次确认
    try {
      await ElMessageBox.confirm(
        `确定要发送通知“${sendForm.title}”吗？`,
        '发送确认',
        {
          confirmButtonText: '确定发送',
          cancelButtonText: '取消',
          type: 'warning'
        }
      )
    } catch {
      return
    }
    
    sendLoading.value = true
    try {
      const data: { title: string; content: string; notifyCode: string; receiverType: string; receiverIds?: number[] } = {
        title: sendForm.title,
        content: sendForm.content,
        notifyCode: sendForm.notifyCode,
        receiverType: sendForm.receiverType
      }

      if (sendForm.receiverType !== 'all' && sendForm.receiverIds.length > 0) {
        data.receiverIds = sendForm.receiverIds
      }

      await systemApi.sendNotice(data)
      ElMessage.success('通知发送成功')
      sendDialogVisible.value = false
      resetSendForm()
      await fetchNotificationList()
    } catch {
      // 错误提示由 request 拦截器统一弹出，页面不再重复 toast
    } finally {
      sendLoading.value = false
    }
  })
}

const resetSendForm = () => {
  Object.assign(sendForm, {
    title: '',
    content: '',
    notifyCode: 'PURCHASE_REQUEST',
    receiverType: 'all',
    receiverIds: []
  })
  selectedStoreId.value = null
  storeAccountOptions.value = []
}

onMounted(async () => {
  await fetchNotificationList()
})
</script>

<style scoped lang="scss">
.table-icon {
  font-size: 20px;
  color: #006be6;
}

.content-text {
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  font-size: 13px;
  color: #5c6679;
}

.receiver-info {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.receiver-name {
  font-size: 13px;
  color: #1b2233;
  font-weight: 500;
}

.receiver-account {
  font-size: 12px;
  color: #8a94a6;
}

.receiver-unknown {
  font-size: 13px;
  color: #8a94a6;
}

/* 配置状态样式 */
.config-status {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  
  .el-button {
    padding: 2px;
    
    .el-icon {
      font-size: 16px;
    }
  }
}

.channel-tags {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 4px;
}

/* ==================== 发送通知弹窗样式 ==================== */
.send-notification-dialog {
  :deep(.el-dialog__body) {
    padding: 20px 30px;
  }
}

.form-section {
  margin-bottom: 24px;
  padding-bottom: 20px;
  border-bottom: 1px solid #ebeef5;
  
  &:last-child {
    border-bottom: none;
    margin-bottom: 0;
    padding-bottom: 0;
  }
}

.section-title {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 16px;
  font-size: 16px;
  font-weight: 600;
  color: #1b2233;
  
  .el-icon {
    font-size: 16px;
    color: #006be6;
  }
}

.receiver-type-group {
  :deep(.el-radio-button) {
    margin-right: 12px;
    
    .el-radio-button__inner {
      display: flex;
      align-items: center;
      gap: 6px;
      padding: 10px 20px;
      
      .el-icon {
        font-size: 16px;
      }
    }
  }
}

.receiver-tip {
  margin-top: 12px;
  border-radius: 6px;
}

.input-tip {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-top: 8px;
  font-size: 12px;
  color: #8a94a6;
  
  .el-icon {
    font-size: 13px;
  }
}

/* 通知配置下拉选项样式 */
.notice-option {
  display: flex;
  justify-content: space-between;
  align-items: center;
  width: 100%;
  
  .option-code {
    font-size: 12px;
    color: #8a94a6;
    font-family: 'Courier New', monospace;
  }
}

/* 加载更多提示样式 */
.load-more-trigger {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  padding: 8px 12px;
  color: #006be6;
  font-size: 13px;
  cursor: pointer;
  transition: all 0.3s;
  
  &:hover {
    background-color: #f4f5f7;
    color: #66b1ff;
  }
  
  .el-icon {
    font-size: 13px;
  }
}

.no-more-tip {
  text-align: center;
  padding: 8px 12px;
  color: #8a94a6;
  font-size: 12px;
  border-top: 1px dashed #ebeef5;
}

.content-textarea {
  :deep(textarea) {
    font-family: inherit;
    font-size: 13px;
    line-height: 1.6;
  }
}

.content-tip {
  display: flex;
  align-items: flex-start;
  gap: 6px;
  margin-top: 8px;
  padding: 10px 12px;
  background: #f4f4f5;
  border-radius: 6px;
  font-size: 13px;
  color: #5c6679;
  line-height: 1.5;
  
  .el-icon {
    font-size: 16px;
    color: #f79009;
    flex-shrink: 0;
    margin-top: 2px;
  }
}

/* 预览卡片 */
.preview-card {
  background: linear-gradient(135deg, #f4f5f7 0%, #ffffff 100%);
  border: 1px solid #dcdfe6;
  border-radius: 8px;
  padding: 16px;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.06);
}

.preview-header {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 12px;
  padding-bottom: 12px;
  border-bottom: 1px dashed #dcdfe6;
}

.preview-title {
  font-size: 16px;
  font-weight: 600;
  color: #1b2233;
}

.preview-content {
  min-height: 60px;
  padding: 12px;
  background: #ffffff;
  border-radius: 6px;
  font-size: 13px;
  line-height: 1.6;
  color: #5c6679;
  white-space: pre-wrap;
  word-break: break-word;
}

.preview-footer {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-top: 12px;
  padding-top: 12px;
  border-top: 1px dashed #dcdfe6;
  font-size: 12px;
  color: #8a94a6;
  
  .el-icon {
    font-size: 13px;
  }
}

.dialog-footer {
  display: flex;
  justify-content: flex-end;
  gap: 12px;
  
  .el-button {
    min-width: 90px;
    
    .el-icon {
      margin-right: 6px;
    }
  }
}
</style>
