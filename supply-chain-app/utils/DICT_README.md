# 小程序字典管理工具使用说明

## 📚 概述

小程序端已集成统一的字典管理工具，用于从后端获取和管理数据字典，替代原有的硬编码状态映射。

## 🎯 核心功能

### 1. 自动加载
- ✅ 登录成功后自动加载所有字典数据
- ✅ 全局缓存，避免重复请求
- ✅ 支持并发请求去重

### 2. 便捷查询
- ✅ 根据值获取标签（`getDictLabel`）
- ✅ 获取字典项列表（`getDictItems`）
- ✅ 根据标签获取值（`getDictValue`）
- ✅ 批量转换（`batchTranslate`）
- ✅ 获取完整信息（`getDictItemInfo`）

### 3. 容错处理
- ✅ 找不到时返回默认值
- ✅ 自动处理数字/字符串类型转换
- ✅ 加载失败不影响登录流程

## 📦 API 文档

### loadAllDict()
加载所有字典数据（登录时自动调用）

```javascript
import { loadAllDict } from '@/utils/dict'

// 手动加载（一般不需要）
await loadAllDict()
```

### getDictLabel(categoryCode, value, defaultLabel)
根据字典分类和值获取标签

**参数：**
- `categoryCode` (string): 字典分类编码
- `value` (string|number): 字典项值
- `defaultLabel` (string): 默认标签，默认"未知"

**返回：** string - 字典项标签

**示例：**
```javascript
import { getDictLabel } from '@/utils/dict'

const status = '0'
const label = getDictLabel('purchase_request_status', status)
console.log(label) // "待审核"
```

### getDictItems(categoryCode)
获取指定分类的所有字典项

**参数：**
- `categoryCode` (string): 字典分类编码

**返回：** Array - 字典项数组

**示例：**
```javascript
import { getDictItems } from '@/utils/dict'

const items = getDictItems('urgent_level')
console.log(items)
// [
//   { itemLabel: '低', itemValue: 'LOW', ... },
//   { itemLabel: '普通', itemValue: 'NORMAL', ... }
// ]
```

### batchTranslate(categoryCode, values)
批量转换字典值

**参数：**
- `categoryCode` (string): 字典分类编码
- `values` (Array): 需要转换的值数组

**返回：** Object - { value: label } 映射对象

**示例：**
```javascript
import { batchTranslate } from '@/utils/dict'

const statuses = ['0', '1', '2']
const map = batchTranslate('purchase_request_status', statuses)
console.log(map)
// { '0': '待审核', '1': '审核通过', '2': '审核驳回' }
```

### clearDictCache()
清空字典缓存（退出登录时调用）

**示例：**
```javascript
import { clearDictCache } from '@/utils/dict'

// 退出登录时
uni.clearStorageSync()
clearDictCache()
```

### isDictLoaded()
检查字典是否已加载

**返回：** boolean

**示例：**
```javascript
import { isDictLoaded } from '@/utils/dict'

if (!isDictLoaded()) {
  console.warn('字典未加载')
}
```

## 🔧 常用字典分类编码

| 分类编码 | 说明 | 示例值 |
|---------|------|--------|
| `purchase_request_status` | 要货单状态 | 0-待审核, 1-审核通过... |
| `purchase_order_status` | 采购单状态 | 0-待配送, 1-待配货... |
| `inquiry_status` | 询价单状态 | 0-待报价, 1-已报价... |
| `quote_status` | 报价状态 | 0-待报价, 1-平台比价中... |
| `urgent_level` | 紧急程度 | LOW-低, NORMAL-普通... |
| `supplier_status` | 供应商状态 | 0-启用, 1-禁用 |

> ⚠️ 注意：具体编码需与后端数据库中的 `category_code` 保持一致

## 💡 使用场景示例

### 场景1：列表页显示状态标签

```vue
<template>
  <view class="order-item">
    <text class="status">{{ getStatusText(order.status) }}</text>
  </view>
</template>

<script setup>
import { getDictLabel } from '@/utils/dict'

const getStatusText = (status) => {
  return getDictLabel('purchase_request_status', status)
}
</script>
```

