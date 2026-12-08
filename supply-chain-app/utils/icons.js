/**
 * ============================================================
 * 全站唯一图标库（24 × 24 画布 / 统一描边 / 圆头圆角）
 * ============================================================
 * 新增图标必须遵守，否则三端混排会立刻显脏：
 *  1. 画布固定 24×24，图形主体控制在 3~21 之间，四周留 3 单位安全边；
 *  2. 只画描边不填色，线宽由调用方注入（默认 2）；
 *  3. 端点与拐角统一 round，不留直角毛刺；
 *  4. 同义图形只允许一份；
 *  5. 颜色由调用方传入，同一图形适配白底、深色 hero 与实色底板。
 *
 * static/icon 下 m_ / mp_ / ms_ 三套彩色圆角方块 PNG 与各代中文命名图标
 * 一律不再新增引用：圆角、投影与渐变烘死在位图里，改尺寸就发糊，
 * 选中态要靠两张线宽不同的位图切换，且每个新入口都得再画一张；
 * 底板由 ScIcon 现画，颜色走下面的语义色，一套图形适配所有底色。
 */

/**
 * fg     线稿用色（列表项、搜索框、深色底之外的默认态）
 * bg     淡底板，只给次级信息（消息列表、状态徽标）
 * solid  饱和实心底：首页宫格这类一级入口用它配白色图形，
 *        低饱和淡彩底会让整屏发灰
 * 一个 tone 表示一个业务域：仓储流转 teal、资金与对账 green、
 * 报表 violet、订单 amber、异常与作废 red，页面里不要再抄十六进制。
 */
export const TONES = {
  ink: { fg: '#1f2329', bg: '#f4f5f7', solid: '#1f2329' },
  brand: { fg: '#3b5bdb', bg: '#eef3ff', solid: '#3b5bdb' },
  teal: { fg: '#0e7490', bg: '#e6f7fb', solid: '#0e7490' },
  sky: { fg: '#0284c7', bg: '#e6f4fd', solid: '#0284c7' },
  amber: { fg: '#b45309', bg: '#fdf3e3', solid: '#f79009' },
  violet: { fg: '#7c3aed', bg: '#f3efff', solid: '#7c3aed' },
  green: { fg: '#0e9f6e', bg: '#e9f9f1', solid: '#0e9f6e' },
  red: { fg: '#dc2626', bg: '#feecec', solid: '#e5484d' },
  slate: { fg: '#4b5563', bg: '#f2f4f7', solid: '#64748b' },
  white: { fg: '#ffffff', bg: 'rgba(255, 255, 255, 0.12)', solid: 'rgba(255, 255, 255, 0.16)' }
}

export function getTone(name) {
  return TONES[name] || TONES.ink
}

