<template>
	<view class="page">
		<!-- 背景插图 -->
		<image class="bg" src="/static/login-bg.jpg" mode="aspectFill" />
		<view class="veil"></view>

		<!-- 品牌区 -->
		<view class="brand">
			<image class="brand-logo" src="/static/logo.png" mode="aspectFit" />
			<text class="brand-name">供应链协同采购平台</text>
			<text class="brand-sub">采购协同 · 全链路清晰可控</text>
		</view>

		<!-- 登录表单 -->
		<view class="form-card">
			<!-- 身份切换 -->
			<view class="type-switch">
				<view class="type-btn" :class="{ active: loginForm.userType === 'store' }"
					@tap="switchUserType('store')">门店</view>
				<view class="type-btn" :class="{ active: loginForm.userType === 'supplier' }"
					@tap="switchUserType('supplier')">供应商</view>
			</view>

			<view class="input-group">
				<image class="input-icon" src="/static/icon/user.png" mode="aspectFit" />
				<input class="form-input" v-model="loginForm.username"
					:placeholder="loginForm.userType === 'supplier' ? '请输入供应商账号' : '请输入门店账号'"
					placeholder-class="input-placeholder" />
			</view>

			<view class="input-group">
				<image class="input-icon" src="/static/icon/pwd.png" mode="aspectFit" />
				<input class="form-input" v-model="loginForm.password" type="password" placeholder="请输入密码"
					placeholder-class="input-placeholder" />
			</view>

			<!-- 整行可点：勾选框保持固定尺寸，点文字也能切换 -->
			<view class="protocol-check" @tap="toggleProtocol">
				<view class="protocol-box" :class="{ checked: agreeProtocol }">
					<text v-if="agreeProtocol" class="protocol-tick">✓</text>
				</view>
				<text class="protocol-text">我已阅读并同意</text>
				<text class="protocol-link" @tap.stop="goToAgreement">《用户服务协议》</text>
			</view>

			<button class="btn-login" @tap="handleLogin">
				<text class="btn-text">登 录</text>
			</button>
		</view>

		<!-- 底部提示 -->
		<view class="footer">
			<!-- 服务器地址只在 App 端出现：H5 同源、小程序出包时已固定，用户都不需要关心 -->
			<!-- #ifdef APP-PLUS -->
			<text class="footer-server">服务器：{{ serverText }}</text>
			<!-- #endif -->
			<text class="footer-text">© 2026 供应链协同采购平台</text>
		</view>
	</view>
</template>

<script setup>
	import {
		ref
	} from 'vue'
	import authApi from '@/utils/auth.js'
	import {
		loadAllDict
	} from '@/utils/dict.js'
	import { onShow } from '@dcloudio/uni-app'
	import { applyStatusBar } from '@/utils/nav.js'
	import { getBaseUrl } from '@/utils/request'

	// 登录页深色背景主色：状态栏底色与之一致，避免白条拼接
	const PAGE_TOP_COLOR = '#0b1120'

	// 服务器地址随包固定，页面只展示不可修改
	const serverText = ref(getBaseUrl() || '未设置')

	// 只在 onShow 里着色：若在 onHide 复位，可能晚于新页面的 onShow，
	// 反而把新页面刚设好的状态栏色覆盖成白色。跳转复位交给路由拦截统一处理
	onShow(() => {
		applyStatusBar({ background: PAGE_TOP_COLOR, light: true })
		serverText.value = getBaseUrl() || '未设置'
	})

	const loginForm = ref({
		username: '',
		password: '',
		userType: 'store'
	})

	const agreeProtocol = ref(false)

	function toggleProtocol() {
		agreeProtocol.value = !agreeProtocol.value
	}

	function handleLogin() {
		if (!loginForm.value.username) {
			uni.showToast({
				title: '请输入用户名',
				icon: 'none'
			})
			return
		}
		if (!loginForm.value.password) {
			uni.showToast({
				title: '请输入密码',
				icon: 'none'
			})
			return
		}
		if (!agreeProtocol.value) {
			uni.showToast({
				title: '请先阅读并同意用户服务协议',
				icon: 'none'
			})
			return
		}

		uni.showLoading({
			title: '登录中...'
		})

		// 明文密码依赖 HTTPS 传输，由后端使用 BCrypt 加盐校验
		const data = {
			username: loginForm.value.username,
			password: loginForm.value.password
		}

		let loginPromise
		if (loginForm.value.userType === 'supplier') {
			loginPromise = authApi.supplierLogin(data)
		} else {
			loginPromise = authApi.storeLogin(data)
		}

		loginPromise.then(async (res) => {
			uni.hideLoading()
			uni.setStorageSync('token', res.token)
			uni.setStorageSync('userInfo', {
				username: loginForm.value.username,
				role: loginForm.value.userType,
				supplierId: res.supplier?.id || null,
				supplierName: res.supplierName || res.supplier?.supplierName || '',
				storeId: res.store?.id || null,
				storeName: res.store?.storeName || '',
				userId: res.user?.id || null,
				realName: res.user?.realName || ''
			})

			// 加载字典数据
			try {
				uni.showLoading({
					title: '初始化...'
				})
				await loadAllDict()
				uni.hideLoading()
			} catch (error) {
				uni.hideLoading()
				console.error('[登录] 字典加载失败，但不影响登录', error)
			}

			// 管理员重置密码后首次登录，必须先完成改密
			if (loginForm.value.userType === 'supplier' && res.needChangePassword) {
				uni.showToast({
					title: '请先修改初始密码',
					icon: 'none',
					duration: 1500
				})
				setTimeout(() => {
					uni.reLaunch({
						url: '/pages/supplier/profile/change-password'
					})
				}, 1500)
				return
			}

			uni.showToast({
				title: '登录成功',
				icon: 'success',
				duration: 1500
			})

			setTimeout(() => {
				if (loginForm.value.userType === 'supplier') {
					uni.reLaunch({
						url: '/pages/supplier/inquiry/index'
					})
				} else {
					uni.reLaunch({
						url: '/pages/store/index/index'
					})
				}
			}, 1500)
		}).catch((err) => {
			uni.hideLoading()
			console.error('登录失败', err)
		})
	}



	function switchUserType(type) {
		loginForm.value.userType = type
	}

	function goToAgreement() {
		uni.navigateTo({
			url: '/pages/login/agreement'
		})
	}
