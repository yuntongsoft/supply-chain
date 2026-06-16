<template>
  <div class="message-management">
    <PageHeader title="消息管理" description="管理系统消息通知" />

    <ContentCard>
      <!-- 工具栏 -->
      <div class="toolbar">
        <div class="filter-bar">
          <el-input v-model="notificationFilter.keyword" placeholder="标题/内容" style="width:250px" clearable />
          <el-select v-model="notificationFilter.readStatus" placeholder="状态" style="width:150px" clearable>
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
            <el-option
                v-for="item in getDictItems('config_notice_type')"
                :key="item.itemCode"
                :label="item.itemLabel"
                :value="item.itemValue"
            />
          </el-select>
          <el-button type="primary" @click="resetAndFetch">查询</el-button>
          <el-button @click="resetNotificationFilter">重置</el-button>
        </div>
        <el-button type="primary" @click="showSendDialog()">发送通知</el-button>
      </div>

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
            <el-tag size="small">{{ getDictLabel('config_notice_type', row.notifyType)}}</el-tag>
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

      <!-- 分页 -->
      <div class="pagination-bar" v-if="notificationList.length > 0">
        <el-pagination
          v-model:current-page="notificationPage.pageNum"
          v-model:page-size="notificationPage.pageSize"
          :total="notificationTotal"
          layout="total, sizes, prev, pager, next"
          @size-change="fetchNotificationList"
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
              
              <!-- ⭐ 加载更多提示 -->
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
            label="指定接收者" 
            prop="receiverIds"
            :rules="[{ required: true, message: '请输入接收者ID', trigger: 'blur' }]"
          >
            <el-input 
              v-model="sendForm.receiverIds" 
              placeholder="请输入账号ID，多个ID用逗号分隔（如：1,2,3）" 
              clearable
            />
            <div class="input-tip">
              <el-icon><InfoFilled /></el-icon>
              <span>仅支持数字ID，系统会自动过滤无效ID</span>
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
import { systemApi } from '@/api'
import PageHeader from '@/components/PageHeader.vue'
import ContentCard from '@/components/ContentCard.vue'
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
  ArrowDown // ⭐ 加载更多图标
} from '@element-plus/icons-vue'
import { useDict } from '@/utils/dict'

const { getDictLabel,getDictItems } = useDict()
import { useRouter } from 'vue-router'

const router = useRouter()

// 通知列表
const notificationLoading = ref(false)
const notificationList = ref<any[]>([])
const notificationTotal = ref(0)
const notificationPage = reactive({ pageNum: 1, pageSize: 10 })
const notificationFilter = reactive({ keyword: '', readStatus: '' as any, notifyType: '' })

// ⭐ 配置信息缓存
const configCache = ref<Map<string, any>>(new Map())

// 客户端过滤
// 发送通知
const sendDialogVisible = ref(false)
const sendFormRef = ref<FormInstance>()
const sendLoading = ref(false)
const noticeConfigLoading = ref(false) // ⭐ 通知配置加载状态
const noticeConfigList = ref<any[]>([]) // ⭐ 通知配置列表
const noticeConfigPage = reactive({ pageNum: 1, pageSize: 20, total: 0 }) // ⭐ 分页参数
const noticeConfigHasMore = ref(true) // ⭐ 是否还有更多数据

const sendForm = reactive({
  title: '',
  content: '',
  notifyCode: 'PURCHASE_REQUEST', // ⭐ 默认使用要货审核
  receiverType: 'all',
  receiverIds: ''
})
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
  const types: Record<string, any> = {
    PURCHASE_REQUEST: 'warning',
    INQUIRY: 'primary',
    PURCHASE_ORDER: 'success',
    SYSTEM: ''
  }
  return types[type] || ''
}

// ==================== ⭐ 配置关联功能 ====================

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
    
    const res:any = await systemApi.getNoticeConfigList(params)
    const records = res.records || []
    
    // ⭐ 只显示启用的配置
    const enabledConfigs = records.filter(item => item.status === '0')
    
    if (isLoadMore) {
      // 加载更多：追加到列表
      noticeConfigList.value.push(...enabledConfigs)
    } else {
      // 首次加载：替换列表
      noticeConfigList.value = enabledConfigs
    }
    
    // 更新分页信息
    noticeConfigPage.total = res.total || 0
    noticeConfigPage.pageNum++
    noticeConfigHasMore.value = noticeConfigList.value.length < noticeConfigPage.total
    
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
  if (!config) return ''
  
  // 根据 noticeType 设置颜色
  const typeColors: Record<string, any> = {
    business: 'warning',
    system: '',
    warning: 'danger'
  }
  return typeColors[config.noticeType] || ''
}



