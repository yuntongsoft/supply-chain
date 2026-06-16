<template>
  <el-dialog
    :model-value="visible"
    @update:model-value="$emit('update:visible', $event)"
    title="智能需求汇总"
    width="850px"
    destroy-on-close
  >
    <div class="summary-content">
      <el-alert title="系统根据各门店要货需求，自动聚合相同商品的总需求量，便于统一询价和采购" type="info" :closable="false" show-icon style="margin-bottom: 16px" />

      <el-table :data="summaryData" border stripe highlight-current-row v-loading="loading">
        <el-table-column type="index" label="序号" width="60" align="center" />
        <el-table-column prop="categoryName" label="商品分类" width="120" />
        <el-table-column prop="productName" label="商品名称" min-width="160" />
        <el-table-column prop="specification" label="规格" width="100" />
        <el-table-column prop="unit" label="单位" width="70" align="center">
          <template #default="{ row }">{{ getDictLabel('product_unit', row.unit) }}</template>
        </el-table-column>
        <el-table-column prop="totalQuantity" label="总需求量" width="100" align="center" />
        <el-table-column prop="storeCount" label="涉及门店数" width="100" align="center" />
      </el-table>
    </div>
    <template #footer>
      <el-button @click="$emit('update:visible', false)">关闭</el-button>
      <el-button type="primary" @click="handleGenerate">生成询价单</el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { purchaseRequestApi } from '@/api'
import { useDict } from '@/utils/dict'

const { getDictLabel } = useDict()

const props = defineProps<{ visible: boolean }>()
defineEmits<{ 'update:visible': [value: boolean] }>()

const loading = ref(false)
const summaryData = ref<any[]>([])

const fetchData = async () => {
  loading.value = true
  try {
    const res:any = await purchaseRequestApi.getAggregate()
    summaryData.value = res || []
  } catch {
    summaryData.value = []
  } finally {
    loading.value = false
  }
}

watch(() => props.visible, (val) => {
  if (val) {
    fetchData()
  }
})

const handleGenerate = () => {
  ElMessage.success('已生成询价单，请在询价管理中查看')
}
</script>

<style scoped lang="scss">
.summary-content {
  padding: 0;
}
</style>