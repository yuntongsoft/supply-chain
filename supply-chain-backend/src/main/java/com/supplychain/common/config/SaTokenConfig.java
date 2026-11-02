package com.supplychain.common.config;

import cn.dev33.satoken.interceptor.SaInterceptor;
import cn.dev33.satoken.router.SaRouter;
import cn.dev33.satoken.stp.StpUtil;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Sa-Token 权限认证配置
 * 注册路由拦截器，定义需要登录认证的接口路径
 *
 * @author supply-chain
 * @since 2026-05-07
 */
@Configuration
public class SaTokenConfig implements WebMvcConfigurer {

    /**
     * 注册拦截器，排除登录接口和静态资源
     */
    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new SaInterceptor(handle -> {
                    // 登录认证 -- 拦截所有路由
                    SaRouter.match("/**")
                            // 排除无需认证的接口
                            .notMatch(
                                    "/api/admin/auth/login",
                                    "/api/store/auth/login",
                                    "/api/store/auth/logout",
                                    "/api/store/notification/**",
                                    "/api/supplier/auth/login",
                                    "/api/supplier/auth/logout",
                                    "/api/admin/file/file/preview/**",
                                    "/api/admin/file/preview/**",
                                    "/auth/captcha",
                                    "/doc.html",
                                    "/swagger-ui/**",
                                    "/swagger-resources/**",
                                    "/v3/api-docs/**",
                                    "/webjars/**",
                                    "/favicon.ico",
                                    "/error"
                            )
                            .check(r -> StpUtil.checkLogin());
                }))
                .addPathPatterns("/**");
    }
}