/**
 * 三端导航栏度量工具
 *
 * App（5+ 沉浸式）：statusbar.immersed=true，页面需自行让出真实状态栏高度
 * 小程序：状态栏固定 25px，右上角有原生胶囊，自定义头部必须避让
 * H5：没有状态栏也没有胶囊，--status-bar-height 为 0
 *
 * 所有页面统一从这里取值，避免各页面各写一套导致三端表现不一致。
 */

let cached = null

/**
 * 一次性取齐导航栏相关度量（px）
 * @returns {{ statusBarHeight:number, windowWidth:number, capsuleLeft:number,
 *   capsuleTop:number, capsuleHeight:number, navBarHeight:number }}
 */
export function getNavMetrics(force = false) {
	if (cached && !force) return cached

	let statusBarHeight = 0
	let windowWidth = 375
	let capsuleLeft = 0
	let capsuleTop = 0
	let capsuleHeight = 0

	try {
		const sys = uni.getSystemInfoSync() || {}
		statusBarHeight = sys.statusBarHeight || 0
		windowWidth = sys.windowWidth || 375
	} catch (e) {}

	// #ifdef MP-WEIXIN
	try {
		const rect = uni.getMenuButtonBoundingClientRect()
		if (rect && rect.width) {
			capsuleLeft = rect.left
			capsuleTop = rect.top
			capsuleHeight = rect.height || 32
		}
	} catch (e) {}
	// #endif

	// 胶囊上下留白对称，标准自定义导航条高度；无胶囊（App/H5）时为 0
	const navBarHeight = capsuleHeight > 0
		? Math.max(capsuleHeight, (capsuleTop - statusBarHeight) * 2 + capsuleHeight)
		: 0

	cached = { statusBarHeight, windowWidth, capsuleLeft, capsuleTop, capsuleHeight, navBarHeight }
	return cached
}

/** 状态栏占位高度（px） */
export function getStatusBarHeight() {
	return getNavMetrics().statusBarHeight
}

/** 胶囊左边缘到屏幕右边的距离（px），非小程序恒为 0 */
export function getCapsuleRight() {
	const m = getNavMetrics()
	return m.capsuleHeight ? m.windowWidth - m.capsuleLeft : 0
}

/** 右上角操作区与胶囊之间保留的间距（px） */
const HEADER_GAP_PX = 8
/** 页面头部左右内边距（rpx），预留宽度时要扣掉，避免与本页 padding 叠加 */
const HEADER_PADDING_RPX = 32

/**
 * 头部右上角操作区的内联样式
 *
 * 小程序下把操作区右边缘固定在胶囊左边缘左侧 8px。
 * 头部行本身已有 32rpx 右内边距，先换算成 px 从预留宽度里扣除，
 * 否则「胶囊宽度 + 页面 padding」会叠加成 20 多 px 的空档。
 * App/H5 返回空串（不影响原有布局）。
 */
export function getHeaderActionsStyle() {
	const m = getNavMetrics()
	if (!m.capsuleHeight) return ''
	const paddingPx = (HEADER_PADDING_RPX * m.windowWidth) / 750
	const right = Math.max(0, m.windowWidth - m.capsuleLeft + HEADER_GAP_PX - paddingPx)
	return `margin-right:${right.toFixed(1)}px`
}

/**
 * 状态栏占位高度：小程序下用运行时真实值
 *
 * 微信小程序的 --status-bar-height 固定为 25px，刘海屏/高状态栏机型
 * 与真实高度（如 44-47px）不一致，头部整体基准会偏，右上图标对不上胶囊。
 * App/H5 返回空串，沿用 CSS 变量。
 */
export function getStatusPadStyle() {
	const m = getNavMetrics()
	if (!m.capsuleHeight || !m.statusBarHeight) return ''
	return `height:${m.statusBarHeight}px`
}

/**
 * 顶部行高度：小程序下取胶囊导航条高度
 *
 * 行内条目本身垂直居中，行高与胶囊导航条一致后，
 * 铃铛/齿轮的中心就和胶囊中心严格在同一条水平线上。
 * App/H5 返回空串，沿用各页面原有 padding。
 */
export function getHeaderRowStyle() {
	const m = getNavMetrics()
	if (!m.navBarHeight) return ''
	return `height:${m.navBarHeight.toFixed(1)}px;box-sizing:border-box`
}

/**
 * 设置 App 状态栏文字颜色
 * 深色 hero 头部用 light（白字），浅色/白底页面用 dark（黑字）
 * 条件编译保证 H5 与小程序不会引用 plus
 */
export function setStatusBarStyle(style = 'dark') {
	// #ifdef APP-PLUS
	try {
		plus.navigator.setStatusBarStyle(style)
	} catch (e) {}
	// #endif
}

