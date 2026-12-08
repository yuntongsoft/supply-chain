<template>
  <div class="store-detail">
    <PageHeader :title="'门店详情 - ' + storeName" description="查看门店历史要货、收货记录及业务统计数据" />

    <el-row :gutter="20" style="margin-bottom:24px">
      <el-col :span="6" v-for="s in statCards" :key="s.label">
        <StatCard
          :label="s.label"
          :value="s.value"
          :color="s.color"
        />
      </el-col>
    </el-row>

    <ContentCard>
      <el-tabs v-model="activeTab">
        <el-tab-pane label="要货记录" name="request">
          <el-table :data="requestData" border stripe highlight-current-row v-loading="requestLoading">
            <el-table-column type="index" label="序号" width="60" align="center" />
            <el-table-column prop="requestNo" label="要货单号" width="180" />
            <el-table-column label="商品" min-width="140">
              <template #default="{ row }">
                {{ row.productSummary || '-' }}
              </template>
            </el-table-column>
            <el-table-column label="数量" width="100" align="center">
              <template #default="{ row }">
                {{ row.itemCount || 0 }}
              </template>
            </el-table-column>
            <el-table-column prop="createTime" label="提交时间" width="180" align="center" />
            <el-table-column label="状态" width="120" align="center">
              <template #default="{ row }">
                <el-tag :type="getRequestStatusType(row.status)" size="small">{{ getDictLabel('audit_status', row.status)  }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="100" align="center">
              <template #default="{ row }">
                <el-button type="primary" link size="small" @click="handleViewRequestDetail(row)">详情</el-button>
              </template>
            </el-table-column>
          </el-table>
          <div v-if="requestPage.total > 0" class="pagination-wrapper">
            <el-pagination
              :current-page="requestPage.pageNum"
              :page-size="requestPage.pageSize"
              :total="requestPage.total"
              layout="total, prev, pager, next, jumper"
              @current-change="handleRequestPageChange"
            />
          </div>
          <el-empty v-if="!requestLoading && requestData.length === 0" description="暂无要货记录" />
        </el-tab-pane>

        <el-tab-pane label="收货记录" name="receive">
          <el-table :data="receiveData" border stripe highlight-current-row v-loading="receiveLoading">
            <el-table-column type="index" label="序号" width="60" align="center" />
            <el-table-column prop="orderNo" label="采购单号" width="180" />
            <el-table-column label="商品" min-width="140">
              <template #default="{ row }">
                {{ row.productSummary || '-' }}
              </template>
            </el-table-column>
            <el-table-column label="数量" width="100" align="center">
              <template #default="{ row }">
                {{ row.itemCount || 0 }}
              </template>
            </el-table-column>
            <el-table-column prop="createTime" label="创建时间" width="180" align="center" />
            <el-table-column label="状态" width="120" align="center">
              <template #default="{ row }">
                <el-tag :type="getReceiveStatusType(row.status)" size="small">{{ getDictLabel('purchase_order_status', row.status) }}</el-tag>
              </template>
            </el-table-column>
          </el-table>
          <div v-if="receivePage.total > 0" class="pagination-wrapper">
            <el-pagination
              :current-page="receivePage.pageNum"
              :page-size="receivePage.pageSize"
              :total="receivePage.total"
              layout="total, prev, pager, next, jumper"
              @current-change="handleReceivePageChange"
            />
          </div>
          <el-empty v-if="!receiveLoading && receiveData.length === 0" description="暂无收货记录" />
        </el-tab-pane>

        <el-tab-pane label="账号管理" name="account">
          <div class="account-toolbar">
            <el-button v-permission="'store:account:edit'" type="primary" @click="showAccountDialog()">新增账号</el-button>
          </div>
          <el-table :data="accountData" border stripe v-loading="accountLoading">
            <el-table-column type="index" label="序号" width="60" align="center" :index="(i: number) => (accountPage.pageNum - 1) * accountPage.pageSize + i + 1" />
            <el-table-column prop="account" label="登录账号" width="150" />
            <el-table-column prop="contactName" label="联系人" width="120" />
            <el-table-column prop="contactPhone" label="联系电话" width="140" />
            <el-table-column label="状态" width="100" align="center">
              <template #default="{ row }">
                <el-switch
                  v-model="row.status"
                  active-value="0"
                  inactive-value="1"
                  :disabled="!userStore.hasPermission('store:account:edit')"
                  @change="handleAccountStatusChange(row)"
                />
              </template>
            </el-table-column>
            <el-table-column prop="createTime" label="创建时间" width="180" align="center" />
            <el-table-column label="操作" width="200" fixed="right">
              <template #default="{ row }">
                <el-button v-permission="'store:account:edit'" type="primary" link size="small" @click="showAccountDialog(row)">编辑</el-button>
                <el-button v-permission="'store:account:edit'" type="warning" link size="small" @click="handleResetPassword(row)">重置密码</el-button>
              </template>
            </el-table-column>
          </el-table>
          <div v-if="accountPage.total > 0" class="pagination-wrapper">
            <el-pagination
              :current-page="accountPage.pageNum"
              :page-size="accountPage.pageSize"
              :total="accountPage.total"
              layout="total, prev, pager, next, jumper"
              @current-change="handleAccountPageChange"
            />
          </div>
          <el-empty v-if="!accountLoading && accountData.length === 0" description="暂无账号数据" />
        </el-tab-pane>

        <el-tab-pane label="档案资料" name="info">
          <div class="account-info-form">
            <el-form ref="formRef" :model="accountInfo" :rules="formRules" label-width="120px">
              <el-row :gutter="40">
                <el-col :span="12">
                  <el-form-item label="门店编码">
                    <el-input v-model="accountInfo.storeCode" disabled />
                  </el-form-item>
                  <el-form-item label="门店名称" prop="storeName">
                    <el-input v-model="accountInfo.storeName" />
                  </el-form-item>
                  <el-form-item label="所在区域" prop="region">
                    <el-select v-model="accountInfo.region" style="width:100%">
                      <el-option
                          v-for="item in getDictItems('region')"
                          :key="item.itemCode"
                          :label="item.itemLabel"
                          :value="item.itemValue"
                      />
                    </el-select>
                  </el-form-item>
                  <el-form-item label="门店等级" prop="level">
                    <el-select v-model="accountInfo.level" style="width:100%">
                      <el-option
                          v-for="item in getDictItems('level')"
                          :key="item.itemCode"
                          :label="item.itemLabel"
                          :value="item.itemValue"
                      />
                    </el-select>
                  </el-form-item>
                </el-col>
                <el-col :span="12">
                  <el-form-item label="联系人" prop="contactName">
                    <el-input v-model="accountInfo.contactName" />
                  </el-form-item>
                  <el-form-item label="联系电话" prop="contactPhone">
                    <el-input v-model="accountInfo.contactPhone" />
                  </el-form-item>
                  <el-form-item label="门店地址">
                    <el-input v-model="accountInfo.address" />
                  </el-form-item>
                  <el-form-item label="状态">
                    <el-switch
                      v-model="accountInfo.status"
                      active-value="0"
                      inactive-value="1"
                      active-text="启用"
                      inactive-text="禁用"
                      :disabled="!userStore.hasPermission('store:edit')"
                    />
                  </el-form-item>
                </el-col>
              </el-row>
              <el-form-item label="备注">
                <el-input v-model="accountInfo.remark" type="textarea" :rows="3" />
              </el-form-item>
              <el-form-item>
                <el-button v-permission="'store:edit'" type="primary" :loading="updateLoading" @click="handleUpdate">更新档案信息</el-button>
                <el-button @click="fetchStoreInfo">重置</el-button>
              </el-form-item>
            </el-form>
          </div>
        </el-tab-pane>
      </el-tabs>
    </ContentCard>

    <el-dialog v-model="accountDialogVisible" :title="isAccountEdit ? '编辑账号' : '新增账号'" width="500px" destroy-on-close>
      <el-form ref="accountFormRef" :model="accountFormData" :rules="accountFormRules" label-width="100px">
        <el-form-item label="登录账号" prop="account">
          <el-input v-model="accountFormData.account" placeholder="请输入登录账号" :disabled="isAccountEdit" />
        </el-form-item>
        <el-form-item v-if="!isAccountEdit" label="登录密码" prop="password">
          <el-input v-model="accountFormData.password" type="password" placeholder="请输入登录密码" show-password />
        </el-form-item>
        <el-form-item label="联系人" prop="contactName">
          <el-input v-model="accountFormData.contactName" placeholder="请输入联系人姓名" />
        </el-form-item>
        <el-form-item label="联系电话" prop="contactPhone">
          <el-input v-model="accountFormData.contactPhone" placeholder="请输入联系电话" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="accountFormData.remark" type="textarea" :rows="3" placeholder="请输入备注" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="accountDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="accountSubmitLoading" @click="handleAccountSubmit">确定</el-button>
      </template>
    </el-dialog>

    <!-- 要货单详情弹窗 -->
    <el-dialog v-model="requestDetailVisible" title="要货单详情" width="900px" destroy-on-close>
      <div v-loading="requestDetailLoading">
        <!-- 基本信息 -->
        <el-descriptions :column="3" border style="margin-bottom: 20px">
          <el-descriptions-item label="要货单号">{{ currentRequestDetail.requestNo || '-' }}</el-descriptions-item>
          <el-descriptions-item label="提交时间">{{ currentRequestDetail.createTime || '-' }}</el-descriptions-item>
          <el-descriptions-item label="状态">
            <el-tag :type="getRequestStatusType(currentRequestDetail.status)" size="small">
              {{ getDictLabel('audit_status', currentRequestDetail.status) }}
            </el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="门店名称">{{ currentRequestDetail.storeName || storeName }}</el-descriptions-item>
          <el-descriptions-item label="紧急程度">
            <el-tag v-if="currentRequestDetail.urgentLevel === 'URGENT'" :type="currentRequestDetail.urgentLevel === 'URGENT'||currentRequestDetail.urgentLevel === 'EMERGENCY'?'danger':'info'" size="small">{{getDictLabel('urgency_level', currentRequestDetail.urgentLevel)}}</el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="期望到货时间">{{ currentRequestDetail.expectedArrivalTime || '-' }}</el-descriptions-item>
          <el-descriptions-item label="备注" :span="3">{{ currentRequestDetail.remark || '无' }}</el-descriptions-item>
        </el-descriptions>
        
        <!-- 商品明细表格 -->
        <h4 style="margin-bottom: 12px; color: #374151;">商品明细</h4>
        <el-table :data="currentRequestDetail.items || []" border stripe size="small">
          <el-table-column type="index" label="序号" width="50" align="center" />
          <el-table-column prop="productName" label="商品名称" min-width="120" />
          <el-table-column prop="productCode" label="商品编码" width="110" />
          <el-table-column prop="specification" label="规格" width="80" />
          <el-table-column prop="quantity" label="要货数量" width="90" align="right" />
          <el-table-column prop="unit" label="单位" width="60" align="center" >
            <template #default="{ row }">{{ getDictLabel('product_unit', row.unit) }}</template>
          </el-table-column>
          <el-table-column prop="referencePrice" label="参考单价" width="90" align="right" />
          <el-table-column prop="supplierName" label="供应商" width="120" />
          <el-table-column label="实际采购" width="90" align="right">
            <template #default="{ row }">
              {{ row.actualPurchaseQuantity || '-' }}
            </template>
          </el-table-column>
          <el-table-column prop="remark" label="备注" width="100" />
        </el-table>
        
        <el-empty v-if="!requestDetailLoading && (!currentRequestDetail.items || currentRequestDetail.items.length === 0)" description="暂无商品明细" />
      </div>
      <template #footer>
        <el-button @click="requestDetailVisible = false">关闭</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, onMounted, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox, FormInstance, FormRules } from 'element-plus'
