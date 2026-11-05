<template>
  <div class="user-management">
    <PageHeader title="用户管理" description="管理系统内部人员账号、角色分配及使用状态" />

    <ContentCard>
      <FilterBar>
        <el-input v-model="filter.keyword" placeholder="用户名/姓名" clearable style="width: 200px" @keyup.enter="handleSearch" />
        <el-input v-model="filter.phone" placeholder="手机号" clearable style="width: 180px" @keyup.enter="handleSearch" />
        <el-select v-model="filter.roleId" placeholder="选择角色" clearable style="width: 160px">
          <el-option v-for="role in roleList" :key="role.id" :label="role.roleName" :value="role.id" />
        </el-select>
        <el-select v-model="filter.status" placeholder="状态" clearable style="width: 120px">
          <el-option label="全部" value="" />
          <el-option
              v-for="item in getDictItems('common_status')"
              :key="item.itemCode"
              :label="item.itemLabel"
              :value="item.itemValue"
          />
        </el-select>
        <template #extra>
          <el-button type="primary" @click="handleSearch">查询</el-button>
          <el-button @click="resetFilter">重置</el-button>
          <el-button v-permission="'system:user:add'" type="success" @click="showDialog()">新增用户</el-button>
        </template>
      </FilterBar>

      <el-table :data="tableData" border stripe v-loading="loading" highlight-current-row>
        <el-table-column type="index" label="序号" width="60" align="center" />
        <el-table-column prop="username" label="用户名" min-width="100" />
        <el-table-column prop="realName" label="真实姓名" min-width="100" />
        <el-table-column prop="phone" label="手机号" width="120" />
        <el-table-column prop="email" label="邮箱" min-width="160" />
        <el-table-column label="角色" width="120" align="center">
          <template #default="{ row }">
            <el-tag size="small">{{ getRoleName(row.roleId) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="80" align="center">
          <template #default="{ row }">
            <el-tag :type="row.status === '0' ? 'success' : 'danger'" size="small">
              {{ getDictLabel('common_status',row.status) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="createTime" label="创建时间" width="170" align="center" />
        <el-table-column label="操作" width="250" fixed="right">
          <template #default="{ row }">
            <el-button v-permission="'system:user:edit'" link type="primary" size="small" @click="showDialog(row)">编辑</el-button>
            <el-button v-permission="'system:user:reset-password'" link type="warning" size="small" @click="handleResetPwd(row)">重置密码</el-button>
            <el-button v-permission="'system:user:edit'" link :type="row.status === '0' ? 'danger' : 'success'" size="small" @click="handleToggleStatus(row)">
              {{ row.status === '0' ? '禁用' : '启用' }}
            </el-button>
            <el-button v-permission="'system:user:delete'" link type="danger" size="small" @click="handleDelete(row)">删除</el-button>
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

    <el-dialog v-model="dialogVisible" :title="isEdit ? '编辑用户' : '新增用户'" width="500px" destroy-on-close>
      <el-form ref="formRef" :model="formData" :rules="formRules" label-width="100px">
        <el-form-item label="用户名" prop="username">
          <el-input v-model="formData.username" placeholder="请输入用户名" :disabled="isEdit" />
        </el-form-item>
        <el-form-item v-if="!isEdit" label="登录密码" prop="password">
          <el-input v-model="formData.password" type="password" placeholder="请输入登录密码" show-password />
        </el-form-item>
        <el-form-item label="真实姓名" prop="realName">
          <el-input v-model="formData.realName" placeholder="请输入真实姓名" />
        </el-form-item>
        <el-form-item label="手机号" prop="phone">
          <el-input v-model="formData.phone" placeholder="请输入手机号" />
        </el-form-item>
        <el-form-item label="邮箱" prop="email">
          <el-input v-model="formData.email" placeholder="请输入邮箱" />
        </el-form-item>
        <el-form-item label="角色" prop="roleId">
          <el-select v-model="formData.roleId" placeholder="请选择角色" style="width:100%">
            <el-option v-for="role in roleList" :key="role.id" :label="role.roleName" :value="role.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="状态">
          <el-radio-group v-model="formData.status">
            <el-radio v-for="item in getDictItems('common_status')" :key="item.itemCode"
                      :value="item.itemCode">{{item.itemLabel}}</el-radio>
          </el-radio-group>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitLoading" @click="handleSubmit">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
/**
 * 用户管理页：内部人员账号维护（新增/编辑/删除）、角色分配、密码重置与启停。
 * 数据来源：systemApi.getUserList / getAllRoles / saveUser / updateUser / resetPassword / toggleUserStatus / deleteUser。
 */
import { ref, reactive, onMounted } from 'vue'
import { ElMessage, ElMessageBox, FormInstance, FormRules } from 'element-plus'
import { systemApi } from '@/api'
import PageHeader from '@/components/PageHeader.vue'
import ContentCard from '@/components/ContentCard.vue'
import FilterBar from '@/components/FilterBar.vue'
import { useDict } from '@/utils/dict'

const { getDictLabel,getDictItems } = useDict()
const loading = ref(false)
const submitLoading = ref(false)
const dialogVisible = ref(false)
const isEdit = ref(false)
const formRef = ref<FormInstance>()
const total = ref(0)

interface SysUser {
  id?: number
  username: string
  password?: string
  realName: string
  phone: string
  email: string
  roleId: number | null
  status: string
  createTime?: string
}

interface SysRole {
  id: number
  roleName: string
  roleCode: string
}

/** 用户列表查询参数 */
interface UserQuery {
  pageNum: number
  pageSize: number
  keyword?: string
  phone?: string
  roleId?: number
  status?: string
}

/** 分页响应 */
interface PageResult<T> {
  records?: T[]
  total?: number
}

const pageParam = reactive({
  pageNum: 1,
  pageSize: 10
})

const filter = reactive({
  keyword: '',
  phone: '',
  roleId: null as number | null,
  status: null as string | null
})

const initFormData = (): SysUser => ({
  username: '',
  password: '',
  realName: '',
  phone: '',
  email: '',
  roleId: null,
  status: '0'
})

const formData = reactive<SysUser>(initFormData())

const formRules: FormRules = {
  username: [{ required: true, message: '请输入用户名', trigger: 'blur' }],
  password: [{ required: true, message: '请输入登录密码', trigger: 'blur' }],
  realName: [{ required: true, message: '请输入真实姓名', trigger: 'blur' }],
  phone: [
    { required: true, message: '请输入手机号', trigger: 'blur' },
    { pattern: /^1[3-9]\d{9}$/, message: '请输入正确的手机号', trigger: 'blur' }
  ],
  // Y07：邮箱与手机号、组织联系电话统一走格式校验；选填但填了必须合法
  email: [{ type: 'email', message: '请输入正确的邮箱地址', trigger: 'blur' }],
  roleId: [{ required: true, message: '请选择角色', trigger: 'change' }]
}

const tableData = ref<SysUser[]>([])
const roleList = ref<SysRole[]>([])

/** 角色 ID → 角色名称 */
const getRoleName = (roleId: number | null) => {
  if (!roleId) return '-'
  const role = roleList.value.find(r => r.id === roleId)
  return role ? role.roleName : '-'
}

/** 组合筛选与分页条件拉取用户列表 */
const fetchData = async () => {
  loading.value = true
  try {
    const params: UserQuery = { ...pageParam }
    if (filter.keyword) params.keyword = filter.keyword
    if (filter.phone) params.phone = filter.phone
    if (filter.roleId !== null) params.roleId = filter.roleId
    if (filter.status !== null) params.status = filter.status
    const res = (await systemApi.getUserList(params)) as PageResult<SysUser> | null
    tableData.value = res?.records || []
    total.value = res?.total || 0
  } catch {
    // 错误提示由 request 拦截器统一弹出，页面不再重复 toast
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

/** 拉取全部角色供下拉选择（失败时保持为空） */
const fetchRoles = async () => {
  try {
    const res = (await systemApi.getAllRoles()) as SysRole[] | null
    roleList.value = res || []
  } catch {
    // 角色列表加载失败时下拉为空，不阻断主列表
  }
}

/** 重置筛选条件并重新查询 */
const resetFilter = () => {
  Object.assign(filter, { keyword: '', phone: '', roleId: null, status: null })
  pageParam.pageNum = 1
  fetchData()
}

/** 打开新增/编辑弹窗（传 row 为编辑回填） */
const showDialog = (row?: SysUser) => {
  if (row) {
    isEdit.value = true
    Object.assign(formData, {
      id: row.id,
      username: row.username,
      password: '',
      realName: row.realName,
      phone: row.phone,
      email: row.email,
      roleId: row.roleId,
      status: row.status
    })
  } else {
    isEdit.value = false
    Object.assign(formData, initFormData())
  }
  dialogVisible.value = true
}

/** 校验并提交用户新增/编辑 */
const handleSubmit = async () => {
  if (!formRef.value) return
  await formRef.value.validate(async (valid) => {
    if (!valid) return
    submitLoading.value = true
    try {
      if (isEdit.value) {
        await systemApi.updateUser({
          id: formData.id!,
          realName: formData.realName,
          phone: formData.phone,
          email: formData.email,
          roleId: formData.roleId!,
          status: formData.status
        })
        ElMessage.success('用户信息已更新')
      } else {
        await systemApi.saveUser({
          username: formData.username,
          password: formData.password!,
          realName: formData.realName,
          phone: formData.phone,
          email: formData.email,
          roleId: formData.roleId!,
          status: formData.status
        })
        ElMessage.success('用户已新增')
      }
      dialogVisible.value = false
      fetchData()
    } catch (error) {
      // 错误提示由 request 拦截器统一弹出，页面不再重复 toast
    } finally {
      submitLoading.value = false
    }
  })
}

/** 重置用户密码为随机密码（确认后调接口） */
const handleResetPwd = (row: SysUser) => {
  ElMessageBox.confirm(`确认要重置用户【${row.username}】的密码吗？\n重置后将生成一个新的随机密码`, '重置密码', {
    type: 'warning'
  }).then(async () => {
    try {
      const newPassword = await systemApi.resetPassword(row.id!)
      await ElMessageBox.alert(`新密码：${newPassword}\n请立即告知账号使用人，关闭后将无法再次查看`, '密码已重置', {
        type: 'success'
      })
    } catch (error) {
      // 错误提示由 request 拦截器统一弹出，页面不再重复 toast
    }
  }).catch(() => {})
}

/** 启用/禁用用户（确认后调接口） */
const handleToggleStatus = (row: SysUser) => {
  const action = row.status === '0' ? '禁用' : '启用'
  ElMessageBox.confirm(`确认要${action}用户【${row.username}】吗？`, '提示', {
    type: row.status === '0' ? 'warning' : 'info'
  }).then(async () => {
    try {
      await systemApi.toggleUserStatus(row.id!)
      ElMessage.success(`用户已${action}`)
      fetchData()
    } catch (error) {
      // 错误提示由 request 拦截器统一弹出，页面不再重复 toast
    }
  }).catch(() => {})
}

/** 删除用户（不可恢复，确认后调接口） */
const handleDelete = (row: SysUser) => {
  ElMessageBox.confirm(`确认要删除用户【${row.username}】吗？此操作不可恢复。`, '删除确认', {
    type: 'error'
  }).then(async () => {
    try {
      await systemApi.deleteUser(row.id!)
      ElMessage.success('用户已删除')
      fetchData()
    } catch (error) {
      // 错误提示由 request 拦截器统一弹出，页面不再重复 toast
    }
  }).catch(() => {})
}

onMounted(() => {
  fetchData()
  fetchRoles()
})
</script>

<style scoped lang="scss">
</style>