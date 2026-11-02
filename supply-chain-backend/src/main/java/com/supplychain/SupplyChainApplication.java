package com.supplychain;

import org.dromara.x.file.storage.spring.EnableFileStorage;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 供应链协同采购平台-主启动类
 *
 * @author supply-chain
 * @since 2026-05-06
 */
@SpringBootApplication
@EnableFileStorage
@EnableScheduling
@MapperScan("com.supplychain.module.*.mapper")
public class SupplyChainApplication {

    /**
     * 启动供应链协同采购平台服务
     *
     * @param args 启动参数
     */
    public static void main(String[] args) {
        SpringApplication.run(SupplyChainApplication.class, args);
    }

}