import { storeApi, storeAccountApi } from '@/api'
import PageHeader from '@/components/PageHeader.vue'
import ContentCard from '@/components/ContentCard.vue'
import StatCard from '@/components/StatCard.vue'
import { useDict } from '@/utils/dict'
import { useUserStore } from '@/store/user'
import type { PageResult } from '@/types'
import { getErrorMessage } from '@/utils/error'

const { getDictLabel,getDictItems } = useDict()
const userStore = useUserStore()
const route = useRoute()
const loading = ref(false)
const requestLoading = ref(false)
const receiveLoading = ref(false)
const accountLoading = ref(false)
const updateLoading = ref(false)
const activeTab = ref('request')
const storeName = ref('')
const formRef = ref<FormInstance>()
const accountFormRef = ref<FormInstance>()
const storeId = ref(Number(route.params.id))

const statCards = ref([
  { label: '累计要货次数', value: 0, color: '#3d8ee8' },
  { label: '累计收货次数', value: 0, color: '#065f46' },
  { label: '累计采购金额', value: '¥0', color: '#006be6' },
  { label: '账号数量', value: 0, color: '#6b7280' },
])

interface AccountInfo {
  id: number
  storeCode: string
  storeName: string
  region: string
  level: string
  contactName: string
  contactPhone: string
  address: string
  status: string
  remark: string
}

