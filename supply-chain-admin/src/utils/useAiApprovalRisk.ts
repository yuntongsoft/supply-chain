import { ref } from 'vue'
import { purchaseOrderApi, purchaseRequestApi } from '@/api'
import type { ApprovalRisk } from '@/types'

/**
 * 审批风险摘要的取数收在一处：打开弹窗只核对规则（不调用模型，瞬时返回），
 * 点「补充模型摘要」才带 aiSummary=true 再走一次，那时才落 ai_task_log。
 * 两类单据共用，面板不必知道自己是挂在要货审核还是采购单详情里。
 */
const loaders: Record<string, (id: number, aiSummary: boolean) => Promise<unknown>> = {
  purchase_request: (id, aiSummary) => purchaseRequestApi.riskSummary(id, aiSummary),
  purchase_order: (id, aiSummary) => purchaseOrderApi.riskSummary(id, aiSummary),
}

export function useAiApprovalRisk() {
  const risk = ref<ApprovalRisk | null>(null)
  const checking = ref(false)
  const summarizing = ref(false)
  /** 摘要那次失败时规则结论照旧留着，这里只说明摘要没拿到 */
  const summaryFailed = ref(false)
  const doc = ref<{ docType: string; docId: number } | null>(null)
  // 弹窗可能被连开两次，回包只认当前这张单，否则上一张的信号会盖到这一张上
  let seq = 0

  async function load(docType: string, docId: number) {
    const token = ++seq
    doc.value = { docType, docId }
    risk.value = null
    summaryFailed.value = false
    if (!docId || !loaders[docType]) {
      checking.value = false
      return
    }
    checking.value = true
    try {
      const data = (await loaders[docType](docId, false)) as ApprovalRisk
      if (token === seq) risk.value = data
    } catch {
      if (token === seq) risk.value = null
    } finally {
      if (token === seq) checking.value = false
    }
  }

  async function summarize() {
    const current = doc.value
    if (!current || checking.value || summarizing.value) return
    summarizing.value = true
    summaryFailed.value = false
    try {
      const data = (await loaders[current.docType](current.docId, true)) as ApprovalRisk
      if (doc.value?.docId === current.docId) risk.value = data
    } catch {
      summaryFailed.value = true
    } finally {
      summarizing.value = false
    }
  }

  function reset() {
    seq += 1
    risk.value = null
    checking.value = false
    summarizing.value = false
    summaryFailed.value = false
    doc.value = null
  }

  return { risk, checking, summarizing, summaryFailed, load, summarize, reset }
}