### 场景2：下拉选择器

```vue
<template>
  <picker :range="urgentLabels" @change="onUrgentChange">
    <view>{{ selectedUrgentLabel }}</view>
  </picker>
</template>

<script setup>
import { ref, computed } from 'vue'
import { getDictItems } from '@/utils/dict'

const urgentLevel = ref('NORMAL')

// 获取字典项列表
const urgentItems = getDictItems('urgent_level')

// 提取标签数组用于 picker
const urgentLabels = computed(() => {
  return urgentItems.map(item => item.itemLabel)
})

// 当前选中的标签
const selectedUrgentLabel = computed(() => {
  const item = urgentItems.find(i => i.itemValue === urgentLevel.value)
  return item?.itemLabel || '普通'
})

const onUrgentChange = (e) => {
  const index = e.detail.value
  urgentLevel.value = urgentItems[index].itemValue
}
</script>
```

### 场景3：条件样式

```vue
<template>
  <view :class="getStatusClass(order.status)">
    {{ getStatusText(order.status) }}
  </view>
</template>

<script setup>
import { getDictItemInfo } from '@/utils/dict'

const getStatusText = (status) => {
  return getDictLabel('purchase_order_status', status)
}

const getStatusClass = (status) => {
  const info = getDictItemInfo('purchase_order_status', status)
  if (info?.itemCode === 'abnormal') {
    return 'status-abnormal' // 红色
  }
  if (info?.itemCode === 'completed') {
    return 'status-success' // 绿色
  }
  return 'status-normal'
}
</script>

<style scoped>
.status-abnormal { color: #dc2626; }
.status-success { color: #16a34a; }
.status-normal { color: #6b7280; }
</style>
```

## ⚠️ 注意事项

1. **字典加载时机**
   - 字典在登录成功后自动加载
   - 无需在页面中手动调用 `loadAllDict()`

2. **降级方案**
   - 如果字典加载失败，会返回传入的默认值
   - 建议始终提供合理的默认值

3. **类型转换**
   - 工具类内部会自动将值转换为字符串进行匹配
   - 无需担心数字/字符串类型不一致问题

4. **缓存管理**
   - 字典数据缓存在内存中，应用重启后需重新加载
   - 退出登录时必须调用 `clearDictCache()` 清空缓存

5. **性能优化**
   - 字典只在登录时加载一次
   - 后续查询都是内存操作，性能极佳

6. **调试技巧**
   - 打开控制台可查看字典加载日志
   - 日志格式：`[字典] 加载成功，分类数量: X`

## 🔄 迁移指南

### 从硬编码迁移到字典工具

**改造前：**
```javascript
// 本地硬编码
const statusDict = {
  '0': '待审核',
  '1': '审核通过',
  '2': '审核驳回'
}

function getStatusLabel(status) {
  return statusDict[String(status)] || '未知'
}
```

**改造后：**
```javascript
// 使用字典工具
import { getDictLabel } from '@/utils/dict'

function getStatusLabel(status) {
  return getDictLabel('purchase_request_status', status)
}
```

## 🐛 常见问题

### Q1: 为什么状态显示为"未知"？
**A:** 可能的原因：
1. 字典未正确加载（检查控制台日志）
2. 分类编码错误（确认 `categoryCode` 是否正确）
3. 值不匹配（确认后端返回的值是否在字典中存在）

### Q2: 如何查看已加载的字典数据？
**A:** 在控制台输入：
```javascript
// 在 dict.js 中添加临时调试代码
console.log('字典缓存:', dictCache)
```

### Q3: 字典加载失败会影响登录吗？
**A:** 不会。字典加载失败只会在控制台输出错误，不影响登录流程和页面跳转。

### Q4: 如何刷新字典数据？
**A:** 
```javascript
import { clearDictCache, loadAllDict } from '@/utils/dict'

// 清空后重新加载
clearDictCache()
await loadAllDict()
```

## 📞 技术支持

如有问题，请查看：
- 使用示例：`utils/dict-usage-example.js`
- 工具源码：`utils/dict.js`
- 登录集成：`pages/login/index.vue`
