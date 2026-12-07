<template>
  <div v-loading="loading" class="adoption">
    <FilterBar>
      <el-date-picker
        v-model="dateRange"
        type="datetimerange"
        range-separator="至"
        start-placeholder="开始时间"
        end-placeholder="结束时间"
        style="max-width: 320px"
        format="YYYY-MM-DD HH:mm"
        value-format="YYYY-MM-DD HH:mm:ss"
      />
      <template #extra>
        <el-button type="primary" :loading="loading" @click="load">查询</el-button>
        <el-button @click="reset">重置</el-button>
      </template>
    </FilterBar>

    <!-- 区间被服务端兜底时先说清统计的是哪一段，否则下面的比例没有可比性 -->
    <p v-if="metrics?.windowNote" class="note">{{ metrics.windowNote }}</p>

    <el-table :data="tasks" border stripe size="small">
      <template #empty>
        <el-empty :image-size="70" :description="emptyHint" />
      </template>
      <el-table-column label="环节" min-width="150">
        <template #default="{ row }">
          <el-link type="primary" :underline="false" @click="row.taskType && emit('inspect', row.taskType)">
            {{ row.taskLabel }}
          </el-link>
          <div v-if="row.countNote" class="sub">{{ row.countNote }}</div>
        </template>
      </el-table-column>
      <el-table-column label="执行情况" min-width="248">
        <template #default="{ row }">
          <div class="facts">
            <span>生成 <b>{{ row.generated ?? 0 }}</b></span>
            <span>已采纳 <b class="ok">{{ row.adopted ?? 0 }}</b></span>
            <span>已忽略 <b class="muted">{{ row.ignored ?? 0 }}</b></span>
            <span>未处置 <b>{{ row.pending ?? 0 }}</b></span>
            <span v-if="row.failed != null">未成功 <b class="bad">{{ row.failed }}</b></span>
            <span v-if="row.insufficient">数据不足 <b class="muted">{{ row.insufficient }}</b></span>
          </div>
        </template>
      </el-table-column>
      <el-table-column label="与建议比对" min-width="300">
        <template #default="{ row }">
          <span v-if="!row.comparable" class="muted">不适用：{{ row.notApplicableReason }}</span>
          <div v-else>
            <div class="facts">
              <span>已按建议执行 <b class="ok">{{ row.asAdvised ?? 0 }}</b></span>
              <span>与建议不同 <b class="warn">{{ row.differed ?? 0 }}</b></span>
              <span>无可比对 <b class="muted">{{ row.noActualRecord ?? 0 }}</b></span>
            </div>
            <div v-if="row.diffNote" class="sub">{{ row.diffNote }}</div>
            <div v-if="row.sampleNote" class="sub">{{ row.sampleNote }}</div>
          </div>
        </template>
      </el-table-column>
      <el-table-column label="采纳率" width="88" align="center">
        <template #default="{ row }">{{ row.comparable ? percent(row.adoptionRate) : '—' }}</template>
      </el-table-column>
      <el-table-column label="修改率" width="88" align="center">
        <template #default="{ row }">{{ row.comparable ? percent(row.modifyRate) : '—' }}</template>
      </el-table-column>
    </el-table>

    <div class="grid">
      <section class="block">
        <h4>没跑成的原因</h4>
        <div v-for="(item, index) in reasons" :key="index" class="reason-row">
          <span class="reason-count">{{ item.count ?? 0 }}</span>
          <span>
            {{ item.reasonLabel }}
            <em v-if="item.taskLabel" class="muted">· {{ item.taskLabel }}</em>
          </span>
        </div>
        <p v-if="!reasons.length" class="muted">所选区间内没有失败或被拦下的记录。</p>
        <p v-if="metrics?.reasonNote" class="sub">{{ metrics.reasonNote }}</p>
      </section>

      <section class="block">
        <h4>数据安全</h4>
        <ul class="plain">
          <li>上送前被挡下 <b>{{ security.outboundBlocked ?? 0 }}</b> 次</li>
          <li>模型回复被整条丢弃 <b>{{ security.inboundBlocked ?? 0 }}</b> 次</li>
          <li>依据未过复核、只交付结果 <b>{{ security.rationaleUnverified ?? 0 }}</b> 次</li>
        </ul>
        <p class="sub">{{ metrics?.retentionNote }}</p>
      </section>

      <section class="block">
        <h4>上游串联</h4>
        <div class="facts">
          <span>待执行 <b :class="{ warn: chained.pending }">{{ chained.pending ?? 0 }}</b></span>
          <span>已生成 <b>{{ chained.generated ?? 0 }}</b></span>
          <span>已采纳 <b class="ok">{{ chained.adopted ?? 0 }}</b></span>
          <span>已忽略 <b class="muted">{{ chained.ignored ?? 0 }}</b></span>
          <span v-if="chained.failed">未成功 <b class="bad">{{ chained.failed }}</b></span>
        </div>
        <p class="sub">{{ chained.note }}</p>
        <p v-if="chained.oldestPendingTime" class="sub">
          最早一条待执行产生于 {{ formatDateTimeMinute(chained.oldestPendingTime) }}
        </p>
      </section>
    </div>
  </div>
