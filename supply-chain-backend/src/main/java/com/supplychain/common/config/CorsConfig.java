package com.supplychain.common.config;

import cn.hutool.core.util.StrUtil;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;

/**
 * 跨域配置
 * 仅允许配置白名单中的来源跨域访问后端接口
 *
 * @author supply-chain
 * @since 2026-05-12
 */
@Configuration
public class CorsConfig {

    /**
     * 允许跨域的来源白名单，多个用逗号分隔，可通过环境变量 CORS_ALLOWED_ORIGINS 覆盖
     */
    @Value("${cors.allowed-origins:http://localhost:3000,http://127.0.0.1:3000,http://localhost:5173,http://127.0.0.1:5173}")
    private String allowedOrigins;

    /**
     * 注册全局跨域过滤器，仅放行白名单来源并允许携带 Cookie
     *
     * @return 应用于 /** 路径的跨域过滤器
     */
    @Bean
    public CorsFilter corsFilter() {
        CorsConfiguration config = new CorsConfiguration();
        for (String origin : StrUtil.split(allowedOrigins, ',')) {
            if (StrUtil.isNotBlank(origin)) {
                config.addAllowedOriginPattern(origin.trim());
            }
        }
        // 允许携带认证信息
        config.setAllowCredentials(true);
        // 允许所有HTTP方法
        config.addAllowedMethod("*");
        // 允许所有请求头
        config.addAllowedHeader("*");
        // 预检请求缓存时间
        config.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return new CorsFilter(source);
    }
}