const accountInfo = ref<AccountInfo>({
  id: 0,
  storeCode: '',
  storeName: '',
  region: '',
  level: '',
  contactName: '',
  contactPhone: '',
  address: '',
  status: '0',
  remark: ''
})

const formRules: FormRules = {
  storeName: [{ required: true, message: '请输入门店名称', trigger: 'blur' }],
  region: [{ required: true, message: '请选择所在区域', trigger: 'change' }],
  level: [{ required: true, message: '请选择门店等级', trigger: 'change' }],
  contactName: [{ required: true, message: '请输入联系人', trigger: 'blur' }],
  contactPhone: [
    { required: true, message: '请输入联系电话', trigger: 'blur' },
    { pattern: /^1[3-9]\d{9}$/, message: '请输入正确的手机号码', trigger: 'blur' }
  ]
}

interface RequestItem {
  id: number
  requestNo: string
  status: string
  createTime: string
  itemCount: number
  productSummary: string
  supplierCount: number
  items?: RequestDetailItem[]
}

interface ReceiveItem {
  id: number
  orderNo: string
  productSummary: string
  itemCount: number
  createTime: string
  status: string
  statusLabel?: string
  supplierName?: string
  totalAmount?: number
}

interface StoreAccountItem {
  id: number
  account: string
  contactName: string
  contactPhone: string
  status: string
  createTime: string
  remark: string
}

