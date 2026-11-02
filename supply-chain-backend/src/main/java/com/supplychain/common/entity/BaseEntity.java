package com.supplychain.common.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 基础实体类 - 所有数据库表的公共字段
 *
 * 包含 MyBatis-Plus 全局逻辑删除配置：
 * - 查询时自动添加 WHERE deleted = 0
 * - 删除时自动执行 UPDATE SET deleted = 1
 * - 无需在代码中手动处理 deleted 字段
 *
 * @author supply-chain
 * @since 2026-05-08
 */
@Data
public class BaseEntity {

    /**
     * 主键ID
     */
    @JsonProperty("id")
    private Long id;

    /**
     * 创建时间
     */
    @JsonProperty("createTime")
    private LocalDateTime createTime;

    /**
     * 更新时间
     */
    @JsonProperty("updateTime")
    private LocalDateTime updateTime;

    /**
     * 逻辑删除标记：0-未删除 1-已删除
     * 
     * 由 MyBatis-Plus 全局配置自动处理：
     * - logic-delete-field: deleted
     * - logic-delete-value: 1
     * - logic-not-delete-value: 0
     * 
     * 注意：
     * 1. 查询时自动添加 WHERE deleted = 0，无需手动指定
     * 2. 调用 mapper.deleteById() 时自动执行 UPDATE SET deleted = 1
     * 3. 自定义 XML 查询仍需手动添加 deleted = 0 条件
     */
    @TableLogic
    @JsonProperty("deleted")
    private Integer deleted;
}
