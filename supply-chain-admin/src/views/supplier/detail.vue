<template>
  <div class="supplier-detail">
    <PageHeader :title="'供应商档案 - ' + supplierName" description="全面展示供应商的合作历史、报价表现、履约能力及基础资料" />

    <el-row :gutter="16" style="margin-bottom:24px">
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
        <el-tab-pane label="历史报价记录" name="quote">
          <el-table :data="quoteData" border stripe highlight-current-row v-loading="quoteLoading">
            <el-table-column type="index" label="序号" width="60" align="center" :index="(i: number) => (quotePage.pageNum - 1) * quotePage.pageSize + i + 1" />
            <el-table-column prop="inquiryNo" label="询价单号" width="180" />
            <el-table-column prop="productName" label="商品名称" min-width="140" />
            <el-table-column prop="unitPrice" label="报价单价(元)" width="120" align="right">
              <template #default="{ row }">{{ row.unitPrice ? Number(row.unitPrice).toFixed(2) : '-' }}</template>
            </el-table-column>
            <el-table-column prop="subtotal" label="报价小计(元)" width="140" align="right">
              <template #default="{ row }">{{ row.subtotal ? Number(row.subtotal).toLocaleString(undefined, { minimumFractionDigits: 2 }) : '-' }}</template>
            </el-table-column>
            <el-table-column prop="submitTime" label="报价时间" width="180" align="center" />
            <el-table-column label="结果" width="100" align="center">
              <template #default="{ row }">
                <el-tag :type="row.status === '3' ? 'success' : row.status === '4' ? 'danger' : 'warning'" size="small">
                  {{getDictLabel('quote_status',row.status) }}
                </el-tag>
              </template>
            </el-table-column>
          </el-table>
          <div style="display:flex;justify-content:flex-end;margin-top:16px" v-if="quotePage.total > 0">
            <el-pagination
              v-model:current-page="quotePage.pageNum"
              v-model:page-size="quotePage.pageSize"
              :page-sizes="[10, 20, 50]"
              :total="quotePage.total"
              layout="total, sizes, prev, pager, next"
              @current-change="fetchQuoteData"
              @size-change="() => { quotePage.pageNum = 1; fetchQuoteData() }"
            />
          </div>
        </el-tab-pane>

        <el-tab-pane label="业务订单记录" name="win">
          <el-table :data="winData" border stripe highlight-current-row v-loading="orderLoading">
            <el-table-column type="index" label="序号" width="60" align="center" :index="(i: number) => (orderPage.pageNum - 1) * orderPage.pageSize + i + 1" />
            <el-table-column prop="orderNo" label="采购单号" width="180" />
            <el-table-column prop="productSummary" label="商品" min-width="140" />
            <el-table-column label="商品数量" width="100" align="center">
              <template #default="{ row }">{{ row.itemCount || 0 }}</template>
            </el-table-column>
            <el-table-column prop="totalAmount" label="订单金额(元)" width="140" align="right">
              <template #default="{ row }">{{ row.totalAmount ? Number(row.totalAmount).toLocaleString(undefined, { minimumFractionDigits: 2 }) : '-' }}</template>
            </el-table-column>
            <el-table-column prop="createTime" label="下单时间" width="180" align="center" />
            <el-table-column label="状态" width="120" align="center">
              <template #default="{ row }">
                <el-tag :type="getOrderStatusTag(row.status)" size="small">
                  {{getDictLabel('purchase_order_status',row.status)  }}
                </el-tag>
              </template>
            </el-table-column>
          </el-table>
          <el-empty v-if="!orderLoading && winData.length === 0" description="暂无订单记录" />
          <div style="display:flex;justify-content:flex-end;margin-top:16px" v-if="orderPage.total > 0">
            <el-pagination
              v-model:current-page="orderPage.pageNum"
              v-model:page-size="orderPage.pageSize"
              :page-sizes="[10, 20, 50]"
              :total="orderPage.total"
              layout="total, sizes, prev, pager, next"
              @current-change="fetchOrderData"
              @size-change="() => { orderPage.pageNum = 1; fetchOrderData() }"
            />
          </div>
        </el-tab-pane>

        <el-tab-pane label="主供商品目录" name="product">
          <el-table :data="supplyProductData" border stripe highlight-current-row v-loading="productLoading">
            <el-table-column type="index" label="序号" width="60" align="center" :index="(i: number) => (productPage.pageNum - 1) * productPage.pageSize + i + 1" />
            <el-table-column prop="productName" label="商品名称" min-width="150" />
            <el-table-column prop="productCode" label="商品编码" width="140" />
            <el-table-column prop="specification" label="规格" width="120" />
            <el-table-column label="供应角色" width="120" align="center">
              <template #default="{ row }">
                <el-tag v-if="row.supplierType === '0'" type="success" effect="dark" size="small">核心主供</el-tag>
                <el-tag v-else type="info" size="small">备选供应商</el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="supplyPrice" label="协议供货价(元)" width="140" align="right">
              <template #default="{ row }">{{ row.supplyPrice ? Number(row.supplyPrice).toFixed(2) : '-' }}</template>
            </el-table-column>
            <el-table-column prop="supplyCycle" label="供货周期(天)" width="120" align="center" />
          </el-table>
          <el-empty v-if="!productLoading && supplyProductData.length === 0" description="暂无绑定商品" />
          <div style="display:flex;justify-content:flex-end;margin-top:16px" v-if="productPage.total > 0">
            <el-pagination
              v-model:current-page="productPage.pageNum"
              v-model:page-size="productPage.pageSize"
              :page-sizes="[10, 20, 50]"
              :total="productPage.total"
              layout="total, sizes, prev, pager, next"
              @current-change="fetchProductData"
              @size-change="() => { productPage.pageNum = 1; fetchProductData() }"
            />
          </div>
        </el-tab-pane>

        <el-tab-pane label="账号管理" name="account">
          <div class="account-toolbar">
            <el-button v-permission="'supplier:account:edit'" type="primary" @click="showAccountDialog()">新增账号</el-button>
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
                  :disabled="!userStore.hasPermission('supplier:account:edit')"
                  @change="handleAccountStatusChange(row)"
                />
              </template>
            </el-table-column>
            <el-table-column prop="createTime" label="创建时间" width="180" align="center" />
            <el-table-column label="操作" width="200" fixed="right">
              <template #default="{ row }">
                <el-button v-permission="'supplier:account:edit'" type="primary" link size="small" @click="showAccountDialog(row)">编辑</el-button>
                <el-button v-permission="'supplier:account:edit'" type="warning" link size="small" @click="handleResetPassword(row)">重置密码</el-button>
              </template>
            </el-table-column>
          </el-table>
          <el-empty v-if="!accountLoading && accountData.length === 0" description="暂无账号数据" />
          <div style="display:flex;justify-content:flex-end;margin-top:16px" v-if="accountPage.total > 0">
            <el-pagination
              v-model:current-page="accountPage.pageNum"
              v-model:page-size="accountPage.pageSize"
              :page-sizes="[10, 20, 50]"
              :total="accountPage.total"
              layout="total, sizes, prev, pager, next"
              @current-change="fetchAccountData"
              @size-change="() => { accountPage.pageNum = 1; fetchAccountData() }"
            />
          </div>
        </el-tab-pane>

        <el-tab-pane label="企业档案信息" name="info">
          <div class="account-info-form">
            <el-form ref="formRef" :model="accountInfo" :rules="formRules" label-width="120px">
              <el-row :gutter="40">
                <el-col :span="12">
                  <el-form-item label="企业名称" prop="supplierName">
                    <el-input v-model="accountInfo.supplierName" />
                  </el-form-item>
                  <el-form-item label="供应商编码">
                    <el-input v-model="accountInfo.supplierCode" disabled />
                  </el-form-item>
                  <el-form-item label="供应商简称">
                    <el-input v-model="accountInfo.shortName" />
                  </el-form-item>
                  <el-form-item label="供应商等级" prop="level">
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
                  <el-form-item label="联系人姓名" prop="contactName">
                    <el-input v-model="accountInfo.contactName" />
                  </el-form-item>
                  <el-form-item label="联系电话" prop="contactPhone">
                    <el-input v-model="accountInfo.contactPhone" />
                  </el-form-item>
                  <el-form-item label="联系地址">
                    <el-input v-model="accountInfo.address" />
                  </el-form-item>
                  <el-form-item label="状态">
                    <el-switch
                      v-model="accountInfo.status"
                      active-value="0"
                      inactive-value="1"
                      :disabled="!userStore.hasPermission('supplier:edit')"
                      @change="handleToggleStatus"
                    />
                  </el-form-item>
                </el-col>
              </el-row>
              <el-form-item label="备注">
                <el-input v-model="accountInfo.remark" type="textarea" :rows="3" />
              </el-form-item>
              <el-form-item>
                <el-button v-permission="'supplier:edit'" type="primary" :loading="updateLoading" @click="handleUpdate">保存档案更新</el-button>
                <el-button @click="fetchSupplierInfo">重置</el-button>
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
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, onMounted, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox, FormInstance, FormRules } from 'element-plus'
import { supplierApi } from '@/api'
import PageHeader from '@/components/PageHeader.vue'
import ContentCard from '@/components/ContentCard.vue'
import StatCard from '@/components/StatCard.vue'
import { useDict } from '@/utils/dict'
import { PURCHASE_ORDER_STATUS_TAGS, getStatusTagType } from '@/utils/status'
import { useUserStore } from '@/store/user'
import type { PageResult } from '@/types'
import { getErrorMessage } from '@/utils/error'

