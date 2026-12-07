/**
 * 供应商端 AI 入口显隐的唯一出处
 *
 * 一次启动只发一次 /api/supplier/ai/entrances，各页面共享同一份结论：判定收在这里，
 * 页面就不必各自读开关，也不会出现「这个按钮按总闸判、那个按钮按环节判」的两套口径。
 * 结论不落本地缓存——管理员关掉总闸后，缓存里的「可用」会让按钮继续出现，
 * 点下去只得到一句「请先开启 AI」，把开关做成了业务前置条件。
 */
import { ref } from 'vue'
import { getSupplierAiEntrances } from './supplier-api'

const tasks = ref({})
let loaded = false
let inflight = null

/** 拉取入口清单；已加载时不再重复请求，失败时保持未加载态由下一次进页面重试 */
export function loadSupplierAiEntrances(force) {
  if (loaded && !force) {
    return Promise.resolve(tasks.value)
  }
  if (inflight) {
    return inflight
  }
  inflight = getSupplierAiEntrances()
    .then((res) => {
      const map = {}
      const list = (res && res.data && res.data.tasks) || []
      list.forEach((task) => {
        if (task && task.code) {
          map[task.code] = task
        }
      })
      tasks.value = map
      loaded = true
      return map
    })
    .catch(() => tasks.value)
    .finally(() => {
      inflight = null
    })
  return inflight
}

/** 编码不在后端清单里时入口只会静默不显示，DEV 下点出来，免得对着关闸排查半天 */
function warnUnknownCode(code) {
  if (import.meta.env.DEV) {
    console.warn(`[supplier-ai-entrance] "${code}" 不在后端环节清单里，入口按不显示处理，请核对 task_type 编码`)
  }
}

/** 本环节现在能不能出建议：环节缺失、接口失败、后端判未就绪都按不显示处理。
 * 不显示入口不等于功能缺失——报价本身照旧可以手工填。
 */
export function isAiTaskReady(code) {
  const state = tasks.value[code]
  // 清单还没取到时无状态是预期的，那时告警只会把真正的编码错误淹掉
  if (!state && loaded) {
    warnUnknownCode(code)
  }
  return !!(state && state.ready)
}
