import { computed, ref } from 'vue'
import { aiApi } from '@/api'
import type { AiEntrance, AiTaskState } from '@/types'

/**
 * AI 入口显隐判定的唯一出处：各业务页共享同一份结论。
 * 成功后一次会话只取一次；失败时留在未取到态由下一次进页面重试——把「可用」缓存住，
 * 管理员关闸后按钮还会继续出现，点下去只得到一句「请先开启 AI」，判定就成了业务前置条件。
 * 不复用挂 system:ai:view 的 /ai/settings——采购员拿不到配置权限时 403 会让入口恒为不显示，
 * 现场表现成「AI 开着却看不到按钮」，日志里只有一句无权限。
 */
const loaded = ref(false)
const entrance = ref<AiEntrance | null>(null)
let inflight: Promise<AiEntrance | null> | null = null

function warnUnknownCode(code: string) {
  if (import.meta.env.DEV) {
    console.warn(`[useAiEntrances] "${code}" 不在后端环节清单里，入口按不显示处理，请核对 task_type 编码`)
  }
}

function fetch(force: boolean): Promise<AiEntrance | null> {
  if (loaded.value && !force) {
    return Promise.resolve(entrance.value)
  }
  if (inflight) {
    return inflight
  }
  inflight = aiApi
    .getEntrances()
    .then((data) => {
      entrance.value = data
      loaded.value = true
      return data
    })
    .catch(() => null)
    .finally(() => {
      inflight = null
    })
  return inflight
}

export function useAiEntrances() {
  const tasks = computed<AiTaskState[]>(() => entrance.value?.tasks || [])

  function stateOf(code: string): AiTaskState | undefined {
    const state = tasks.value.find((task) => task.code === code)
    // 清单还没取到时取不到状态是预期的，那时告警只会把真正的编码错误淹掉
    if (!state && loaded.value) {
      warnUnknownCode(code)
    }
    return state
  }

  /** 纯规则环节的 ready 不受总闸约束，接模型的环节在关闸时即为 false */
  function visible(code: string): boolean {
    return stateOf(code)?.ready === true
  }

  /** 徽标要的是「环节可用且这一行确实带着 AI 产出」，二者缺一都不出现 */
  function badgeVisible(code: string, hasDraft: boolean): boolean {
    return hasDraft && visible(code)
  }

  // 首帧就取，页面不必各自在 onMounted 里发起；已加载时只回同一个结论
  fetch(false)

  return { stateOf, visible, badgeVisible }
}
