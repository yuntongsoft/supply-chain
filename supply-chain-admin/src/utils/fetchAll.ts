/**
 * 后端分页接口统一限制 pageSize ≤ 100（PageParam @Max(100)，超限返回 100102），
 * 前端下拉/报表筛选等「需要全量」的场景必须按页循环拉取，不能硬编码 200/500/1000。
 */

/** 后端允许的单页最大条数 */
export const MAX_PAGE_SIZE = 100

/** 兼容后端 PageResult 的最小结构（拦截器已解包 Result.data） */
export interface PageLike<T> {
  records?: T[]
  total?: number
}

/**
 * 循环分页拉取全量数据。
 *
 * @param fetchPage 单页请求（入参 pageNum/pageSize，返回 records/total）
 * @param pageSize  每页条数，默认 100（后端上限；传更大值会自动截断）
 * @param maxPages  最大页数保护，默认 50（即最多 5000 条），防止异常 total 导致死循环
 */
export async function fetchAllPages<T>(
  fetchPage: (pageNum: number, pageSize: number) => Promise<PageLike<T> | null | undefined>,
  pageSize = MAX_PAGE_SIZE,
  maxPages = 50
): Promise<T[]> {
  const size = Math.min(Math.max(pageSize, 1), MAX_PAGE_SIZE)
  const all: T[] = []
  for (let pageNum = 1; pageNum <= maxPages; pageNum++) {
    const res = await fetchPage(pageNum, size)
    const records = res?.records || []
    all.push(...records)
    // 返回不足一页说明已到末页；或已满足 total
    if (records.length < size) break
    if (typeof res?.total === 'number' && all.length >= res.total) break
  }
  return all
}
