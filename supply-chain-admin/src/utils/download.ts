import { ElMessage } from 'element-plus'

/**
 * 将后端返回的 Blob 触发为浏览器下载
 * <p>报表导出共用。管理后台 axios 拦截器对 responseType=blob 直接返回原始 data，
 * 但业务异常时后端仍返回 JSON（被当作 Blob 接收），必须显式识别，否则会下载到一个错误提示文件。</p>
 *
 * @returns 是否已成功触发下载
 */
export function saveBlobAsFile(blob: unknown, fileName: string, notify = true): boolean {
  if (!(blob instanceof Blob) || blob.size === 0) {
    ElMessage.error('导出失败：服务器未返回有效文件')
    return false
  }
  if (/json|html/i.test(blob.type)) {
    ElMessage.error('导出失败：服务器返回错误信息')
    return false
  }
  let url: string | undefined
  let anchor: HTMLAnchorElement | undefined
  let triggered = false
  try {
    url = window.URL.createObjectURL(blob)
    anchor = document.createElement('a')
    anchor.href = url
    anchor.download = fileName
    document.body.appendChild(anchor)
    anchor.click()
    triggered = true
    if (notify) ElMessage.info('已发起下载，请查看浏览器下载列表')
    return true
  } catch {
    ElMessage.error('下载未能启动，请检查浏览器下载权限后重试')
    return false
  } finally {
    anchor?.remove()
    if (url) {
      const objectUrl = url
      // 下载由浏览器异步接管，不能在 click 后立即撤销文件 URL。
      if (triggered) setTimeout(() => window.URL.revokeObjectURL(objectUrl), 60000)
      else window.URL.revokeObjectURL(objectUrl)
    }
  }
}

/** 导出文件名统一日期后缀，便于台账归档 */
export function exportFileDate(): string {
  const date = new Date()
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`
}