/** 要货单详情中的商品行 */
interface RequestDetailItem {
  productName: string
  productCode: string
  specification: string
  quantity: number
  unit: string
  referencePrice: number
  supplierName: string
  actualPurchaseQuantity?: number
  remark: string
}

/** 要货单详情：列表行字段不全，详情接口会补全；status 始终存在 */
interface RequestDetail {
  id?: number
  requestNo?: string
  storeName?: string
  status: string
  createTime?: string
  urgentLevel?: string
  expectedArrivalTime?: string
  remark?: string
  items?: RequestDetailItem[]
}

/** 门店档案（详情接口可能再包一层 data） */
interface StoreProfile {
  id: number
  storeCode: string
  storeName: string
  region: string
  level: string
  contactName: string
  contactPhone: string
  address: string
  status: string
  remark: string
}

interface StoreDetailResponse extends StoreProfile {
  data?: StoreProfile
}

interface StoreStatistics {
  totalRequests?: number
  totalReceived?: number
  totalPurchaseAmount?: number
  accountCount?: number
}

/** 账号新增/编辑表单 */
interface StoreAccountForm {
  id: number
  storeId: number
  account: string
  password: string
  contactName: string
  contactPhone: string
  remark: string
}

/** 账号/要货/收货列表接口：部分后端返回再包一层 data */
type PagedResponse<T> = PageResult<T> & { data?: PageResult<T> }

