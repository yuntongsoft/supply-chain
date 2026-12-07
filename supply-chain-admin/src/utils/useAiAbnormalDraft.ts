import { computed, ref } from 'vue'
import { abnormalApi } from '@/api'
import type { AiAbnormalDraft } from '@/views/purchase-order/types'

/**
 * 异常处理草稿的取数收在一处：打开弹窗先回查（GET 不落新行），点「生成草稿」才 POST 一次模型调用。
 * aiTaskId 留在这份状态里，由处理或响应接口带回去写采纳，草稿本身始终不落业务表。
 */
export function useAiAbnormalDraft() {
  const draft = ref<AiAbnormalDraft | null>(null)
  const generating = ref(false)
  /** 点过「填入」才算用了这一版：只读一眼就提交不该记成已采纳 */
  const applied = ref(false)

  /**
   * 一次弹窗只有一个 composable 实例，关掉再开另一条时上一次的响应可能后到：
   * 不按发起次序收敛，那条迟到的草稿会连着自己的 aiTaskId 一起落到当前这条异常单上，
   * 「填入」写回的就是别的工单的采纳记录。
   */
  let seq = 0

  /** 只有拿到回写句柄才算可用：没有 aiTaskId 的正文改了也记不上采纳 */
  const ready = computed(() => draft.value?.aiReason === 'READY' && draft.value?.aiTaskId != null)

  /** 提交时带不带句柄的分界：带了就把这一行从待采纳改成已采纳 */
  const adoptedTaskId = computed(() => (applied.value ? draft.value?.aiTaskId ?? null : null))

  /** 回查失败不打断弹窗：没有草稿时面板照样给出「生成草稿」 */
  async function load(abnormalId: number) {
    if (!abnormalId) return
    const token = ++seq
    try {
      const data = (await abnormalApi.getAiDraft(abnormalId)) as unknown as AiAbnormalDraft
      if (token === seq) draft.value = data
    } catch {
      if (token === seq) draft.value = null
    }
  }

  async function generate(abnormalId: number) {
    if (!abnormalId || generating.value) return
    const token = ++seq
    generating.value = true
    applied.value = false
    try {
      const data = (await abnormalApi.generateAiDraft(abnormalId)) as unknown as AiAbnormalDraft
      if (token === seq) draft.value = data
    } catch {
      // 失败提示由请求拦截器统一给出；这里不落到未处理的 Promise 拒绝，也不清空已有草稿
    } finally {
      if (token === seq) generating.value = false
    }
  }

  function markApplied() {
    applied.value = true
  }

  /** 关闭即作废在途请求：不递增序号的话迟到响应会把「生成中」一直挂着，并把上一条的草稿摊到这一条 */
  function reset() {
    seq++
    draft.value = null
    applied.value = false
    generating.value = false
  }

  return { draft, generating, ready, applied, adoptedTaskId, load, generate, markApplied, reset }
}
