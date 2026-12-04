<template>
  <table class="ai-diff">
    <thead>
      <tr>
        <th class="col-label">字段</th>
        <th>规则基准</th>
        <th>AI 建议</th>
        <th class="col-rationale">差异</th>
      </tr>
    </thead>
    <tbody>
      <tr v-for="row in rows" :key="row.label" :class="{ 'is-diff': !isSame(row.base, row.draft) }">
        <td class="col-label">{{ row.label }}</td>
        <td>{{ display(row.base) }}</td>
        <td>{{ display(row.draft) }}</td>
        <td class="col-rationale">{{ row.rationale || (isSame(row.base, row.draft) ? '一致' : '需确认') }}</td>
      </tr>
    </tbody>
  </table>
</template>

<script setup lang="ts">
/** 只比对 2~3 个判断字段：全字段对比会让审核人逐行重读一遍，比不用 AI 更花时间 */
defineProps<{
  rows: Array<{ label: string; base: unknown; draft: unknown; rationale?: string }>
}>()

/** 200 与 200.00 是同一个数，字符串直比会把每一行都标成「改过」 */
function isSame(base: unknown, draft: unknown): boolean {
  if (base === draft) {
    return true
  }
  if (base === null || base === undefined || draft === null || draft === undefined) {
    return false
  }
  const left = String(base).trim()
  const right = String(draft).trim()
  if (isNumeric(left) && isNumeric(right)) {
    return Number(left) === Number(right)
  }
  return normalize(left) === normalize(right)
}

function isNumeric(value: string): boolean {
  return value !== '' && Number.isFinite(Number(value))
}

/** 日期只比到秒、文本折叠空白，避免同一含义的两种写法被判成差异 */
function normalize(value: string): string {
  const dateTime = value.match(/^(\d{4}-\d{2}-\d{2})[T ](\d{2}:\d{2})/)
  if (dateTime) {
    return `${dateTime[1]} ${dateTime[2]}`
  }
  return value.replace(/\s+/g, ' ')
}

function display(value: unknown): string {
  return value === null || value === undefined || value === '' ? '—' : String(value)
}
</script>

<style scoped>
.ai-diff {
  width: 100%;
  border-collapse: collapse;
  font-size: 13px;
}

.ai-diff th,
.ai-diff td {
  border-bottom: 1px solid #e4e7ee;
  padding: 8px 10px;
  text-align: left;
  font-variant-numeric: tabular-nums;
}

.ai-diff th {
  color: #5c6679;
  font-weight: 500;
  background: #f8fafc;
}

.col-label {
  width: 120px;
  color: #5c6679;
}

.col-rationale {
  width: 120px;
  color: #8a94a6;
}

.ai-diff tr.is-diff td {
  background: #fff7e6;
}

.ai-diff tr.is-diff td:nth-child(3) {
  color: #b54708;
  font-weight: 600;
}
</style>