/**
 * 设置 App 状态栏背景色（仅 Android 生效）
 * 沉浸式状态下若不设置，状态栏会保留系统默认底色，
 * 与页面自定义头部色差明显，形成难看的一条拼接带
 */
export function setStatusBarBackground(color) {
	// #ifdef APP-PLUS
	try {
		plus.navigator.setStatusBarBackground(color)
	} catch (e) {}
	// #endif
}

/** 状态栏回归全局默认：白底 + 深色文字（与原生导航栏 #ffffff 无缝衔接） */
export const DEFAULT_STATUS_BAR_BG = '#ffffff'

export function resetStatusBar() {
	setStatusBarBackground(DEFAULT_STATUS_BAR_BG)
	setStatusBarStyle('dark')
}

/**
 * 页面 onShow 时调用：状态栏底色与文字色跟随页面头部，避免系统状态栏与页面头部撞色
 * @param {object} options
 * @param {string} options.background 头部顶部实际颜色（与 hero / head 顶部同色）
 * @param {boolean} options.light     深色头部传 true（白色状态栏文字）
 */
export function applyStatusBar(options = {}) {
	const { background = DEFAULT_STATUS_BAR_BG, light = false } = options
	// #ifdef APP-PLUS
	setStatusBarBackground(background)
	setStatusBarStyle(light ? 'light' : 'dark')
	// #endif
}

/**
 * 兼容旧调用：只关心文字颜色时使用
 * @param {boolean} darkBg 页面顶部是否为深色底
 */
export function applyStatusBarStyle(darkBg) {
	setStatusBarStyle(darkBg ? 'light' : 'dark')
}

/**
 * 自定义头部页面清单（与 pages.json 中 navigationStyle: "custom" 一一对应）
 *
 * 新增自定义头部页面时需在此登记，路由级同步会跳过这些页面，
 * 以免覆盖页面 onShow 中设置的状态栏颜色。
 */
const CUSTOM_HEADER_PAGES = [
	'/pages/login/index',
	'/pages/supplier/inquiry/index',
	'/pages/supplier/profile/index',
	'/pages/store/home/index',
	'/pages/store/mine/index'
]

/**
 * 门店端底部导航页面清单
 *
 * 自定义 tabBar 没有原生 switchTab 的语义，从首页宫格或统计跳到 tab 页必须
 * reLaunch，否则页面栈里会堆出多个 tab 页，返回时又退回上一个 tab。
 */
export const STORE_TAB_PATHS = [
	'/pages/store/home/index',
	'/pages/store/index/index',
	'/pages/store/inquiry/index',
	'/pages/store/receipt/index',
	'/pages/store/mine/index'
]

/**
 * 使用原生导航栏、但底色不是白色的页面
 * 状态栏要跟随导航栏底色，否则白底状态栏压在彩色导航栏上同样会拼色
 */
const PLAIN_PAGE_COLORS = [
	{ test: /^\/pages\/login\/agreement/, background: '#3b5bdb', light: true }
]

function normalizePath(url) {
	if (!url) return ''
	return String(url).split('?')[0]
}

function isCustomHeaderPage(url) {
	const path = normalizePath(url)
	return CUSTOM_HEADER_PAGES.indexOf(path) > -1
}

function resolvePlainPageStyle(url) {
	const path = normalizePath(url)
	for (let i = 0; i < PLAIN_PAGE_COLORS.length; i++) {
		if (PLAIN_PAGE_COLORS[i].test.test(path)) return PLAIN_PAGE_COLORS[i]
	}
	// 其余页面都是 globalStyle 的白底黑字导航栏
	return { background: DEFAULT_STATUS_BAR_BG, light: false }
}

let syncInstalled = false

/**
 * 注册路由级状态栏同步
 *
 * 只靠页面 onShow 是不够的：从深色 hero 页进入普通列表页时，普通页没有
 * 自定义头部、不会调 applyStatusBar，状态栏会残留上一页的深蓝，白色导航栏
 * 上方就多出一条深色拼接带。这里在跳转成功后按目标页导航栏色复位。
 *
 * 需在 App.vue 的 onLaunch 里最先调用。
 */
export function installStatusBarSync() {
	if (syncInstalled) return
	syncInstalled = true

	// #ifdef APP-PLUS
	const apis = ['navigateTo', 'redirectTo', 'reLaunch', 'switchTab']
	apis.forEach((api) => {
		try {
			uni.addInterceptor(api, {
				success: (res) => {
					const url = (res && res.url) || ''
					if (isCustomHeaderPage(url)) return
					const style = resolvePlainPageStyle(url)
					if (style) applyStatusBar(style)
				}
			})
		} catch (e) {}
	})
	// #endif
}
