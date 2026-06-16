<template>
  <div class="menu-management">
    <PageHeader title="菜单管理" description="配置系统左侧导航菜单、路由路径及关联权限标识" />

    <ContentCard>
      <div class="toolbar">
        <el-button type="primary" @click="showDialog()">新增一级菜单</el-button>
      </div>

      <el-table
        :data="tableData"
        border
        row-key="id"
        default-expand-all
        v-loading="loading"
        highlight-current-row
        :tree-props="{ children: 'children' }"
      >
        <el-table-column prop="menuName" label="菜单名称" min-width="160" />
        <el-table-column prop="icon" label="图标" width="80" align="center">
          <template #default="{ row }">
            <el-icon v-if="row.icon" :size="18">
              <component :is="row.icon" />
            </el-icon>
          </template>
        </el-table-column>
        <el-table-column prop="path" label="路由路径" min-width="150" />
        <el-table-column prop="sortOrder" label="排序" width="80" align="center" />
        <el-table-column prop="permission" label="权限标识" min-width="150" />
        <el-table-column label="类型" width="100" align="center">
          <template #default="{ row }">
            <el-tag :type="row.menuType === 'directory' ? 'warning' : row.menuType === 'menu' ? '' : 'info'" size="small" effect="plain">
              {{ row.menuType === 'directory' ? '目录' : row.menuType === 'menu' ? '菜单' : '按钮' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="100" align="center">
          <template #default="{ row }">
            <el-tag :type="row.status === '0' ? 'success' : 'danger'" size="small">
              {{getDictLabel('common_status', row.status)}}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="200" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="showDialog(row)">编辑</el-button>
            <el-button v-if="row.menuType !== 'button'" link type="primary" size="small" @click="showDialog(null, row)">新增下级</el-button>
            <el-button link type="danger" size="small" @click="handleDelete(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </ContentCard>

    <el-dialog v-model="dialogVisible" :title="isEdit ? '编辑菜单' : '新增菜单'" width="650px" destroy-on-close>
      <el-form ref="formRef" :model="formData" :rules="formRules" label-width="100px">
        <el-form-item label="菜单类型" prop="menuType">
          <el-radio-group v-model="formData.menuType">
            <el-radio-button value="directory">目录</el-radio-button>
            <el-radio-button value="menu">菜单</el-radio-button>
            <el-radio-button value="button">按钮</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="上级菜单">
          <el-tree-select
            v-model="formData.parentId"
            :data="menuOptions"
            check-strictly
            placeholder="请选择上级菜单"
            style="width: 100%"
            clearable
          />
        </el-form-item>
        <el-row :gutter="20">
          <el-col :span="12">
            <el-form-item label="菜单名称" prop="menuName">
              <el-input v-model="formData.menuName" placeholder="请输入名称" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="菜单编码" prop="menuCode">
              <el-input v-model="formData.menuCode" placeholder="请输入编码" :disabled="isEdit" />
            </el-form-item>
          </el-col>
        </el-row>
        <el-row :gutter="20">
          <el-col :span="12">
            <el-form-item label="排序权重">
              <el-input-number v-model="formData.sortOrder" :min="0" style="width: 100%" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="菜单图标">
              <el-select v-model="formData.icon" placeholder="选择图标" style="width: 100%" clearable>
                <el-option v-for="item in iconOptions" :key="item" :label="item" :value="item">
                  <div style="display: flex; align-items: center; gap: 8px">
                    <el-icon><component :is="item" /></el-icon>
                    <span>{{ item }}</span>
                  </div>
                </el-option>
              </el-select>
            </el-form-item>
          </el-col>
        </el-row>
        <el-row :gutter="20" v-if="formData.menuType !== 'button'">
          <el-col :span="12">
            <el-form-item label="路由路径">
              <el-input v-model="formData.path" placeholder="如：/system/user" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="组件路径">
              <el-input v-model="formData.component" placeholder="如：system/user-management" />
            </el-form-item>
          </el-col>
        </el-row>
        <el-form-item label="权限标识">
          <el-input v-model="formData.permission" placeholder="如：system:user:list" />
        </el-form-item>
        <el-row :gutter="20">
          <el-col :span="12">
            <el-form-item label="是否可见">
              <el-radio-group v-model="formData.visible">
                <el-radio value="0">显示</el-radio>
                <el-radio value="1">隐藏</el-radio>
              </el-radio-group>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="启用状态">
              <el-radio-group v-model="formData.status">
                <el-radio v-for="item in getDictItems('common_status')"
                          :key="item.itemCode" :value="item.itemCode">{{item.itemLabel}}</el-radio>
              </el-radio-group>
            </el-form-item>
          </el-col>
        </el-row>
        <el-form-item label="备注">
          <el-input v-model="formData.remark" type="textarea" :rows="2" placeholder="请输入备注" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitLoading" @click="handleSubmit">保存菜单</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, onMounted, computed } from 'vue'
import { ElMessage, ElMessageBox, FormInstance, FormRules } from 'element-plus'
import { systemApi } from '@/api'
import PageHeader from '@/components/PageHeader.vue'
import ContentCard from '@/components/ContentCard.vue'
import { Monitor, Setting, User, Menu, Operation, Document, ShoppingCart, Search, List } from '@element-plus/icons-vue'
import { useDict } from '@/utils/dict'

const { getDictLabel,getDictItems } = useDict()
const loading = ref(false)
const submitLoading = ref(false)
const dialogVisible = ref(false)
const isEdit = ref(false)
const formRef = ref<FormInstance>()

interface SysMenu {
  id?: number
  parentId: number
  menuName: string
  menuCode: string
  menuType: string
  icon: string
  path: string
  component: string
  permission: string
  sortOrder: number
  visible: string
  status: string
  remark: string
  children?: SysMenu[]
}

const initFormData = (): SysMenu => ({
  parentId: 0,
  menuName: '',
  menuCode: '',
  menuType: 'menu',
  icon: '',
  path: '',
  component: '',
  permission: '',
  sortOrder: 0,
  visible: '0',
  status: '0',
  remark: ''
})

const formData = reactive<SysMenu>(initFormData())

const formRules: FormRules = {
  menuName: [{ required: true, message: '请输入菜单名称', trigger: 'blur' }],
  menuCode: [{ required: true, message: '请输入菜单编码', trigger: 'blur' }],
  menuType: [{ required: true, message: '请选择菜单类型', trigger: 'change' }]
}

const tableData = ref<SysMenu[]>([])
const iconOptions = ['Monitor', 'Setting', 'User', 'Menu', 'Operation', 'Document', 'ShoppingCart', 'Search', 'List']

const menuOptions = computed(() => {
  const options: any[] = [{ id: 0, value: 0, label: '顶级目录', children: [] }]
  const buildOptions = (menus: SysMenu[], parent: any) => {
    menus.forEach(menu => {
      if (menu.menuType !== 'button') {
        const node = { id: menu.id, value: menu.id, label: menu.menuName, children: [] }
        parent.children.push(node)
        if (menu.children && menu.children.length > 0) {
          buildOptions(menu.children, node)
        }
      }
    })
  }
  buildOptions(tableData.value, options[0])
  return options
})

const fetchData = async () => {
  loading.value = true
  try {
    const res:any = await systemApi.getMenuTree()
    tableData.value = res || []
  } catch (error) {
    console.error('获取菜单树失败:', error)
    ElMessage.error('获取菜单树失败')
  } finally {
    loading.value = false
  }
}

const showDialog = (row?: SysMenu | null, parent?: SysMenu | null) => {
  if (row) {
    isEdit.value = true
    Object.assign(formData, {
      id: row.id,
      parentId: row.parentId || 0,
      menuName: row.menuName,
      menuCode: row.menuCode,
      menuType: row.menuType,
      icon: row.icon || '',
      path: row.path || '',
      component: row.component || '',
      permission: row.permission || '',
      sortOrder: row.sortOrder || 0,
      visible: row.visible ?? 0,
      status: row.status ?? 0,
      remark: row.remark || ''
    })
  } else {
    isEdit.value = false
    Object.assign(formData, initFormData())
    if (parent) {
      formData.parentId = parent.id!
      formData.menuType = 'menu'
    }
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
        await systemApi.updateMenu({
          id: formData.id!,
          menuName: formData.menuName,
          menuType: formData.menuType,
          parentId: formData.parentId,
          icon: formData.icon,
          path: formData.path,
          component: formData.component,
          permission: formData.permission,
          sortOrder: formData.sortOrder,
          visible: formData.visible,
          status: formData.status,
          remark: formData.remark
        })
        ElMessage.success('菜单信息已更新')
      } else {
        await systemApi.saveMenu({
          menuName: formData.menuName,
          menuCode: formData.menuCode,
          menuType: formData.menuType,
          parentId: formData.parentId,
          icon: formData.icon,
          path: formData.path,
          component: formData.component,
          permission: formData.permission,
          sortOrder: formData.sortOrder,
          visible: formData.visible,
          status: formData.status,
          remark: formData.remark
        })
        ElMessage.success('菜单已新增')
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

const handleDelete = (row: SysMenu) => {
  ElMessageBox.confirm(`确认要删除菜单【${row.menuName}】吗？如果包含子菜单将一并删除。`, '警告', {
    type: 'error'
  }).then(async () => {
    try {
      await systemApi.deleteMenu(row.id!)
      ElMessage.success('菜单已删除')
      fetchData()
    } catch (error: any) {
      ElMessage.error(error.message || '删除失败')
    }
  }).catch(() => {})
}

onMounted(() => {
  fetchData()
})
</script>

<style scoped lang="scss">
.toolbar {
  margin-bottom: 16px;
}
</style>