/* 键名即 <ScIcon name="xxx">，值是 SVG 内联片段 */
const ICONS = {
  /* ---------- 导航与账号 ---------- */
  home: '<path d="M3.6 10.8 12 4l8.4 6.8"/><path d="M5.8 9.4V19a1.6 1.6 0 0 0 1.6 1.6h9.2A1.6 1.6 0 0 0 18.2 19V9.4"/><path d="M9.8 20.6v-5.2h4.4v5.2"/>',
  user: '<circle cx="12" cy="8.2" r="3.6"/><path d="M4.8 20.4c0-3.5 3.2-5.6 7.2-5.6s7.2 2.1 7.2 5.6"/>',
  settings: '<circle cx="12" cy="12" r="3"/><path d="M19.4 15a1.65 1.65 0 0 0 .33 1.82l.06.06a2 2 0 1 1-2.83 2.83l-.06-.06a1.65 1.65 0 0 0-1.82-.33 1.65 1.65 0 0 0-1 1.51V21a2 2 0 1 1-4 0v-.09A1.65 1.65 0 0 0 9 19.4a1.65 1.65 0 0 0-1.82.33l-.06.06a2 2 0 1 1-2.83-2.83l.06-.06a1.65 1.65 0 0 0 .33-1.82 1.65 1.65 0 0 0-1.51-1H3a2 2 0 1 1 0-4h.09A1.65 1.65 0 0 0 4.6 9a1.65 1.65 0 0 0-.33-1.82l-.06-.06a2 2 0 1 1 2.83-2.83l.06.06A1.65 1.65 0 0 0 9 4.6h.09A1.65 1.65 0 0 0 10 3.09V3a2 2 0 1 1 4 0v.09a1.65 1.65 0 0 0 1 1.51 1.65 1.65 0 0 0 1.82-.33l.06-.06a2 2 0 1 1 2.83 2.83l-.06.06a1.65 1.65 0 0 0-.33 1.82V9a1.65 1.65 0 0 0 1.51 1H21a2 2 0 1 1 0 4h-.09a1.65 1.65 0 0 0-1.51 1z"/>',
  bell: '<path d="M18 9.6a6 6 0 1 0-12 0c0 4.2-1.7 5.4-1.7 5.4h15.4S18 13.8 18 9.6z"/><path d="M10.3 18.6a1.9 1.9 0 0 0 3.4 0"/>',
  store: '<path d="M4.4 9.8V19a1.4 1.4 0 0 0 1.4 1.4h12.4a1.4 1.4 0 0 0 1.4-1.4V9.8"/><path d="M3.2 9.8 5.4 4.2h13.2l2.2 5.6"/><path d="M3.2 9.8a2.9 2.9 0 0 0 4.5 1.1 2.9 2.9 0 0 0 4.3 0 2.9 2.9 0 0 0 4.3 0 2.9 2.9 0 0 0 4.5-1.1"/><path d="M9.6 20.4v-4.6h4.8v4.6"/>',
  warehouse: '<path d="M3.6 9.6 12 4l8.4 5.6V20H3.6z"/><path d="M7.4 20v-6.2h9.2V20"/><path d="M7.4 16.4h9.2"/>',
  search: '<circle cx="10.8" cy="10.8" r="6.2"/><path d="M15.4 15.4 20.4 20.4"/>',
  close: '<path d="m6.4 6.4 11.2 11.2M17.6 6.4 6.4 17.6"/>',
  'x-circle': '<circle cx="12" cy="12" r="8.4"/><path d="m9.4 9.4 5.2 5.2M14.6 9.4l-5.2 5.2"/>',
  plus: '<path d="M12 5.4v13.2M5.4 12h13.2"/>',
  info: '<circle cx="12" cy="12" r="8.4"/><path d="M12 11.2v5.2"/><circle cx="12" cy="7.9" r="0.95"/>',
  lock: '<rect x="4.8" y="10.4" width="14.4" height="10" rx="2.2"/><path d="M8.4 10.4V7.8a3.6 3.6 0 0 1 7.2 0v2.6"/><path d="M12 14.6v2"/>',
  key: '<circle cx="8.4" cy="15.6" r="3.6"/><path d="m11 13 6.6-6.6M15.4 8.6l1.9 1.9M17.6 6.4l1.9 1.9"/>',
  trash: '<path d="M4.6 7.2h14.8M9.4 4.2h5.2"/><path d="M6.8 7.2 7.8 19.4a1.6 1.6 0 0 0 1.6 1.5h5.2a1.6 1.6 0 0 0 1.6-1.5l1-12.2"/><path d="M10.4 10.8v6M13.6 10.8v6"/>',
  'shield-lock': '<path d="M12 3.4 5.2 6.1v5.2c0 4.2 2.9 7.5 6.8 9.1 3.9-1.6 6.8-4.9 6.8-9.1V6.1z"/><rect x="9.2" y="11.4" width="5.6" height="4.4" rx="1.1"/><path d="M10.5 11.4v-1.2a1.5 1.5 0 0 1 3 0v1.2"/>',
  chart: '<path d="M4 19.6h16"/><path d="M7.2 19.6v-6.2M12 19.6V6.4M16.8 19.6v-9.2"/>',

  /* ---------- 单据与业务对象 ---------- */
  chat: '<path d="M20.4 6.8v7.6a2.4 2.4 0 0 1-2.4 2.4H9.6l-3.8 3.4v-3.4H6a2.4 2.4 0 0 1-2.4-2.4V6.8A2.4 2.4 0 0 1 6 4.4h12a2.4 2.4 0 0 1 2.4 2.4z"/><path d="M8.6 10.4h6.8"/>',
  receipt: '<path d="M6.2 3.6h11.6v16.8l-2.9-1.8-2.9 1.8-2.9-1.8-2.9 1.8z"/><path d="M9.2 8.2h5.6M9.2 12.2h5.6"/>',
  clipboard: '<path d="M9 4.2H7.2A1.8 1.8 0 0 0 5.4 6v13.2a1.8 1.8 0 0 0 1.8 1.8h9.6a1.8 1.8 0 0 0 1.8-1.8V6a1.8 1.8 0 0 0-1.8-1.8H15"/><rect x="9" y="2.6" width="6" height="3.2" rx="1.2"/><path d="M9 10.4h6M9 14h6M9 17.6h3.6"/>',
  'clipboard-check': '<path d="M9 4.2H7.2A1.8 1.8 0 0 0 5.4 6v13.2a1.8 1.8 0 0 0 1.8 1.8h9.6a1.8 1.8 0 0 0 1.8-1.8V6a1.8 1.8 0 0 0-1.8-1.8H15"/><rect x="9" y="2.6" width="6" height="3.2" rx="1.2"/><path d="m9.2 13.2 2.2 2.2 4-4.4"/>',
  'clipboard-plus': '<path d="M9 4.2H7.2A1.8 1.8 0 0 0 5.4 6v13.2a1.8 1.8 0 0 0 1.8 1.8h9.6a1.8 1.8 0 0 0 1.8-1.8V6a1.8 1.8 0 0 0-1.8-1.8H15"/><rect x="9" y="2.6" width="6" height="3.2" rx="1.2"/><path d="M12 9.6v6M9 12.6h6"/>',
  'clipboard-x': '<path d="M9 4.2H7.2A1.8 1.8 0 0 0 5.4 6v13.2a1.8 1.8 0 0 0 1.8 1.8h9.6a1.8 1.8 0 0 0 1.8-1.8V6a1.8 1.8 0 0 0-1.8-1.8H15"/><rect x="9" y="2.6" width="6" height="3.2" rx="1.2"/><path d="m10 11.2 4 4.4M14 11.2l-4 4.4"/>',
  box: '<path d="M20.4 8.2v7.6a1.8 1.8 0 0 1-.94 1.58l-6.6 3.6a1.8 1.8 0 0 1-1.72 0l-6.6-3.6A1.8 1.8 0 0 1 3.6 15.8V8.2a1.8 1.8 0 0 1 .94-1.58l6.6-3.6a1.8 1.8 0 0 1 1.72 0l6.6 3.6A1.8 1.8 0 0 1 20.4 8.2z"/><path d="m3.9 7.1 8.1 4.4 8.1-4.4M12 11.6v9"/>',
  'box-check': '<path d="M20.4 8.2v7.6a1.8 1.8 0 0 1-.94 1.58l-6.6 3.6a1.8 1.8 0 0 1-1.72 0l-6.6-3.6A1.8 1.8 0 0 1 3.6 15.8V8.2a1.8 1.8 0 0 1 .94-1.58l6.6-3.6a1.8 1.8 0 0 1 1.72 0l6.6 3.6A1.8 1.8 0 0 1 20.4 8.2z"/><path d="m8.8 11.6 2.3 2.3 4.3-4.6"/>',
  'box-in': '<path d="M3.6 12.4 6.4 4.4h11.2l2.8 8"/><path d="M3.6 12.4h4.6l1 2.2h5.6l1-2.2h4.6v5.2a2 2 0 0 1-2 2H5.6a2 2 0 0 1-2-2z"/><path d="M12 6.2v5.2"/><path d="m9.8 9.4 2.2 2.2 2.2-2.2"/>',
  'box-out': '<path d="M3.6 12.4 6.4 4.4h11.2l2.8 8"/><path d="M3.6 12.4h4.6l1 2.2h5.6l1-2.2h4.6v5.2a2 2 0 0 1-2 2H5.6a2 2 0 0 1-2-2z"/><path d="M12 17.4v-4.8M10 14.6l2-2 2 2"/>',
  layers: '<path d="m12 3.8 8.4 4.2L12 12.2 3.6 8z"/><path d="m4.6 12.2 7.4 3.7 7.4-3.7M4.6 16.4l7.4 3.7 7.4-3.7"/>',
  truck: '<path d="M3.6 6.8h9.6v9.6H3.6z"/><path d="M13.2 10h3.4l4 3.6v2.8h-7.4z"/><circle cx="7.2" cy="18.4" r="1.7"/><circle cx="17.2" cy="18.4" r="1.7"/>',
  transfer: '<path d="M4 8.6h13.2M14.2 5.4l3.2 3.2-3.2 3.2"/><path d="M20 15.4H6.8M9.8 12.2 6.6 15.4l3.2 3.2"/>',
  bag: '<path d="M5.6 8.2h12.8l.9 11.4a1.6 1.6 0 0 1-1.6 1.8H6.3a1.6 1.6 0 0 1-1.6-1.8z"/><path d="M9 8.2V6.6a3 3 0 0 1 6 0v1.6"/>',
  wallet: '<rect x="3.4" y="6.2" width="17.2" height="13.4" rx="2.4"/><path d="M3.4 10.4h17.2M15.8 14.8h2.2"/>',
  tag: '<path d="M11.6 3.8H5.4a1.6 1.6 0 0 0-1.6 1.6v6.2a1.6 1.6 0 0 0 .46 1.12l7.4 7.4a1.6 1.6 0 0 0 2.26 0l6.2-6.2a1.6 1.6 0 0 0 0-2.26l-7.4-7.4a1.6 1.6 0 0 0-1.12-.46z"/><circle cx="8.2" cy="8.2" r="1.3"/>',
  'calendar-clock': '<path d="M20.4 12.4V8a2.4 2.4 0 0 0-2.4-2.4H5.8A2.4 2.4 0 0 0 3.4 8v10a2.4 2.4 0 0 0 2.4 2.4h6.2"/><path d="M8 3.4v4M16 3.4v4M3.4 10.2h17"/><circle cx="17.8" cy="17.4" r="3.8"/><path d="M17.8 15.6v2l1.4.9"/>',
  clock: '<circle cx="12" cy="12" r="8.4"/><path d="M12 7.4V12l3.2 2"/>',

  /* ---------- 状态 ---------- */
  check: '<path d="m5.4 12.6 4.4 4.4 8.8-9.6"/>',
  'alert-triangle': '<path d="M10.9 4.5a1.3 1.3 0 0 1 2.2 0l7.5 13a1.3 1.3 0 0 1-1.1 1.95H4.5A1.3 1.3 0 0 1 3.4 17.5z"/><path d="M12 9.6v4"/><circle cx="12" cy="16.4" r="0.95"/>',
  'check-circle': '<circle cx="12" cy="12" r="8.4"/><path d="m8.4 12.2 2.5 2.5 4.7-5.2"/>'
}