</template>

<script setup lang="ts">
/**
 * 采纳效果与安全审计面板：ai_task_log 的只读汇总，不写任何业务数据。
 * 数字全部由服务端算好，这里只渲染中文标签与三句比对结论，比例的分母口径不在前端复述一遍。
 */
import { computed, onMounted, ref } from 'vue'
import { aiApi } from '@/api'
import FilterBar from '@/components/FilterBar.vue'
import type { AiAdoptionMetrics } from '@/types'
import { formatDateTimeMinute } from '@/utils/date'

const emit = defineEmits<{ (e: 'inspect', taskType: string): void }>()

const EMPTY: AiAdoptionMetrics = { tasks: [], reasons: [] }

const loading = ref(false)
const metrics = ref<AiAdoptionMetrics>({ ...EMPTY })
const dateRange = ref<string[]>([])

const tasks = computed(() => metrics.value.tasks || [])
const reasons = computed(() => metrics.value.reasons || [])
const security = computed(() => metrics.value.security || {})
const chained = computed(() => metrics.value.chained || {})

const emptyHint = computed(() =>
  metrics.value.totalRows
    ? '这一段没有可比对的环节。'
    : '所选区间还没有 AI 调用记录：总闸与模型在「AI 能力管理」配置，业务环节每起草一次就在这里多一行。'
)

const percent = (value?: number | null) => (value === null || value === undefined ? '—' : `${value}%`)

let seq = 0

const load = async () => {
  const current = ++seq
  loading.value = true
  try {
    const res = await aiApi.getAdoptionMetrics(
      dateRange.value?.length === 2 ? { startTime: dateRange.value[0], endTime: dateRange.value[1] } : {}
    )
    if (current !== seq) return
    metrics.value = res || { ...EMPTY }
  } catch {
    // 错误提示由 request 拦截器统一弹出，保留上一次结果区分「加载失败」与「真的没有」
    if (current === seq && !metrics.value.totalRows) metrics.value = { ...EMPTY }
  } finally {
    if (current === seq) loading.value = false
  }
}

const reset = () => {
  dateRange.value = []
  load()
}

const reload = () => load()

defineExpose({ reload })

onMounted(load)</script>

<style scoped lang="scss">
$ink: #1b2233;
$sub: #5c6679;
$faint: #8a94a6;
$ok: #12b76a;
$warn: #f79009;
$bad: #c62f24;
$line: #e6e9ef;

.note {
  margin: -6px 0 12px;
  font-size: 12px;
  color: $faint;
}

.facts {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 14px;
  font-size: 13px;
  color: $sub;
}

.facts b {
  font-weight: 600;
  color: $ink;
}

.ok {
  color: $ok !important;
}

.warn {
  color: $warn !important;
}

.bad {
  color: $bad !important;
}

.muted {
  color: $faint;
}

.sub {
  margin: 4px 0 0;
  font-size: 12px;
  line-height: 1.6;
  color: $faint;
}

.grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(260px, 1fr));
  gap: 12px;
  margin-top: 16px;
}

.block {
  padding: 12px 14px;
  border: 1px solid $line;
  border-radius: 8px;
  background: #fbfcfe;
}

.block h4 {
  margin: 0 0 10px;
  font-size: 13px;
  font-weight: 600;
  color: $ink;
}

.reason-row {
  display: flex;
  align-items: baseline;
  gap: 10px;
  padding: 3px 0;
  font-size: 13px;
  color: $sub;
}

.reason-count {
  min-width: 34px;
  font-weight: 600;
  text-align: right;
  color: $ink;
}

.plain {
  margin: 0;
  padding: 0;
  list-style: none;
  font-size: 13px;
  line-height: 2;
  color: $sub;
}

.plain b {
  font-weight: 600;
  color: $ink;
}
</style>
