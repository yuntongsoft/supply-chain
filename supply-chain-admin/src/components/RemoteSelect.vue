<template>
  <el-select
    v-model="innerValue"
    :placeholder="placeholder"
    :disabled="disabled"
    :clearable="clearable"
    :multiple="multiple"
    :collapse-tags="multiple"
    :collapse-tags-tooltip="multiple"
    filterable
    remote
    :remote-method="handleSearch"
    :loading="loading"
    :style="{ width: width }"
    :popper-class="popperId"
    @visible-change="handleVisibleChange"
    @change="handleChange"
    @clear="handleClear"
  >
    <el-option
      v-for="item in displayOptions"
      :key="item[valueKey]"
      :label="item[labelKey]"
      :value="item[valueKey]"
    />
    <template #footer>
      <div v-if="loading" style="text-align:center;padding:4px 0;font-size:12px;color:#8a94a6">加载中...</div>
      <div v-else-if="noMore && options.length > 0" style="text-align:center;padding:4px 0;font-size:12px;color:#8a94a6">没有更多了</div>
      <div v-else-if="options.length === 0 && !hasInitialOption" style="text-align:center;padding:8px 0;font-size:12px;color:#8a94a6">暂无数据</div>
    </template>
  </el-select>
</template>

<script setup lang="ts">
import { ref, computed, watch, onMounted, onBeforeUnmount, nextTick } from 'vue'

/** 选项值：与 el-option 的 value 类型保持一致 */
type RemoteOptionValue = string | number

/** 远程选项，字段名由 valueKey / labelKey 指定 */
type RemoteOption = Record<string, RemoteOptionValue>

/** 已选值：单选为单值，多选为数组 */
type RemoteSelectValue = RemoteOptionValue | RemoteOptionValue[] | null | undefined

/** 远程查询参数 */
type RemoteFetchParams = { pageNum: number; pageSize: number; keyword: string; [key: string]: unknown }

const props = withDefaults(defineProps<{
  modelValue: RemoteSelectValue
  /** 远程数据加载函数，接收 { pageNum, pageSize, keyword, ...extraParams }，返回 { records, total } */
  fetchData: (params: RemoteFetchParams) => Promise<{ records: RemoteOption[]; total: number }>
  /** 显示文本的字段名 */
  labelKey: string
  /** 值的字段名 */
  valueKey: string
  placeholder?: string
  disabled?: boolean
  clearable?: boolean
  width?: string
  pageSize?: number
  /** 额外的查询参数 */
  extraParams?: Record<string, unknown>
  /** 编辑时已选中项的显示文本，用于回显 */
  initialLabel?: string
  /** 是否多选模式 */
  multiple?: boolean
}>(), {
  placeholder: '请选择',
  disabled: false,
  clearable: false,
  width: '100%',
  pageSize: 20,
  extraParams: () => ({}),
  initialLabel: '',
  multiple: false
})

const emit = defineEmits(['update:modelValue', 'change'])

/** 唯一 popper class，避免多实例冲突 */
const popperId = `remote-select-popper-${Date.now()}-${Math.random().toString(36).slice(2, 8)}`

const innerValue = ref(props.modelValue)
const options = ref<RemoteOption[]>([])
const loading = ref(false)
const pageNum = ref(1)
const total = ref(0)
const keyword = ref('')

/** 请求序号：搜索/翻页并发时只采用最后一次请求，避免旧结果混入当前列表 */
let requestSeq = 0

const noMore = ref(false)

/** 是否有回显项（值已设但未在已加载选项中） */
const hasInitialOption = computed(() => {
  if (innerValue.value === null || innerValue.value === undefined || innerValue.value === '') return false
  if (!props.initialLabel) return false
  return !options.value.some(o => o[props.valueKey] === innerValue.value)
})

