<template>
  <div class="role-management">
    <PageHeader title="角色管理" description="管理系统功能访问权限组，定义不同岗位的业务范围" />

    <ContentCard>
      <div class="filter-bar">
        <el-input v-model="filter.keyword" placeholder="角色名称/编码" style="width:250px" clearable @keyup.enter="fetchData" />
        <el-select v-model="filter.status" placeholder="状态" style="width:250px" clearable >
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
        <el-button type="primary" @click="showDialog()">新增角色</el-button>
      </div>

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
            <el-button link type="primary" size="small" @click="showDialog(row)">编辑</el-button>
            <el-button link type="primary" size="small" @click="showPermissionDialog(row)">功能权限</el-button>
            <el-button link :type="row.status === 0 ? 'danger' : 'success'" size="small" @click="handleToggleStatus(row)">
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
          @size-change="fetchData"
          @current-change="fetchData"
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
          node-key="id"
          :default-expand-all="true"
          :default-checked-keys="checkedKeys"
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
import { ref, reactive, onMounted, nextTick } from 'vue'
import { ElMessage, ElMessageBox, FormInstance, FormRules } from 'element-plus'
import { systemApi } from '@/api'
import PageHeader from '@/components/PageHeader.vue'
import ContentCard from '@/components/ContentCard.vue'
import { useDict } from '@/utils/dict'

const { getDictLabel,getDictItems } = useDict()
const loading = ref(false)
const submitLoading = ref(false)
const dialogVisible = ref(false)
const permissionDialogVisible = ref(false)
const isEdit = ref(false)
const formRef = ref<FormInstance>()
const treeRef = ref<any>()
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
const checkedKeys = ref<number[]>([])

const fetchData = async () => {
  loading.value = true
  try {
    const params: any = { ...pageParam }
    if (filter.keyword) params.keyword = filter.keyword
    if (filter.status !== null) params.status = filter.status
    const res:any = await systemApi.getRoleList(params)
    tableData.value = res.records || []
    total.value = res.total || 0
  } catch (error) {
    console.error('获取角色列表失败:', error)
    ElMessage.error('获取角色列表失败')
  } finally {
    loading.value = false
  }
}

const fetchPermissions = async () => {
  try {
    // 使用菜单树接口获取所有资源（目录、菜单、按钮）
    const res:any = await systemApi.getMenuTree()
    permissionTree.value = res || []
    if (permissionTree.value.length === 0) {
      ElMessage.warning('暂无可分配的功能权限，请先在菜单管理中配置')
    }
  } catch (error) {
    console.error('获取菜单树失败:', error)
    ElMessage.error('获取菜单树失败')
    permissionTree.value = []
  }
}

const resetFilter = () => {
  Object.assign(filter, { keyword: '', status: null })
  pageParam.pageNum = 1
  fetchData()
}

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
    } catch (error: any) {
      ElMessage.error(error.message || '操作失败')
    } finally {
      submitLoading.value = false
    }
  })
}

const handleToggleStatus = (row: SysRole) => {
  const action = row.status === '0' ? '禁用' : '启用'
  ElMessageBox.confirm(`确认要${action}角色【${row.roleName}】吗？`, '提示', {
    type: row.status === '0' ? 'warning' : 'info'
  }).then(async () => {
    try {
      await systemApi.toggleRoleStatus(row.id!)
      ElMessage.success(`角色已${action}`)
      fetchData()
    } catch (error: any) {
      ElMessage.error(error.message || '操作失败')
    }
  }).catch(() => {})
}

const showPermissionDialog = async (row: SysRole) => {
  currentRole.value = row
  permissionDialogVisible.value = true
  
  try {
    // 1. 加载菜单树
    await fetchPermissions()
    
    // 2. 加载已分配的菜单ID列表
    const res = await systemApi.getAssignedMenus(row.id)
    const assignedMenuIds = res || []
    
    console.log('[权限分配] 开始回显，角色:', row.roleName, '已分配菜单:', assignedMenuIds)
    
    // 3. 使用 setCheckedKeys 方法设置选中状态（必须在树渲染完成后）
    await nextTick()
    if (treeRef.value && assignedMenuIds.length > 0) {
      // 第二个参数 false 表示不触发父子联动，精确还原保存的状态
      treeRef.value.setCheckedKeys(assignedMenuIds, false)
      console.log('[权限分配] 已设置选中节点，数量:', assignedMenuIds.length)
    } else {
      console.warn('[权限分配] 树引用不存在或没有已分配的菜单')
    }
  } catch (error: any) {
    console.error('[权限分配] 加载失败:', error)
    ElMessage.error(error.message || '加载权限失败')
  }
}

const handleSavePermissions = async () => {
  if (!currentRole.value?.id) return
  submitLoading.value = true
  try {
    // 只获取真正选中的节点ID（不包括半选中的父节点）
    const checkedKeys = treeRef.value?.getCheckedKeys() || []
    
    console.log('[权限分配] 保存选中节点:', checkedKeys)
    
    // 直接传数组给后端
    await systemApi.assignPermissions(currentRole.value.id, checkedKeys)
    
    ElMessage.success('权限分配成功')
    permissionDialogVisible.value = false
  } catch (error: any) {
    ElMessage.error(error.message || '操作失败')
  } finally {
    submitLoading.value = false
  }
}

onMounted(() => {
  fetchData()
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

.permission-tree-container {
  max-height: 400px;
  overflow-y: auto;
  border: 1px solid #ebeef5;
  padding: 12px;
  border-radius: 4px;
}
</style>