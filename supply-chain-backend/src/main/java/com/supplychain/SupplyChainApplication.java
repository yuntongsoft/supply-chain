package com.supplychain;

import org.dromara.x.file.storage.spring.EnableFileStorage;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 供应链协同采购平台-主启动类
 *
 * @author supplychain
 */
@SpringBootApplication
@EnableFileStorage
@MapperScan("com.supplychain.module.*.mapper")
public class SupplyChainApplication {

    public static void main(String[] args) {
        SpringApplication.run(SupplyChainApplication.class, args);
    }

}
