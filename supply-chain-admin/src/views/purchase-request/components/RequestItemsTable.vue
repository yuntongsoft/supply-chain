<template>
  <!--
    要货明细表：审核弹窗与详情弹窗共用的只读商品明细。
    quantityLabel 用于区分语境（审核场景叫"数量"，详情景叫"要货数量"）。
  -->
  <el-table :data="items" border size="small" max-height="320">
    <el-table-column type="index" label="序号" width="56" align="center" />
    <el-table-column prop="productName" label="商品名称" min-width="160" show-overflow-tooltip />
    <el-table-column prop="productCode" label="商品编码" width="130" />
    <el-table-column prop="specification" label="规格" width="100" show-overflow-tooltip />
    <el-table-column label="单位" width="70" align="center">
      <template #default="{ row }">{{ getDictLabel('product_unit', row.unit) }}</template>
    </el-table-column>
    <el-table-column prop="quantity" :label="quantityLabel" width="100" align="center" />
  </el-table>
</template>

<script setup lang="ts">
import { useDict } from '@/utils/dict'
import type { RequestItemDetail } from '../types'

withDefaults(
  defineProps<{
    /** 明细行数据，为空时表格显示内置空态 */
    items?: RequestItemDetail[]
    /** 数量列标题，由场景决定 */
    quantityLabel?: string
  }>(),
  {
    items: () => [],
    quantityLabel: '数量'
  }
)

const { getDictLabel } = useDict()
</script>