const { getDictLabel,getDictItems } = useDict()
const userStore = useUserStore()
const route = useRoute()
const quoteLoading = ref(false)
const orderLoading = ref(false)
const productLoading = ref(false)
const accountLoading = ref(false)
const updateLoading = ref(false)
const activeTab = ref('quote')
const supplierName = ref('')
const formRef = ref<FormInstance>()
const accountFormRef = ref<FormInstance>()
const supplierId = ref(Number(route.params.id))

// 分页状态
const quotePage = reactive({ pageNum: 1, pageSize: 10, total: 0 })
const orderPage = reactive({ pageNum: 1, pageSize: 10, total: 0 })
const productPage = reactive({ pageNum: 1, pageSize: 10, total: 0 })
const accountPage = reactive({ pageNum: 1, pageSize: 10, total: 0 })

const statCards = ref([
  { label: '报价数', value: 0, color: '#3d8ee8' },
  { label: '中标订单数', value: 0, color: '#065f46' },
  { label: '供应商商品数', value: 0, color: '#0891b2' },
  { label: '评分', value: 0, color: '#7c3aed' },
])

/** 采购单状态 → 标签色，与采购单列表共用同一份映射 */
const getOrderStatusTag = (status?: string) => getStatusTagType(PURCHASE_ORDER_STATUS_TAGS, status)