/*
 * SVG → data URI 必须走 base64：微信小程序 <image> 对
 * data:image/svg+xml;utf8, 这种 URL 编码形式在部分安卓机上直接空白。
 */
const B64 = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/'

function base64(input) {
  // 图形定义为纯 ASCII，按字节直转即可
  let out = ''
  let i = 0
  for (; i + 2 < input.length; i += 3) {
    const n = (input.charCodeAt(i) << 16) | (input.charCodeAt(i + 1) << 8) | input.charCodeAt(i + 2)
    out += B64[(n >> 18) & 63] + B64[(n >> 12) & 63] + B64[(n >> 6) & 63] + B64[n & 63]
  }
  const rest = input.length - i
  if (rest === 1) {
    const n = input.charCodeAt(i) << 16
    out += B64[(n >> 18) & 63] + B64[(n >> 12) & 63] + '=='
  } else if (rest === 2) {
    const n = (input.charCodeAt(i) << 16) | (input.charCodeAt(i + 1) << 8)
    out += B64[(n >> 18) & 63] + B64[(n >> 12) & 63] + B64[(n >> 6) & 63] + '='
  }
  return out
}

// 同一 (name,color,stroke) 只拼一次：列表滚动时不重复算字符串
const cache = new Map()

export function buildIconDataUri(name, color = '#1f2329', strokeWidth = 2) {
  const body = ICONS[name]
  if (!body) {
    console.warn('[ScIcon] 未知图标：' + name)
    return ''
  }
  const key = name + '|' + color + '|' + strokeWidth
  const hit = cache.get(key)
  if (hit) return hit

  const svg =
    '<svg xmlns="http://www.w3.org/2000/svg" width="48" height="48" viewBox="0 0 24 24" fill="none" ' +
    'stroke="' + color + '" stroke-width="' + strokeWidth + '" stroke-linecap="round" stroke-linejoin="round">' +
    body +
    '</svg>'
  const uri = 'data:image/svg+xml;base64,' + base64(svg)
  cache.set(key, uri)
  return uri
}
