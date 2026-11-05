<template>
  <div class="role-management">
    <PageHeader title="角色管理" description="管理系统功能访问权限组，定义不同岗位的业务范围" />

    <ContentCard>
      <FilterBar>
        <el-input v-model="filter.keyword" placeholder="角色名称/编码" style="width: 200px" clearable @keyup.enter="handleSearch" />
        <el-select v-model="filter.status" placeholder="状态" style="width: 120px" clearable >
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
          <el-button v-permission="'system:role:add'" type="success" @click="showDialog()">新增角色</el-button>
        </template>
      </FilterBar>

      <el-table :data="tableData" border stripe v-loading="loading" highlight-current-row>
        <el-table-column type="index" label="序号" width="60" align="center" />
        <el-table-column prop="roleName" label="角色名称" min-width="150" />
        <el-table-column prop="roleCode" label="角色编码" min-width="150" />
        <el-table-column prop="description" label="描述" min-width="200" show-overflow-tooltip />
        <el-table-column label="状态" width="100" align="center">
          <template #default="{ row }">
            <el-tag :type="row.status === '0' ? 'success' : 'danger'" size="small">
              {{ getDictLabel('common_status', row.status) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="sortOrder" label="排序" width="80" align="center" />
        <el-table-column prop="createTime" label="创建时间" width="170" align="center" />
        <el-table-column label="操作" width="200" fixed="right">
          <template #default="{ row }">
            <el-button v-permission="'system:role:edit'" link type="primary" size="small" @click="showDialog(row)">编辑</el-button>
            <el-button v-permission="'system:role:assign'" link type="primary" size="small" @click="showPermissionDialog(row)">功能权限</el-button>
            <el-button v-permission="'system:role:edit'" link :type="row.status === '0' ? 'danger' : 'success'" size="small" @click="handleToggleStatus(row)">
              {{ row.status === '0' ? '禁用' : '启用' }}
            </el-button>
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

    <el-dialog v-model="dialogVisible" :title="isEdit ? '编辑角色' : '新增角色'" width="500px" destroy-on-close>
      <el-form ref="formRef" :model="formData" :rules="formRules" label-width="100px">
        <el-form-item label="角色名称" prop="roleName">
          <el-input v-model="formData.roleName" placeholder="请输入角色名称" />
        </el-form-item>
        <el-form-item label="角色编码" prop="roleCode">
          <el-input v-model="formData.roleCode" placeholder="请输入角色编码" :disabled="isEdit" />
        </el-form-item>
        <el-form-item label="描述说明">
          <el-input v-model="formData.description" type="textarea" :rows="3" placeholder="请输入角色描述" />
        </el-form-item>
        <el-form-item label="排序号">
          <el-input-number v-model="formData.sortOrder" :min="0" :max="999" />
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
        <el-button type="primary" :loading="submitLoading" @click="handleSubmit">确定</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="permissionDialogVisible" :title="'分配功能权限 - ' + currentRole?.roleName" width="600px" destroy-on-close>
      <div class="permission-tree-container">
        <el-tree
          ref="treeRef"
          :data="permissionTree"
          :props="{ label: 'menuName', children: 'children' }"
          show-checkbox
          check-strictly
          node-key="id"
          :default-expand-all="true"
        />
      </div>
      <template #footer>
        <el-button @click="permissionDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitLoading" @click="handleSavePermissions">保存权限</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
/**
 * 角色管理页：角色新增/编辑与启用开关，以及基于菜单树的功能权限分配。
 * 数据来源：systemApi.getRoleList / saveRole / updateRole / toggleRoleStatus / getMenuTree / getAssignedMenus / assignPermissions。
 */
import { ref, reactive, onMounted, nextTick } from 'vue'
import { ElMessage, ElMessageBox, FormInstance, FormRules } from 'element-plus'
import type { ElTree } from 'element-plus'
import { systemApi } from '@/api'
import PageHeader from '@/components/PageHeader.vue'
import ContentCard from '@/components/ContentCard.vue'
import FilterBar from '@/components/FilterBar.vue'
import { useDict } from '@/utils/dict'
import { useUserStore } from '@/store/user'

const userStore = useUserStore()
const { getDictLabel,getDictItems } = useDict()
const loading = ref(false)
const submitLoading = ref(false)
const dialogVisible = ref(false)
const permissionDialogVisible = ref(false)
const isEdit = ref(false)
const formRef = ref<FormInstance>()
const treeRef = ref<InstanceType<typeof ElTree>>()
const total = ref(0)

interface SysRole {
  id?: number
  roleName: string
  roleCode: string
  description: string
  status: string
  sortOrder: number
  createTime?: string
}

interface Menu {
  id: number
  menuName: string
  menuCode: string
  menuType: string
  children?: Menu[]
}

/** 角色列表查询参数 */
interface RoleQuery {
  pageNum: number
  pageSize: number
  keyword?: string
  status?: string | null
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
  status: null as string | null
})

const initFormData = (): SysRole => ({
  roleName: '',
  roleCode: '',
  description: '',
  status: '0',
  sortOrder: 0
})

const formData = reactive<SysRole>(initFormData())

const formRules: FormRules = {
  roleName: [{ required: true, message: '请输入角色名称', trigger: 'blur' }],
  roleCode: [{ required: true, message: '请输入角色编码', trigger: 'blur' }]
}

const tableData = ref<SysRole[]>([])
const currentRole = ref<SysRole | null>(null)
const permissionTree = ref<Menu[]>([])

/** 组合筛选与分页条件拉取角色列表 */
const fetchData = async () => {
  loading.value = true
  try {
    const params: RoleQuery = { ...pageParam }
    if (filter.keyword) params.keyword = filter.keyword
    if (filter.status !== null) params.status = filter.status
    const res = (await systemApi.getRoleList(params)) as PageResult<SysRole> | null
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

/** 拉取菜单树作为权限分配数据源 */
const fetchPermissions = async () => {
  try {
    // 使用菜单树接口获取所有资源（目录、菜单、按钮）
    const res = (await systemApi.getMenuTree()) as Menu[] | null
    permissionTree.value = res || []
    if (permissionTree.value.length === 0) {
      ElMessage.warning('暂无可分配的功能权限，请先在菜单管理中配置')
    }
  } catch {
    permissionTree.value = []
  }
}

/** 重置筛选条件并重新查询 */
const resetFilter = () => {
  Object.assign(filter, { keyword: '', status: null })
  pageParam.pageNum = 1
  fetchData()
}

/** 打开新增/编辑弹窗（传 row 为编辑回填） */
const showDialog = (row?: SysRole) => {
  if (row) {
    isEdit.value = true
    Object.assign(formData, {
      id: row.id,
      roleName: row.roleName,
      roleCode: row.roleCode,
      description: row.description,
      status: row.status,
      sortOrder: row.sortOrder
    })
  } else {
    isEdit.value = false
    Object.assign(formData, initFormData())
  }
  dialogVisible.value = true
}

/** 校验并提交角色新增/编辑 */
const handleSubmit = async () => {
  if (!formRef.value) return
  await formRef.value.validate(async (valid) => {
    if (!valid) return
    submitLoading.value = true
    try {
      if (isEdit.value) {
        await systemApi.updateRole({
          id: formData.id!,
          roleName: formData.roleName,
          description: formData.description,
          status: formData.status,
          sortOrder: formData.sortOrder
        })
        ElMessage.success('角色信息已更新')
      } else {
        await systemApi.saveRole({
          roleName: formData.roleName,
          roleCode: formData.roleCode,
          description: formData.description,
          status: formData.status,
          sortOrder: formData.sortOrder
        })
        ElMessage.success('角色已新增')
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

/** 启用/禁用角色（确认后调接口） */
const handleToggleStatus = (row: SysRole) => {
  const action = row.status === '0' ? '禁用' : '启用'
  ElMessageBox.confirm(`确认要${action}角色【${row.roleName}】吗？`, '提示', {
    type: row.status === '0' ? 'warning' : 'info'
  }).then(async () => {
    try {
      await systemApi.toggleRoleStatus(row.id!)
      ElMessage.success(`角色已${action}`)
      fetchData()
    } catch (error) {
      // 错误提示由 request 拦截器统一弹出，页面不再重复 toast
    }
  }).catch(() => {})
}

/** 打开权限分配弹窗：加载菜单树与已分配菜单并回显勾选 */
const showPermissionDialog = async (row: SysRole) => {
  currentRole.value = row
  permissionDialogVisible.value = true

  try {
    await fetchPermissions()

    const assignedMenuIds = ((await systemApi.getAssignedMenus(row.id)) as number[] | null) || []

    // 独立勾选模式下按已存ID精确回显，必须等树渲染完成
    await nextTick()
    if (treeRef.value) {
      treeRef.value.setCheckedKeys(assignedMenuIds, false)
    }
  } catch (error) {
    // 错误提示由 request 拦截器统一弹出，页面不再重复 toast
  }
}

/** 保存角色的功能权限分配 */
const handleSavePermissions = async () => {
  if (!currentRole.value?.id) return
  submitLoading.value = true
  try {
    // 独立勾选模式下，勾选结果即最终授权范围；后端会再补齐上级菜单
    const checkedMenuIds = (treeRef.value?.getCheckedKeys() || []) as number[]

    await systemApi.assignPermissions(currentRole.value.id, checkedMenuIds)

    ElMessage.success('权限分配成功')
    permissionDialogVisible.value = false

    // 若改的是当前账号所属角色，权限与菜单要立即生效，否则页面还按旧权限渲染
    const permissionsBefore = JSON.stringify(userStore.permissions)
    const menusBefore = JSON.stringify(userStore.menus)
    await userStore.fetchUserMenusAndPermissions()
    if (JSON.stringify(userStore.permissions) !== permissionsBefore
        || JSON.stringify(userStore.menus) !== menusBefore) {
      window.location.reload()
    }
  } catch (error) {
    // 错误提示由 request 拦截器统一弹出，页面不再重复 toast
  } finally {
    submitLoading.value = false
  }
}

onMounted(() => {
  fetchData()
})
</script>

<style scoped lang="scss">
.permission-tree-container {
  max-height: 400px;
  overflow-y: auto;
  border: 1px solid #ebeef5;
  padding: 12px;
  border-radius: 4px;
}
</style>