/** 合并回显项的选项列表 */
const displayOptions = computed<RemoteOption[]>(() => {
  if (hasInitialOption.value) {
    // 回显项的值沿用当前选中值，单选下即为单个字符串/数字
    const fakeOption: RemoteOption = {
      [props.valueKey]: innerValue.value as RemoteOptionValue,
      [props.labelKey]: props.initialLabel
    }
    return [fakeOption, ...options.value]
  }
  return options.value
})

/** 加载数据 */
async function loadData(reset = false) {
  const seq = ++requestSeq
  if (reset) {
    pageNum.value = 1
    options.value = []
    noMore.value = false
  }
  if (noMore.value) return

  loading.value = true
  try {
    const res = await props.fetchData({
      pageNum: pageNum.value,
      pageSize: props.pageSize,
      keyword: keyword.value,
      ...props.extraParams
    })
    if (seq !== requestSeq) return
    const records = res.records || []
    total.value = res.total || 0
    if (reset) {
      options.value = records
    } else {
      // 去重合并
      const existingIds = new Set(options.value.map(o => o[props.valueKey]))
      options.value.push(...records.filter(r => !existingIds.has(r[props.valueKey])))
    }
    noMore.value = options.value.length >= total.value
    if (records.length > 0) {
      pageNum.value++
    }
  } catch (e) {
    console.error('RemoteSelect loadData error:', e)
  } finally {
    if (seq === requestSeq) loading.value = false
  }
}

/** 搜索 */
let searchTimer: ReturnType<typeof setTimeout> | undefined
function handleSearch(val: string) {
  keyword.value = val || ''
  clearTimeout(searchTimer)
  searchTimer = setTimeout(() => {
    loadData(true)
  }, 300)
}

/** 下拉框显示/隐藏时触发 */
function handleVisibleChange(visible: boolean) {
  if (visible) {
    if (options.value.length === 0) {
      loadData(true)
    }
    // 附加滚动监听
    nextTick(() => {
      attachScrollListener()
    })
  }
}

/** 已绑定滚动监听的容器，卸载前需要精确解绑，避免组件销毁后回调仍持有实例 */
let attachedPopper: HTMLElement | null = null

/** 附加滚动到底部加载更多监听 */
function attachScrollListener() {
  const popper = document.querySelector(`.${popperId} .el-select-dropdown__wrap`) as HTMLElement | null
  if (!popper || popper === attachedPopper) return
  detachScrollListener()
  popper.addEventListener('scroll', handleScroll)
  attachedPopper = popper
}

function detachScrollListener() {
  if (!attachedPopper) return
  attachedPopper.removeEventListener('scroll', handleScroll)
  attachedPopper = null
}

function handleScroll(e: Event) {
  const target = e.target as HTMLElement
  if (target.scrollHeight - target.scrollTop <= target.clientHeight + 5) {
    if (!loading.value && !noMore.value) {
      loadData(false)
    }
  }
}

function handleChange(val: RemoteSelectValue) {
  emit('update:modelValue', val)
  if (props.multiple && Array.isArray(val)) {
    const selectedItems = val.map(v => displayOptions.value.find(o => o[props.valueKey] === v)).filter(Boolean)
    emit('change', val, selectedItems)
  } else {
    const selected = displayOptions.value.find(o => o[props.valueKey] === val)
    emit('change', val, selected)
  }
}

function handleClear() {
  const emptyVal = props.multiple ? [] : undefined
  emit('update:modelValue', emptyVal)
  emit('change', emptyVal, undefined)
}

// 监听外部值变化
watch(() => props.modelValue, (val) => {
  innerValue.value = val
})

// 监听 extraParams 变化，重新加载
watch(() => props.extraParams, () => {
  loadData(true)
}, { deep: true })

onMounted(() => {
  // 预加载第一页数据
  loadData(true)
})

onBeforeUnmount(() => {
  clearTimeout(searchTimer)
  detachScrollListener()
  // 让仍在途的请求结果直接丢弃，避免组件销毁后写入状态
  requestSeq++
})
</script>

<style scoped>
:deep(.el-select-dropdown__footer) {
  padding: 0;
}
</style>
