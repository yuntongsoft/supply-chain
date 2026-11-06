package com.supplychain.common.config;

import cn.dev33.satoken.exception.NotPermissionException;
import cn.dev33.satoken.interceptor.SaInterceptor;
import cn.dev33.satoken.router.SaRouter;
import cn.dev33.satoken.stp.StpUtil;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Sa-Token 权限认证配置
 * 注册路由拦截器，定义需要登录认证的接口路径，并按接口前缀校验账号来源
 *
 * @author supply-chain
 * @since 2026-05-07
 */
@Configuration
public class SaTokenConfig implements WebMvcConfigurer {

    /**
     * 无需登录即可访问的路径
     */
    private static final String[] PUBLIC_PATHS = {
            "/api/admin/auth/login",
            "/api/store/auth/login",
            "/api/store/auth/logout",
            "/api/supplier/auth/login",
            "/api/supplier/auth/logout",
            "/api/admin/file/file/preview/**",
            "/api/admin/file/preview/**",
            "/api/admin/file/download/**",
            "/auth/captcha",
            "/doc.html",
            "/swagger-ui/**",
            "/swagger-resources/**",
            "/v3/api-docs/**",
            "/webjars/**",
            "/favicon.ico",
            "/error"
    };

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new SaInterceptor(handle -> {
                    SaRouter.match("/**")
                            .notMatch(PUBLIC_PATHS)
                            .check(r -> StpUtil.checkLogin());

                    SaRouter.match("/api/admin/**")
                            .notMatch("/api/admin/auth/login", "/api/admin/dict/all",
                                    "/api/admin/file/preview/**", "/api/admin/file/file/preview/**",
                                    "/api/admin/file/download/**")
                            .check(r -> requireSource("admin"));
                    SaRouter.match("/api/store/**")
                            .notMatch("/api/store/auth/login", "/api/store/auth/logout")
                            .check(r -> requireSource("store"));
                    SaRouter.match("/api/supplier/**")
                            .notMatch("/api/supplier/auth/login", "/api/supplier/auth/logout")
                            .check(r -> requireSource("supplier"));
                }))
                .addPathPatterns("/**");
    }

    /**
     * 校验当前登录账号的来源与接口前缀一致，避免门店/供应商 Token 调用管理端接口
     */
    private void requireSource(String expected) {
        Object source = StpUtil.getTokenSession().get("source");
        if (!expected.equals(source)) {
            throw new NotPermissionException("当前账号无权访问该接口");
        }
    }
}
