<template>
  <BaseDialog 
    :model-value="visible" 
    @update:model-value="$emit('update:visible', $event)" 
    :title="isEdit ? '编辑商品信息' : '新增商品主数据'" 
    width="700px"
  >
    <el-form :model="form" :rules="formRules" ref="formRef" label-width="100px" style="margin-top: 10px">
      <el-row :gutter="20">
        <el-col :span="12">
          <el-form-item label="商品编码">
            <el-input v-model="form.productCode" placeholder="系统自动生成" :disabled="isEdit" />
          </el-form-item>
        </el-col>
        <el-col :span="12">
          <el-form-item label="商品名称" prop="productName">
            <el-input v-model="form.productName" placeholder="请输入商品全称" />
          </el-form-item>
        </el-col>
      </el-row>
      <el-row :gutter="20">
        <el-col :span="12">
          <el-form-item label="品牌" prop="brand">
            <el-input v-model="form.brand" placeholder="请输入品牌" />
          </el-form-item>
        </el-col>
        <el-col :span="12">
          <el-form-item label="规格" prop="specification">
            <el-input v-model="form.specification" placeholder="如：250ml*24" />
          </el-form-item>
        </el-col>
      </el-row>
      <el-row :gutter="20">
        <el-col :span="12">
          <el-form-item label="单位" prop="unit">
            <el-select v-model="form.unit" style="width:100%" placeholder="选择单位">
              <el-option 
                v-for="item in getDictItems('product_unit')" 
                :key="item.itemCode" 
                :label="item.itemLabel" 
                :value="item.itemValue"
              />
            </el-select>
          </el-form-item>
        </el-col>
        <el-col :span="12">
          <el-form-item label="所属品类" prop="categoryId">
            <el-tree-select
              v-model="form.categoryId"
              :data="categoryTree"
              :props="{ label: 'label', value: 'id', children: 'children' }"
              placeholder="请选择所属品类"
              check-strictly
              style="width: 100%"
            />
          </el-form-item>
        </el-col>
      </el-row>
      <el-row :gutter="20">
        <el-col :span="12">
          <el-form-item label="参考价(元)" prop="referencePrice">
            <el-input-number v-model="form.referencePrice" :min="0" :precision="4" :step="0.1" style="width:100%" controls-position="right" />
          </el-form-item>
        </el-col>
        <el-col :span="12">
          <el-form-item label="保质期(天)">
            <el-input-number v-model="form.validDays" :min="1" :precision="0" :step="1" style="width:100%" controls-position="right" placeholder="不填不推算" />
          </el-form-item>
        </el-col>
      </el-row>
      <el-row :gutter="20">
        <el-col :span="12">
          <el-form-item label="状态">
            <el-switch v-model="form.status" active-value="0" inactive-value="1" active-text="启用" inactive-text="禁用" />
          </el-form-item>
        </el-col>
      </el-row>
      <el-form-item label="备注说明">
        <el-input v-model="form.remark" type="textarea" :rows="3" placeholder="请输入备注信息" />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="$emit('update:visible', false)">取消</el-button>
      <el-button type="primary" :loading="submitLoading" @click="handleSave">保存数据</el-button>
    </template>
  </BaseDialog>
</template>

<script setup lang="ts">
import { ref, reactive, watch } from 'vue'
import { ElMessage } from 'element-plus'
import type { FormItemRule, FormRules } from 'element-plus'
import BaseDialog from '@/components/BaseDialog.vue'
import { productApi } from '@/api'
import { useDict } from '@/utils/dict'

interface ProductItem {
  id: number
  productCode: string
  productName: string
  brand: string
  specification: string
  unit: string
  categoryId: number
  referencePrice: number
  validDays?: number | null
  status: string
  remark?: string
}

/** 品类树节点：tree-select 用 label 展示、id 取值 */
interface CategoryNode {
  id: number
  label: string
  children?: CategoryNode[]
}

const { getDictItems } = useDict()

const props = defineProps<{ 
  visible: boolean
  isEdit: boolean
  product: ProductItem | null
  categoryTree: CategoryNode[]
}>()
const emit = defineEmits<{ 'update:visible': [value: boolean], 'success': [] }>()