const requestData = ref<RequestItem[]>([])
const receiveData = ref<ReceiveItem[]>([])
const accountData = ref<StoreAccountItem[]>([])

// 当前分页信息
const requestPage = ref({ pageNum: 1, pageSize: 10, total: 0 })
const receivePage = ref({ pageNum: 1, pageSize: 10, total: 0 })
const accountPage = ref({ pageNum: 1, pageSize: 10, total: 0 })

// 要货单详情弹窗
const requestDetailVisible = ref(false)
const requestDetailLoading = ref(false)
const currentRequestDetail = ref<RequestDetail>({ status: '' })

const accountDialogVisible = ref(false)
const isAccountEdit = ref(false)
const accountSubmitLoading = ref(false)

const initAccountFormData = (): StoreAccountForm => ({
  id: 0,
  storeId: storeId.value,
  account: '',
  password: '',
  contactName: '',
  contactPhone: '',
  remark: ''
})

const accountFormData = ref(initAccountFormData())

const accountFormRules: FormRules = {
  account: [{ required: true, message: '请输入登录账号', trigger: 'blur' }],
  password: [{ required: true, message: '请输入登录密码', trigger: 'blur' }],
  contactName: [{ required: true, message: '请输入联系人', trigger: 'blur' }],
  contactPhone: [
    { required: true, message: '请输入联系电话', trigger: 'blur' },
    { pattern: /^1[3-9]\d{9}$/, message: '请输入正确的手机号码', trigger: 'blur' }
  ]
}

const getRequestStatusType = (status: string) => {
  const typeMap: Record<string, string> = {
    '0': 'warning',
    '1': 'primary',
    '2': 'danger',
    '3': '',
    '4': 'success',
    '5': 'info',
    '6': 'success',
    '7': 'danger'
  }
  return typeMap[String(status)] || 'info'
}

const getReceiveStatusType = (status: string) => {
  const typeMap: Record<string, string> = {
    '0': 'info',
    '1': 'warning',
    '2': '',
    '3': 'primary',
    '4': 'warning',
    '5': 'success',
    '6': 'danger',
    '7': 'warning',
    '8': 'danger',
    '9': 'warning',
    '10': 'danger',
    '11': 'info'
  }
  return typeMap[String(status)] || 'info'
}

// Tab页加载状态标记
const requestLoaded = ref(false)
const receiveLoaded = ref(false)
const accountLoaded = ref(false)

const fetchStoreInfo = async () => {
  loading.value = true
  try {
    const res = await storeApi.getById(storeId.value) as StoreDetailResponse
    const data = res.data || res
    storeName.value = data.storeName || ''
    accountInfo.value = {
      id: data.id,
      storeCode: data.storeCode || '',
      storeName: data.storeName || '',
      region: data.region || '',
      level: data.level || '',
      contactName: data.contactName || '',
      contactPhone: data.contactPhone || '',
      address: data.address || '',
      status: data.status ?? '0',
      remark: data.remark || ''
    }
  } catch (error) {
    console.error('获取门店详情失败:', error)
    ElMessage.error('获取门店详情失败')
  } finally {
    loading.value = false
  }
}

