package com.supplychain.common.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Knife4j 接口文档配置
 * 配置 API 文档标题、描述、版本等信息
 *
 * @author supply-chain
 * @since 2026-05-11
 */
@Configuration
public class Knife4jConfig {

    /**
     * 自定义 OpenAPI 信息
     */
    @Bean
    public OpenAPI customOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("供应链协同采购平台API")
                        .description("供应链协同采购平台后端接口文档，涵盖门店端、供应商端、管理后台全链路接口")
                        .version("1.0.0")
                        .contact(new Contact()
                                .name("供应链协同采购平台")
                                .email("support@supplychain.com")));
    }
}