</script>
<style scoped>
	.page {
		position: relative;
		display: flex;
		flex-direction: column;
		min-height: 100vh;
		box-sizing: border-box;
		padding: 0 48rpx;
		background: #0b1120;
		overflow: hidden;
	}

	/* ========== 背景插图 ========== */
	.bg {
		position: absolute;
		top: 0;
		left: 0;
		right: 0;
		bottom: 0;
		width: 100%;
		height: 100%;
		z-index: 0;
	}

	.veil {
		position: absolute;
		top: 0;
		left: 0;
		right: 0;
		bottom: 0;
		z-index: 1;
		pointer-events: none;
		background: linear-gradient(180deg,
			rgba(6, 11, 24, 0.55) 0%,
			rgba(6, 11, 24, 0.1) 40%,
			rgba(6, 11, 24, 0.02) 55%,
			rgba(6, 11, 24, 0.62) 100%);
	}

	/* ========== 品牌区 ========== */
	.brand {
		position: relative;
		z-index: 2;
		display: flex;
		flex-direction: column;
		align-items: center;
		/* App 沉浸式取真实状态栏高度；小程序 25px；H5 为 0 由下方条件编译兜底 */
		padding-top: calc(var(--status-bar-height) + 100rpx);
		/* #ifdef H5 */
		padding-top: 72rpx;
		/* #endif */
	}

	.brand-logo {
		width: 128rpx;
		height: 128rpx;
		border-radius: 30rpx;
		box-shadow: 0 12rpx 32rpx rgba(2, 6, 18, 0.5);
	}

	.brand-name {
		margin-top: 28rpx;
		font-size: 38rpx;
		font-weight: 700;
		color: #ffffff;
		letter-spacing: 2rpx;
	}

	.brand-sub {
		margin-top: 12rpx;
		font-size: 24rpx;
		color: rgba(255, 255, 255, 0.55);
		letter-spacing: 1rpx;
	}

	/* ========== 登录表单 ========== */
	.form-card {
		position: relative;
		z-index: 2;
		margin-top: 56rpx;
		padding: 40rpx 32rpx 44rpx;
		background: rgba(255, 255, 255, 0.96);
		border-radius: 28rpx;
		box-shadow: 0 32rpx 80rpx -24rpx rgba(2, 6, 18, 0.6), 0 8rpx 24rpx -12rpx rgba(2, 6, 18, 0.35);
		overflow: hidden;
	}

	/* 卡片顶部品牌渐变条（同 PC） */
	.form-card::before {
		content: '';
		position: absolute;
		top: 0;
		left: 50%;
		transform: translateX(-50%);
		width: 96rpx;
		height: 6rpx;
		border-radius: 0 0 8rpx 8rpx;
		background: linear-gradient(90deg, #1a7fe8 0%, #006be6 100%);
	}

	.type-switch {
		display: flex;
		gap: 6rpx;
		padding: 6rpx;
		background: #f2f4f8;
		border-radius: 16rpx;
	}

	.type-btn {
		flex: 1;
		height: 68rpx;
		display: flex;
		align-items: center;
		justify-content: center;
		border-radius: 12rpx;
		font-size: 26rpx;
		color: #5c6679;
		transition: all 0.2s ease;
	}

	.type-btn.active {
		background: #ffffff;
		color: #006be6;
		font-weight: 600;
		box-shadow: 0 2rpx 8rpx rgba(16, 24, 40, 0.08);
	}

	.input-group {
		display: flex;
		align-items: center;
		height: 96rpx;
		margin-top: 24rpx;
		padding: 0 24rpx;
		background: #ffffff;
		border: 1rpx solid #e4e7ec;
		border-radius: 16rpx;
		transition: all 0.2s ease;
	}

	.input-group:focus-within {
		border-color: #006be6;
		box-shadow: 0 0 0 6rpx rgba(0, 107, 230, 0.1);
	}

	.input-icon {
		width: 36rpx;
		height: 36rpx;
		margin-right: 16rpx;
		opacity: 0.6;
		flex-shrink: 0;
	}

	.form-input {
		flex: 1;
		height: 100%;
		font-size: 28rpx;
		color: #101828;
	}

	.input-placeholder {
		color: #9aa3b2;
	}

	.protocol-check {
		min-height: 44px;
		box-sizing: border-box;
		margin-top: 20rpx;
		display: flex;
		align-items: center;
		/* 上下留白把可点高度拉到 44px 以上，手指不用瞄那 18px 的小框 */
		padding: 14rpx 0;
	}

	.protocol-box {
		width: 36rpx;
		height: 36rpx;
		border: 2rpx solid #c4cad6;
		border-radius: 8rpx;
		background: #ffffff;
		display: flex;
		align-items: center;
		justify-content: center;
		margin-right: 14rpx;
		flex-shrink: 0;
	}

	.protocol-box.checked {
		background: #006be6;
		border-color: #006be6;
	}

	.protocol-tick {
		color: #ffffff;
		font-size: 24rpx;
		line-height: 1;
	}

	.protocol-text {
		font-size: 24rpx;
		color: #8a94a6;
	}

	.protocol-link {
		font-size: 24rpx;
		color: #006be6;
		font-weight: 500;
	}

	.btn-login {
		width: 100%;
		height: 92rpx;
		line-height: 92rpx;
		margin-top: 32rpx;
		padding: 0;
		background: linear-gradient(135deg, #1a7fe8 0%, #006be6 100%);
		border: none;
		border-radius: 16rpx;
		box-shadow: 0 12rpx 28rpx -8rpx rgba(0, 107, 230, 0.5);
		transition: transform 0.16s ease;
	}

	.btn-login:active {
		transform: scale(0.985);
	}

	.btn-text {
		color: #ffffff;
		font-size: 30rpx;
		font-weight: 600;
		letter-spacing: 8rpx;
	}

	/* ========== 底部 ========== */
	.footer {
		position: relative;
		z-index: 2;
		margin-top: auto;
		padding: 44rpx 0 calc(36rpx + env(safe-area-inset-bottom));
		text-align: center;
	}

	.footer-server {
		display: block;
		margin-bottom: 14rpx;
		font-size: 22rpx;
		color: rgba(255, 255, 255, 0.55);
	}

	.footer-text {
		font-size: 22rpx;
		color: rgba(255, 255, 255, 0.45);
		letter-spacing: 1rpx;
	}

	/* #ifdef H5 */
	@media (min-width: 768px) {
		.page {
			width: 480px;
			margin: 0 auto;
			padding: 0 32px;
		}

		.bg,
		.veil {
			position: fixed;
			left: 0;
			top: 0;
			right: 0;
			bottom: 0;
			width: 100vw;
			height: 100vh;
		}

		.brand {
			padding-top: 48px;
		}

		.brand-logo {
			width: 64px;
			height: 64px;
			border-radius: 15px;
		}

		.brand-name {
			margin-top: 15px;
			font-size: 19px;
		}

		.brand-sub {
			margin-top: 6px;
			font-size: 12px;
		}

		.form-card {
			margin-top: 32px;
			padding: 28px 24px 30px;
			border-radius: 16px;
		}

		.form-card::before {
			width: 56px;
			height: 3px;
			border-radius: 0 0 4px 4px;
		}

		.type-btn {
			height: 38px;
			font-size: 13px;
			border-radius: 8px;
		}

		.input-group {
			height: 46px;
			margin-top: 14px;
			padding: 0 14px;
			border-radius: 10px;
		}

		.input-icon {
			width: 18px;
			height: 18px;
			margin-right: 10px;
		}

		.form-input {
			font-size: 14px;
		}

		.protocol-check {
			margin-top: 16px;
		}

		.protocol-text,
		.protocol-link {
			font-size: 12px;
		}

		.btn-login {
			height: 48px;
			line-height: 48px;
			margin-top: 18px;
			border-radius: 10px;
		}

		.btn-text {
			font-size: 16px;
			letter-spacing: 3px;
		}

		.footer {
			padding: 24px 0;
		}

		.footer-text {
			font-size: 11px;
		}
	}
	/* #endif */
</style>