interface AccountInfo {
  id: number
  supplierCode: string
  supplierName: string
  shortName: string
  level: string
  contactName: string
  contactPhone: string
  address: string
  status: string
  remark: string
}

const accountInfo = ref<AccountInfo>({
  id: 0,
  supplierCode: '',
  supplierName: '',
  shortName: '',
  level: '',
  contactName: '',
  contactPhone: '',
  address: '',
  status: '0',
  remark: ''
})

const formRules: FormRules = {
  supplierName: [{ required: true, message: '请输入企业名称', trigger: 'blur' }],
  level: [{ required: true, message: '请选择供应商等级', trigger: 'change' }],
  contactName: [{ required: true, message: '请输入联系人', trigger: 'blur' }],
  contactPhone: [
    { required: true, message: '请输入联系电话', trigger: 'blur' }
  ],
}

interface QuoteItem {
  id: number
  inquiryNo: string
  productName: string
  productCode: string
  unitPrice: number
  quantity: number
  subtotal: number
  submitTime: string
  status: string
}

interface WinItem {
  id: number
  orderNo: string
  productSummary: string
  itemCount: number
  totalAmount: number
  createTime: string
  status: string
}

interface SupplyProductItem {
  id: number
  productId: number
  productName: string
  productCode: string
  specification: string
  unit: string
  supplierType: number
  supplierTypeName: string
  supplyPrice: number
  supplyCycle: number
  status: string
}

