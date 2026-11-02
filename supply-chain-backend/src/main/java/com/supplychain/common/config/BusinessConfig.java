package com.supplychain.common.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 业务配置类
 * 从 application.yml 中读取 business 开头的配置项
 *
 * @author supply-chain
 * @since 2026-05-25
 */
@Data
@Component
@ConfigurationProperties(prefix = "business")
public class BusinessConfig {
    
    /**
     * 用户相关配置
     */
    private UserConfig user = new UserConfig();
    
    @Data
    public static class UserConfig {
        /**
         * 用户初始默认密码
         * 用于新用户创建和密码重置
         */
        private String defaultPassword = "123456";
    }
}
