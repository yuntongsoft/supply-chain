/**
 * 品牌与版本号的单一来源
 *
 * 版本号唯一真源是 manifest.json 的 versionName：App 端由 plus.runtime.version 读出打包值，
 * 改 manifest 即生效；H5 / 小程序没有 plus 运行时，只能回落到下面的 FALLBACK_VERSION 常量，
 * 出包前要与 manifest.json:4 对齐（把 manifest 版本注入构建产物需要 vite define / CI 参数，属构建配置）。
 */
export const BRAND_NAME = '供应链协同采购平台'
export const COPYRIGHT_YEAR = '2026'
export const FALLBACK_VERSION = '1.0.0'

/** 当前包版本号：App 取运行时值，其余端取 FALLBACK_VERSION */
export function getAppVersion() {
  // #ifdef APP-PLUS
  if (plus && plus.runtime && plus.runtime.version) {
    return plus.runtime.version
  }
  // #endif
  return FALLBACK_VERSION
}