const fetchStatistics = async () => {
  try {
    const res = await storeApi.getStatistics(storeId.value) as StoreStatistics
    const data: StoreStatistics = res || {}
    statCards.value[0].value = data.totalRequests || 0
    statCards.value[1].value = data.totalReceived || 0
    const amount = data.totalPurchaseAmount || 0
    statCards.value[2].value = `¥${Number(amount).toLocaleString()}`
    statCards.value[3].value = data.accountCount || 0
  } catch (error) {
    console.error('获取统计数据失败:', error)
  }
}

const fetchAccountData = async () => {
  // 标记已加载
  accountLoaded.value = true
  accountLoading.value = true
  try {
    const res = await storeAccountApi.getList({
      storeId: storeId.value, 
      pageNum: accountPage.value.pageNum, 
      pageSize: accountPage.value.pageSize 
    }) as PagedResponse<StoreAccountItem>
    accountData.value = res.data?.records || res.records || []
    accountPage.value.total = res.data?.total || res.total || 0
  } catch (error) {
    console.error('获取账号列表失败:', error)
    ElMessage.error('获取账号列表失败')
  } finally {
    accountLoading.value = false
  }
}

const fetchRequestData = async () => {
  // 标记已加载
  requestLoaded.value = true
  requestLoading.value = true
  try {
    const res = await storeApi.getRequestList({
      storeId: storeId.value, 
      pageNum: requestPage.value.pageNum, 
      pageSize: requestPage.value.pageSize 
    }) as PagedResponse<RequestItem>
    requestData.value = res.data?.records || res.records || []
    requestPage.value.total = res.data?.total || res.total || 0
  } catch (error) {
    console.error('获取要货记录失败:', error)
    ElMessage.error('获取要货记录失败')
  } finally {
    requestLoading.value = false
  }
}

const fetchReceiveData = async () => {
  // 标记已加载
  receiveLoaded.value = true
  receiveLoading.value = true
  try {
    const res = await storeApi.getReceiveList({
      storeId: storeId.value, 
      pageNum: receivePage.value.pageNum, 
      pageSize: receivePage.value.pageSize 
    }) as PagedResponse<ReceiveItem>
    receiveData.value = res.data?.records || res.records || []
    receivePage.value.total = res.data?.total || res.total || 0
  } catch (error) {
    console.error('获取收货记录失败:', error)
    ElMessage.error('获取收货记录失败')
  } finally {
    receiveLoading.value = false
  }
}

const handleRequestPageChange = (page: number) => {
  requestPage.value.pageNum = page
  fetchRequestData()
}

const handleReceivePageChange = (page: number) => {
  receivePage.value.pageNum = page
  fetchReceiveData()
}

const handleAccountPageChange = (page: number) => {
  accountPage.value.pageNum = page
  fetchAccountData()
}

const handleViewRequestDetail = async (row: RequestItem) => {
  // 如果行数据中已有 items，直接展示
  if (row.items && row.items.length > 0) {
    currentRequestDetail.value = row
    requestDetailVisible.value = true
    return
  }
  // 否则调用 API 获取完整详情
  requestDetailVisible.value = true
  requestDetailLoading.value = true
  try {
    const res = await storeApi.getRequestDetail(row.id) as RequestDetail | null
    currentRequestDetail.value = res || { status: '' }
  } catch (error) {
    console.error('获取要货单详情失败:', error)
    ElMessage.error('获取要货单详情失败')
    currentRequestDetail.value = row
  } finally {
    requestDetailLoading.value = false
  }
}

const handleUpdate = async () => {
  if (!formRef.value) return
  await formRef.value.validate(async (valid) => {
    if (!valid) return
    updateLoading.value = true
    try {
      await storeApi.update(accountInfo.value)
      ElMessage.success('门店档案信息已更新')
      fetchStoreInfo()
    } catch (error) {
      ElMessage.error(getErrorMessage(error, '更新失败'))
    } finally {
      updateLoading.value = false
    }
  })
}

