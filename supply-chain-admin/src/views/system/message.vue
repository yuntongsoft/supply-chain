<template>
  <div class="notice-config-page">
    <PageHeader title="消息通知配置" description="配置业务流程中各类通知的触发规则及推送渠道（短信、系统站内信、邮件）" />

    <ContentCard>
      <div class="filter-bar">
        <el-select v-model="filter.noticeType" placeholder="通知类型" clearable style="width:140px">
          <el-option label="全部" value="" />
          <el-option
              v-for="item in getDictItems('config_notice_type')"
              :key="item.itemCode"
              :label="item.itemLabel"
              :value="item.itemValue"
          />
        </el-select>
        <el-input v-model="filter.keyword" placeholder="通知名称/编码" clearable style="width:160px" @keyup.enter="fetchData" />
        <el-button type="primary" @click="fetchData">查询</el-button>
        <el-button @click="resetFilter">重置</el-button>
      </div>
      <div class="toolbar">
        <el-button type="primary" @click="showDialog()">新增配置</el-button>
      </div>

      <el-table :data="tableData" border stripe v-loading="loading" highlight-current-row>
        <el-table-column type="index" label="序号" width="60" align="center" />
        <el-table-column prop="noticeName" label="业务通知项" min-width="180" />
        <el-table-column prop="noticeCode" label="通知编码" width="160" />
        <el-table-column prop="noticeType" label="通知类型" width="120" align="center">
          <template #default="{ row }">
            <el-tag :type="getTypeTag(row.noticeType)" size="small" effect="plain">
              {{ getDictLabel('config_notice_type',row.noticeType)}}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="短信通知" width="110" align="center">
          <template #default="{ row }">
            <el-switch
              v-model="row.smsEnabled"
              active-value="0"
              inactive-value="1"
              @change="handleToggleChannel(row, 'sms', row.smsEnabled)"
            />
          </template>
        </el-table-column>
        <el-table-column label="系统站内信" width="120" align="center">
          <template #default="{ row }">
            <el-switch
              v-model="row.sysEnabled"
              active-value="0"
              inactive-value="1"
              @change="handleToggleChannel(row, 'sys', row.sysEnabled)"
            />
          </template>
        </el-table-column>
        <el-table-column label="邮件推送" width="110" align="center">
          <template #default="{ row }">
            <el-switch
              v-model="row.emailEnabled"
              active-value="0"
              inactive-value="1"
              @change="handleToggleChannel(row, 'email', row.emailEnabled)"
            />
          </template>
        </el-table-column>
        <el-table-column prop="triggerRule" label="触发规则说明" min-width="220" show-overflow-tooltip />
        <el-table-column label="状态" width="80" align="center">
          <template #default="{ row }">
            <el-tag :type="row.status === '0' ? 'success' : 'danger'" size="small">
              {{ getDictLabel('common_status',row.status)}}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="150" fixed="right" align="center">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="showDialog(row)">编辑</el-button>
            <el-button link type="danger" size="small" @click="handleDelete(row)">删除</el-button>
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
          @size-change="fetchData"
          @current-change="fetchData"
        />
      </div>
    </ContentCard>

    <el-dialog v-model="dialogVisible" :title="isEdit ? '编辑配置' : '新增配置'" width="600px" destroy-on-close>
      <el-form ref="formRef" :model="formData" :rules="formRules" label-width="110px">
        <el-row :gutter="20">
          <el-col :span="12">
            <el-form-item label="通知名称" prop="noticeName">
              <el-input v-model="formData.noticeName" placeholder="如：要货审核通知" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="通知编码" prop="noticeCode">
              <el-input v-model="formData.noticeCode" placeholder="如：PURCHASE_AUDIT" :disabled="isEdit" />
            </el-form-item>
          </el-col>
        </el-row>
        <el-form-item label="通知类型" prop="noticeType">
          <el-radio-group v-model="formData.noticeType">
            <el-radio v-for="item in getDictItems('config_notice_type')"  :key="item.itemCode"  :value="item.itemValue">{{item.itemLabel}}</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="通知渠道">
          <el-checkbox v-model="formData.smsEnabled" true-value="0" false-value="1">短信通知</el-checkbox>
          <el-checkbox v-model="formData.sysEnabled" true-value="0" false-value="1">系统站内信</el-checkbox>
          <el-checkbox v-model="formData.emailEnabled" true-value="0" false-value="1">邮件推送</el-checkbox>
        </el-form-item>
        <el-form-item label="触发规则">
          <el-input v-model="formData.triggerRule" placeholder="如：门店提交要货单后通知审核人" />
        </el-form-item>
        <el-form-item label="备注说明">
          <el-input v-model="formData.remark" type="textarea" :rows="2" placeholder="请输入备注说明" />
        </el-form-item>
        <el-form-item label="启用状态">
          <el-radio-group v-model="formData.status">
            <el-radio v-for="item in getDictItems('common_status')"  :key="item.itemCode"  :value="item.itemValue">{{item.itemLabel}}</el-radio>
          </el-radio-group>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitLoading" @click="handleSubmit">保存配置</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, onMounted } from 'vue'
import { ElMessage, ElMessageBox, FormInstance, FormRules } from 'element-plus'
import { systemApi } from '@/api'
import PageHeader from '@/components/PageHeader.vue'
import ContentCard from '@/components/ContentCard.vue'
import { useDict } from '@/utils/dict'
import { useRoute } from 'vue-router'

const route = useRoute()
const { getDictLabel,getDictItems } = useDict()
const loading = ref(false)
const submitLoading = ref(false)
const dialogVisible = ref(false)
const isEdit = ref(false)
const formRef = ref<FormInstance>()
const total = ref(0)