interface SupplierAccountItem {
  id: number
  account: string
  contactName: string
  contactPhone: string
  status: string
  createTime: string
  remark: string
}

/** 供应商档案字段（详情与统计接口可能再包一层 data） */
interface SupplierProfile {
  id: number
  supplierCode: string
  supplierName: string
  shortName: string
  level: string
  contactName: string
  contactPhone: string
  address: string
  status: string
  remark: string
}

interface SupplierDetailResponse extends SupplierProfile {
  data?: SupplierProfile
}

interface SupplierStatistics {
  totalQuotes?: number
  winCount?: number
  boundProductCount?: number
  score?: number
}

interface SupplierStatisticsResponse extends SupplierStatistics {
  data?: SupplierStatistics
}

/** 账号新增/编辑表单 */
interface SupplierAccountForm {
  id: number
  supplierId: number
  account: string
  password: string
  contactName: string
  contactPhone: string
  remark: string
}


const quoteData = ref<QuoteItem[]>([])
const winData = ref<WinItem[]>([])
const supplyProductData = ref<SupplyProductItem[]>([])
const accountData = ref<SupplierAccountItem[]>([])

const accountDialogVisible = ref(false)
const isAccountEdit = ref(false)
const accountSubmitLoading = ref(false)

const initAccountFormData = (): SupplierAccountForm => ({
  id: 0,
  supplierId: supplierId.value,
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

// 获取供应商基本信息
const fetchSupplierInfo = async () => {
  const id = supplierId.value
  try {
    const res = await supplierApi.getById(id) as SupplierDetailResponse
    const data = res.data || res
    supplierName.value = data.supplierName || ''
    accountInfo.value = {
      id: data.id,
      supplierCode: data.supplierCode || '',
      supplierName: data.supplierName || '',
      shortName: data.shortName || '',
      level: data.level || '',
      contactName: data.contactName || '',
      contactPhone: data.contactPhone || '',
      address: data.address || '',
      status: data.status ?? '0',
      remark: data.remark || ''
    }
  } catch (error) {
    console.error('获取供应商详情失败:', error)
    ElMessage.error('获取供应商详情失败')
  }
}

// 获取统计数据（调用后端接口）
const fetchStatistics = async () => {
  try {
    const res = await supplierApi.getStatistics(supplierId.value) as SupplierStatisticsResponse
    const data = res.data || res
    statCards.value = [
      { label: '报价数', value: data.totalQuotes ?? 0, color: '#3d8ee8' },
      { label: '中标订单数', value: data.winCount ?? 0, color: '#065f46' },
      { label: '供应商商品数', value: data.boundProductCount ?? 0, color: '#0891b2' },
      { label: '评分', value: data.score ?? 0, color: '#7c3aed' },
    ]
  } catch (error) {
    console.error('获取统计数据失败:', error)
  }
}

// 获取报价记录（分页）
const fetchQuoteData = async () => {
  quoteLoading.value = true
  try {
    const res = await supplierApi.getQuoteRecords(supplierId.value, { pageNum: quotePage.pageNum, pageSize: quotePage.pageSize }) as PageResult<QuoteItem>
    quoteData.value = res.records || []
    quotePage.total = res.total || 0
  } catch (error) {
    console.error('获取报价记录失败:', error)
  } finally {
    quoteLoading.value = false
  }
}

// 获取订单记录（分页）
const fetchOrderData = async () => {
  orderLoading.value = true
  try {
    const res = await supplierApi.getOrderRecords(supplierId.value, { pageNum: orderPage.pageNum, pageSize: orderPage.pageSize }) as PageResult<WinItem>
    winData.value = res.records || []
    orderPage.total = res.total || 0
  } catch (error) {
    console.error('获取订单记录失败:', error)
  } finally {
    orderLoading.value = false
  }
}

// 获取主供商品（分页）
const fetchProductData = async () => {
  productLoading.value = true
  try {
    const res = await supplierApi.getBoundProductsPaged(supplierId.value, { pageNum: productPage.pageNum, pageSize: productPage.pageSize }) as PageResult<SupplyProductItem>
    supplyProductData.value = res.records || []
    productPage.total = res.total || 0
  } catch (error) {
    console.error('获取绑定商品失败:', error)
  } finally {
    productLoading.value = false
  }
}

// 获取账号列表（分页）
const fetchAccountData = async () => {
  accountLoading.value = true
  try {
    const res = await supplierApi.getAccountList(supplierId.value, { pageNum: accountPage.pageNum, pageSize: accountPage.pageSize }) as PageResult<SupplierAccountItem>
    accountData.value = res.records || []
    accountPage.total = res.total || 0
  } catch (error) {
    console.error('获取账号列表失败:', error)
    ElMessage.error('获取账号列表失败')
  } finally {
    accountLoading.value = false
  }
}

// Tab切换监听
watch(activeTab, (tabName) => {
  if (tabName === 'quote') {
    fetchQuoteData()
  } else if (tabName === 'win') {
    fetchOrderData()
  } else if (tabName === 'product') {
    fetchProductData()
  } else if (tabName === 'account') {
    fetchAccountData()
  }
})

const handleUpdate = async () => {
  if (!formRef.value) return
  await formRef.value.validate(async (valid) => {
    if (!valid) return
    updateLoading.value = true
    try {
      await supplierApi.update(accountInfo.value)
      ElMessage.success('供应商档案信息已成功更新')
      fetchSupplierInfo()
    } catch (error) {
      ElMessage.error(getErrorMessage(error, '更新失败'))
    } finally {
      updateLoading.value = false
    }
  })
}

const handleToggleStatus = async () => {
  try {
    await supplierApi.toggleStatus(accountInfo.value.id, accountInfo.value.status)
    ElMessage.success(`供应商已${accountInfo.value.status === '0' ? '启用' : '禁用'}`)
  } catch (error) {
    accountInfo.value.status = accountInfo.value.status === '0' ? '1' : '0'
    ElMessage.error(getErrorMessage(error, '状态更新失败'))
  }
}

const showAccountDialog = (row?: SupplierAccountItem) => {
  if (row) {
    isAccountEdit.value = true
    accountFormData.value = {
      id: row.id,
      supplierId: supplierId.value,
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
        await supplierApi.updateAccount(accountFormData.value)
        ElMessage.success('账号信息已更新')
      } else {
        await supplierApi.saveAccount(supplierId.value, accountFormData.value)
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

const handleAccountStatusChange = async (row: SupplierAccountItem) => {
  try {
    await supplierApi.toggleAccountStatus(row.id, row.status)
    ElMessage.success(`账号已${row.status === '0' ? '启用' : '禁用'}`)
  } catch (error) {
    row.status = row.status === '0' ? '1' : '0'
    ElMessage.error(getErrorMessage(error, '状态更新失败'))
  }
}

const handleResetPassword = async (row: SupplierAccountItem) => {
  try {
    await ElMessageBox.confirm(`确认要重置账号【${row.account}】的密码吗？\n重置后将生成一个新的随机密码`, '重置密码', {
      type: 'warning'
    })
    const newPassword = await supplierApi.resetAccountPassword(row.id)
    await ElMessageBox.alert(`新密码：${newPassword}\n请立即告知账号使用人，关闭后将无法再次查看`, '密码已重置', {
      type: 'success'
    })
  } catch (error) {
    if (error !== 'cancel') {
      ElMessage.error(getErrorMessage(error, '操作失败'))
    }
  }
}

// 同一路由下切换供应商时组件会被复用，需要按新 id 重新加载
watch(() => route.params.id, (id) => {
  if (!id) return
  supplierId.value = Number(id)
  fetchSupplierInfo()
  fetchStatistics()
  if (activeTab.value === 'quote') {
    fetchQuoteData()
  } else if (activeTab.value === 'win') {
    fetchOrderData()
  } else if (activeTab.value === 'product') {
    fetchProductData()
  } else if (activeTab.value === 'account') {
    fetchAccountData()
  }
})

onMounted(() => {
  fetchSupplierInfo()   // 获取供应商基本信息
  fetchStatistics()     // 获取统计数据
  fetchQuoteData()      // 默认加载第一个Tab（历史报价记录）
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
</style>