const showAccountDialog = (row?: StoreAccountItem) => {
  if (row) {
    isAccountEdit.value = true
    accountFormData.value = {
      id: row.id,
      storeId: storeId.value,
      account: row.account,
      password: '',
      contactName: row.contactName,
      contactPhone: row.contactPhone,
      remark: row.remark
    }
  } else {
    isAccountEdit.value = false
    accountFormData.value = initAccountFormData()
  }
  accountDialogVisible.value = true
}

const handleAccountSubmit = async () => {
  if (!accountFormRef.value) return
  await accountFormRef.value.validate(async (valid) => {
    if (!valid) return
    accountSubmitLoading.value = true
    try {
      if (isAccountEdit.value) {
        // 编辑时只传递后端更新接口需要的字段
        await storeAccountApi.update({
          id: accountFormData.value.id,
          contactName: accountFormData.value.contactName,
          phone: accountFormData.value.contactPhone,
          remark: accountFormData.value.remark
        })
        ElMessage.success('账号信息已更新')
      } else {
        // 新增时传递完整数据，字段名需要转换
        await storeAccountApi.save({
          storeId: storeId.value,
          username: accountFormData.value.account,
          password: accountFormData.value.password,
          contactName: accountFormData.value.contactName,
          phone: accountFormData.value.contactPhone,
          remark: accountFormData.value.remark
        })
        ElMessage.success('账号已新增')
      }
      accountDialogVisible.value = false
      fetchAccountData()
    } catch (error) {
      ElMessage.error(getErrorMessage(error, '操作失败'))
    } finally {
      accountSubmitLoading.value = false
    }
  })
}

const handleAccountStatusChange = async (row: StoreAccountItem) => {
  try {
    await storeAccountApi.toggleStatus(row.id, row.status)
    ElMessage.success(`账号已${row.status === '0' ? '启用' : '禁用'}`)
  } catch (error) {
    row.status = row.status === '0' ? '1' : '0'
    ElMessage.error(getErrorMessage(error, '状态更新失败'))
  }
}

const handleResetPassword = async (row: StoreAccountItem) => {
  try {
    await ElMessageBox.confirm(`确认要重置账号【${row.account}】的密码吗？\n重置后将生成一个新的随机密码`, '重置密码', {
      type: 'warning'
    })
    const newPassword = await storeAccountApi.resetPassword(row.id)
    await ElMessageBox.alert(`新密码：${newPassword}\n请立即告知账号使用人，关闭后将无法再次查看`, '密码已重置', {
      type: 'success'
    })
  } catch (error) {
    if (error !== 'cancel') {
      ElMessage.error(getErrorMessage(error, '操作失败'))
    }
  }
}
// 监听Tab切换，触发数据加载
watch(activeTab, (tabName) => {
  if (tabName === 'request') {
    fetchRequestData()
  } else if (tabName === 'receive') {
    fetchReceiveData()
  } else if (tabName === 'account') {
    fetchAccountData()
  }
})

// 同一路由下切换门店时组件会被复用，需要按新 id 重新加载
watch(() => route.params.id, (id) => {
  if (!id) return
  storeId.value = Number(id)
  fetchStoreInfo()
  fetchStatistics()
  if (activeTab.value === 'request') {
    fetchRequestData()
  } else if (activeTab.value === 'receive') {
    fetchReceiveData()
  } else if (activeTab.value === 'account') {
    fetchAccountData()
  }
})

onMounted(() => {
  // 页面加载时获取门店基本信息、统计数据和第一个Tab的数据
  fetchStoreInfo()
  fetchStatistics()
  fetchRequestData()
})
</script>

<style scoped lang="scss">
.account-info-form {
  max-width: 800px;
  padding: 20px 0;
}
.account-toolbar {
  margin-bottom: 16px;
}
.pagination-wrapper {
  padding: 16px;
  text-align: right;
  background: #fafafa;
}
</style>