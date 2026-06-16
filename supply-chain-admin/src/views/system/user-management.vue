<template>
  <div class="user-management">
    <PageHeader title="用户管理" description="管理系统内部人员账号、角色分配及使用状态" />

    <ContentCard>
      <div class="filter-bar">
        <el-input v-model="filter.keyword" placeholder="用户名/姓名" clearable style="width:250px" @keyup.enter="fetchData" />
        <el-input v-model="filter.phone" placeholder="手机号" clearable style="width:250px" @keyup.enter="fetchData" />
        <el-select v-model="filter.roleId" placeholder="选择角色" clearable style="width:250px">
          <el-option v-for="role in roleList" :key="role.id" :label="role.roleName" :value="role.id" />
        </el-select>
        <el-select v-model="filter.status" placeholder="状态" clearable style="width:250px">
          <el-option label="全部" value="" />
          <el-option
              v-for="item in getDictItems('common_status')"
              :key="item.itemCode"
              :label="item.itemLabel"
              :value="item.itemValue"
          />
        </el-select>
        <el-button type="primary" @click="fetchData">查询</el-button>
        <el-button @click="resetFilter">重置</el-button>
      </div>
      <div class="toolbar">
        <el-button type="primary" @click="showDialog()">新增用户</el-button>
      </div>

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
            <el-button link type="primary" size="small" @click="showDialog(row)">编辑</el-button>
            <el-button link type="warning" size="small" @click="handleResetPwd(row)">重置密码</el-button>
            <el-button link :type="row.status === '0' ? 'danger' : 'success'" size="small" @click="handleToggleStatus(row)">
              {{ row.status === '0' ? '禁用' : '启用' }}
            </el-button>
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
        <el-form-item label="邮箱">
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
import { ref, reactive, onMounted } from 'vue'
import { ElMessage, ElMessageBox, FormInstance, FormRules } from 'element-plus'
import { systemApi } from '@/api'
import PageHeader from '@/components/PageHeader.vue'
import ContentCard from '@/components/ContentCard.vue'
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

const pageParam = reactive({
  pageNum: 1,
  pageSize: 10
})

const filter = reactive({
  keyword: '',
  phone: '',
  roleId: null as number | null,
  status: null as number | null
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
  roleId: [{ required: true, message: '请选择角色', trigger: 'change' }]
}

const tableData = ref<SysUser[]>([])
const roleList = ref<SysRole[]>([])

const getRoleName = (roleId: number | null) => {
  if (!roleId) return '-'
  const role = roleList.value.find(r => r.id === roleId)
  return role ? role.roleName : '-'
}

const fetchData = async () => {
  loading.value = true
  try {
    const params: any = { ...pageParam }
    if (filter.keyword) params.keyword = filter.keyword
    if (filter.phone) params.phone = filter.phone
    if (filter.roleId !== null) params.roleId = filter.roleId
    if (filter.status !== null) params.status = filter.status
    const res:any = await systemApi.getUserList(params)
    tableData.value = res.records || []
    total.value = res.total || 0
  } catch (error) {
    console.error('获取用户列表失败:', error)
    ElMessage.error('获取用户列表失败')
  } finally {
    loading.value = false
  }
}

const fetchRoles = async () => {
  try {
    const res:any = await systemApi.getAllRoles()
    roleList.value = res || []
  } catch (error) {
    console.error('获取角色列表失败:', error)
  }
}

const resetFilter = () => {
  Object.assign(filter, { keyword: '', phone: '', roleId: null, status: null })
  pageParam.pageNum = 1
  fetchData()
}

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
    } catch (error: any) {
      ElMessage.error(error.message || '操作失败')
    } finally {
      submitLoading.value = false
    }
  })
}

const handleResetPwd = (row: SysUser) => {
  ElMessageBox.confirm(`确认要重置用户【${row.username}】的密码吗？\n重置后密码将恢复为默认密码：123456`, '重置密码', {
    type: 'warning'
  }).then(async () => {
    try {
      await systemApi.resetPassword(row.id!)
      ElMessage.success('密码已重置为123456')
    } catch (error: any) {
      ElMessage.error(error.message || '操作失败')
    }
  }).catch(() => {})
}

const handleToggleStatus = (row: SysUser) => {
  const action = row.status === '0' ? '禁用' : '启用'
  ElMessageBox.confirm(`确认要${action}用户【${row.username}】吗？`, '提示', {
    type: row.status === '0' ? 'warning' : 'info'
  }).then(async () => {
    try {
      await systemApi.toggleUserStatus(row.id!)
      ElMessage.success(`用户已${action}`)
      fetchData()
    } catch (error: any) {
      ElMessage.error(error.message || '操作失败')
    }
  }).catch(() => {})
}

const handleDelete = (row: SysUser) => {
  ElMessageBox.confirm(`确认要删除用户【${row.username}】吗？此操作不可恢复。`, '删除确认', {
    type: 'error'
  }).then(async () => {
    try {
      await systemApi.deleteUser(row.id!)
      ElMessage.success('用户已删除')
      fetchData()
    } catch (error: any) {
      ElMessage.error(error.message || '删除失败')
    }
  }).catch(() => {})
}

onMounted(() => {
  fetchData()
  fetchRoles()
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