interface SysNoticeConfig {
  id?: number
  noticeName: string
  noticeCode: string
  noticeType: string
  smsEnabled: string
  sysEnabled: string
  emailEnabled:string
  triggerRule: string
  remark: string
  status: string
  createTime?: string
  updateTime?: string
}

const pageParam = reactive({
  pageNum: 1,
  pageSize: 10
})

const filter = reactive({
  noticeType: '',
  keyword: ''
})

const initFormData = (): SysNoticeConfig => ({
  noticeName: '',
  noticeCode: '',
  noticeType: 'business',
  smsEnabled: "0",
  sysEnabled: "0",
  emailEnabled: "0",
  triggerRule: '',
  remark: '',
  status: "0"
})

const formData = reactive<SysNoticeConfig>(initFormData())

const formRules: FormRules = {
  noticeName: [{ required: true, message: '请输入通知名称', trigger: 'blur' }],
  noticeCode: [{ required: true, message: '请输入通知编码', trigger: 'blur' }],
  noticeType: [{ required: true, message: '请选择通知类型', trigger: 'change' }]
}

const tableData = ref<SysNoticeConfig[]>([])


const getTypeTag = (type?: string) => {
  const map: Record<string, string> = {
    business: 'primary',
    warning: 'danger',
    system: 'info'
  }
  return map[type || ''] || ''
}

const fetchData = async () => {
  loading.value = true
  try {
    const params: any = { ...pageParam }
    if (filter.noticeType) params.noticeType = filter.noticeType
    if (filter.keyword) params.keyword = filter.keyword
    const res:any = await systemApi.getNoticeConfigList(params)
    tableData.value = res.records || []
    total.value = res.total || 0
  } catch (error) {
    console.error('获取消息通知配置失败:', error)
    ElMessage.error('获取消息通知配置失败')
  } finally {
    loading.value = false
  }
}

const resetFilter = () => {
  Object.assign(filter, { noticeType: '', keyword: '' })
  pageParam.pageNum = 1
  fetchData()
}

const showDialog = (row?: SysNoticeConfig) => {
  if (row) {
    isEdit.value = true
    Object.assign(formData, {
      id: row.id,
      noticeName: row.noticeName,
      noticeCode: row.noticeCode,
      noticeType: row.noticeType || 'business',
      smsEnabled: row.smsEnabled ?? "0",
      sysEnabled: row.sysEnabled ?? "0",
      emailEnabled: row.emailEnabled ?? "0",
      triggerRule: row.triggerRule || '',
      remark: row.remark || '',
      status: row.status ?? "0"
    })
  } else {
    isEdit.value = false
    Object.assign(formData, initFormData())
  }
  dialogVisible.value = true
}

const handleSubmit = async () => {
  if (!formRef.value) return
  await formRef.value.validate(async (valid) => {
    if (!valid) return
    submitLoading.value = true
    try {
      if (isEdit.value) {
        await systemApi.updateNoticeConfig({
          id: formData.id!,
          noticeName: formData.noticeName,
          noticeType: formData.noticeType,
          smsEnabled: formData.smsEnabled,
          sysEnabled: formData.sysEnabled,
          emailEnabled: formData.emailEnabled,
          triggerRule: formData.triggerRule,
          remark: formData.remark,
          status: formData.status
        })
        ElMessage.success('配置已更新')
      } else {
        await systemApi.saveNoticeConfig({
          noticeName: formData.noticeName,
          noticeCode: formData.noticeCode,
          noticeType: formData.noticeType,
          smsEnabled: formData.smsEnabled,
          sysEnabled: formData.sysEnabled,
          emailEnabled: formData.emailEnabled,
          triggerRule: formData.triggerRule,
          remark: formData.remark,
          status: formData.status
        })
        ElMessage.success('配置已新增')
      }
      dialogVisible.value = false
      fetchData()
    } catch (error: any) {
      ElMessage.error(error.message || '操作失败')
    } finally {
      submitLoading.value = false
    }
  })
}

const handleToggleChannel = async (row: SysNoticeConfig, channel: string, enabled: string) => {
  try {
    await systemApi.toggleNoticeChannel(row.id!, channel, enabled)
    const channelLabel = channel === 'sms' ? '短信' : channel === 'sys' ? '系统站内信' : '邮件'
    ElMessage.success(`【${row.noticeName}】的${channelLabel}通知已${enabled ? '开启' : '关闭'}`)
  } catch (error: any) {
    ElMessage.error(error.message || '操作失败')
    fetchData()
  }
}

const handleDelete = (row: SysNoticeConfig) => {
  ElMessageBox.confirm(`确认要删除配置【${row.noticeName}】吗？`, '警告', {
    type: 'error'
  }).then(async () => {
    try {
      await systemApi.deleteNoticeConfig(row.id!)
      ElMessage.success('配置已删除')
      fetchData()
    } catch (error: any) {
      ElMessage.error(error.message || '删除失败')
    }
  }).catch(() => {})
}

onMounted(async () => {
  await fetchData()
  
  // ⭐ 检查是否有editId参数（从消息管理页面跳转过来）
  const editId = route.query.editId
  if (editId) {
    const config = tableData.value.find(item => item.id === Number(editId))
    if (config) {
      showDialog(config)
    }
  }
})
</script>

<style scoped lang="scss">
.filter-bar {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  margin-bottom: 16px;

  :deep(.el-input) {
    width: auto;
  }
}

.toolbar {
  margin-bottom: 16px;
}

.pagination-bar {
  margin-top: 20px;
  display: flex;
  justify-content: flex-end;
}
</style>