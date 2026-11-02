package com.supplychain.module.store.dto;

import com.supplychain.module.store.entity.Store;
import com.supplychain.module.store.entity.StoreAccount;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 门店登录响应 DTO
 *
 * @author supply-chain
 * @since 2026-06-08
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "门店登录响应")
public class StoreLoginDTO {

    @Schema(description = "Token")
    private String token;

    @Schema(description = "账号信息")
    private StoreAccount account;

    @Schema(description = "门店信息")
    private Store store;

    @Schema(description = "门店ID")
    private Long storeId;
}