const submitLoading = ref(false)
const formRef = ref()

const form = reactive({
  productCode: '',
  productName: '',
  brand: '',
  specification: '',
  unit: '',
  categoryId: null as number | null,
  referencePrice: 0,
  validDays: null as number | null,
  status: '0',
  remark: '',
})

/**
 * 自定义品类校验函数 - 必须在 formRules 之前定义
 */
const validateCategoryId: FormItemRule['validator'] = (_rule, value, callback) => {
  if (value === null || value === undefined || value === 1) {
    callback(new Error('请选择具体的商品品类'))
  } else {
    callback()
  }
}

/**
 * 自定义参考价校验函数
 */
const validateReferencePrice: FormItemRule['validator'] = (_rule, value, callback) => {
  // 如果值为空或空字符串，视为未填写，不校验
  if (value === null || value === undefined || value === '') {
    callback()
    return
  }
  // 转换为数字
  const numValue = Number(value)
  if (isNaN(numValue)) {
    callback(new Error('参考价必须为数字'))
  } else if (numValue < 0) {
    callback(new Error('参考价不能为负数'))
  } else if (numValue > 99999999) {
    callback(new Error('参考价不能超过99999999'))
  } else {
    callback()
  }
}

const formRules: FormRules = {
  productName: [
    { required: true, message: '请输入商品名称', trigger: 'blur' },
    { min: 2, max: 100, message: '商品名称长度应在2-100个字符之间', trigger: 'blur' }
  ],
  brand: [
    { max: 50, message: '品牌名称不能超过50个字符', trigger: 'blur' }
  ],
  specification: [
    { required: true, message: '请输入商品规格', trigger: 'blur' },
    { max: 100, message: '规格描述不能超过100个字符', trigger: 'blur' }
  ],
  unit: [
    { required: true, message: '请选择商品单位', trigger: 'change' }
  ],
  categoryId: [
    { required: true, message: '请选择所属品类', trigger: 'change' },
    { validator: validateCategoryId, trigger: 'change' }
  ],
  referencePrice: [
    { validator: validateReferencePrice, trigger: 'blur' }
  ]
}

watch(() => props.visible, (val) => {
  if (val && props.isEdit && props.product) {
    Object.assign(form, {
      productCode: props.product.productCode || '',
      productName: props.product.productName || '',
      brand: props.product.brand || '',
      specification: props.product.specification || '',
      unit: props.product.unit || '',
      categoryId: props.product.categoryId || null,
      referencePrice: props.product.referencePrice || 0,
      validDays: props.product.validDays ?? null,
      status: props.product.status ?? '0',
      remark: props.product.remark || '',
    })
  } else if (val && !props.isEdit) {
    Object.assign(form, {
      productCode: '',
      productName: '',
      brand: '',
      specification: '',
      unit: '',
      categoryId: null,
      referencePrice: 0,
      validDays: null,
      status: '0',
      remark: '',
    })
  }
}, { immediate: true })

const handleSave = async () => {
  try {
    await formRef.value.validate()
  } catch {
    ElMessage.error('表单校验失败，请检查红色标记的字段')
    return
  }

  submitLoading.value = true
  try {
    if (props.isEdit && props.product) {
      await productApi.update({
        id: props.product.id,
        productName: form.productName,
        brand: form.brand,
        specification: form.specification,
        unit: form.unit,
        categoryId: form.categoryId ?? undefined,
        referencePrice: form.referencePrice,
        validDays: form.validDays ?? undefined,
        remark: form.remark,
        status: form.status
      })
      ElMessage.success('商品信息已更新')
    } else {
      await productApi.save({
        productName: form.productName,
        productCode: form.productCode,
        brand: form.brand,
        specification: form.specification,
        unit: form.unit,
        categoryId: form.categoryId ?? undefined,
        referencePrice: form.referencePrice,
        validDays: form.validDays ?? undefined,
        remark: form.remark,
        status: form.status,
      })
      ElMessage.success('商品已成功添加')
    }
    emit('update:visible', false)
    emit('success')
  } catch {
    // 错误提示由 request 拦截器统一弹出，页面不再重复 toast
  } finally {
    submitLoading.value = false
  }
}
</script>