const fetchNotificationList = async () => {
  notificationLoading.value = true
  try {
    const params: any = { ...notificationPage }
    // 传递过滤参数到后端
    if (notificationFilter.keyword) params.keyword = notificationFilter.keyword
    if (notificationFilter.readStatus) params.isRead = notificationFilter.readStatus
    if (notificationFilter.notifyType) params.notifyType = notificationFilter.notifyType
    const res:any = await systemApi.getNotificationList(params)
    notificationList.value = res.records || []
    notificationTotal.value = res.total || 0
  } catch (error) {
    console.error('获取通知列表失败:', error)
    ElMessage.error('获取通知列表失败')
  } finally {
    notificationLoading.value = false
  }
}

const resetAndFetch = () => {
  fetchNotificationList()
}

const resetNotificationFilter = () => {
  Object.assign(notificationFilter, { keyword: '', readStatus: '', notifyType: '' })
  fetchNotificationList()
}

const handleNotificationClick = (item: any) => {
  if (item.isRead === 0) {
    item.isRead = 1
  }
}

const showSendDialog = async () => {
  sendDialogVisible.value = true
  // ⭐ 首次加载通知配置列表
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
      const data: any = {
        title: sendForm.title,
        content: sendForm.content,
        notifyCode: sendForm.notifyCode, // ⭐ 使用 notifyCode
        receiverType: sendForm.receiverType
      }

      if (sendForm.receiverType !== 'all' && sendForm.receiverIds) {
        data.receiverIds = sendForm.receiverIds.split(',').map((id: string) => Number(id.trim())).filter((id: number) => id > 0)
      }

      await systemApi.sendNotice(data)
      ElMessage.success('通知发送成功')
      sendDialogVisible.value = false
      resetSendForm()
      await fetchNotificationList()
    } catch (error: any) {
      ElMessage.error(error.message || '发送失败')
    } finally {
      sendLoading.value = false
    }
  })
}

const resetSendForm = () => {
  Object.assign(sendForm, {
    title: '',
    content: '',
    notifyCode: 'PURCHASE_REQUEST', // ⭐ 默认使用要货审核
    receiverType: 'all',
    receiverIds: ''
  })
}

onMounted(async () => {
  await fetchNotificationList()
})
</script>

<style scoped lang="scss">
.toolbar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 16px;
}

.filter-bar {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
}

.table-icon {
  font-size: 20px;
  color: #1890ff;
}

.content-text {
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  font-size: 13px;
  color: #606266;
}

.receiver-info {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.receiver-name {
  font-size: 13px;
  color: #303133;
  font-weight: 500;
}

.receiver-account {
  font-size: 12px;
  color: #909399;
}

.receiver-unknown {
  font-size: 13px;
  color: #909399;
}

/* ⭐ 配置状态样式 */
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

.pagination-bar {
  margin-top: 20px;
  display: flex;
  justify-content: flex-end;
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
  font-size: 15px;
  font-weight: 600;
  color: #303133;
  
  .el-icon {
    font-size: 18px;
    color: #409eff;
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
  color: #909399;
  
  .el-icon {
    font-size: 14px;
  }
}

/* ⭐ 通知配置下拉选项样式 */
.notice-option {
  display: flex;
  justify-content: space-between;
  align-items: center;
  width: 100%;
  
  .option-code {
    font-size: 12px;
    color: #909399;
    font-family: 'Courier New', monospace;
  }
}

/* ⭐ 加载更多提示样式 */
.load-more-trigger {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  padding: 8px 12px;
  color: #409eff;
  font-size: 13px;
  cursor: pointer;
  transition: all 0.3s;
  
  &:hover {
    background-color: #f5f7fa;
    color: #66b1ff;
  }
  
  .el-icon {
    font-size: 14px;
  }
}

.no-more-tip {
  text-align: center;
  padding: 8px 12px;
  color: #909399;
  font-size: 12px;
  border-top: 1px dashed #ebeef5;
}

.content-textarea {
  :deep(textarea) {
    font-family: inherit;
    font-size: 14px;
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
  color: #606266;
  line-height: 1.5;
  
  .el-icon {
    font-size: 16px;
    color: #e6a23c;
    flex-shrink: 0;
    margin-top: 2px;
  }
}

/* 预览卡片 */
.preview-card {
  background: linear-gradient(135deg, #f5f7fa 0%, #ffffff 100%);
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
  font-size: 15px;
  font-weight: 600;
  color: #303133;
}

.preview-content {
  min-height: 60px;
  padding: 12px;
  background: #ffffff;
  border-radius: 6px;
  font-size: 14px;
  line-height: 1.6;
  color: #606266;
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
  color: #909399;
  
  .el-icon {
    font-size: 14px;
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
