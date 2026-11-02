package com.supplychain.module.file.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.JacksonTypeHandler;
import com.supplychain.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.Map;

/**
 * 文件上传记录实体类
 * 记录所有文件上传操作，便于追踪和管理
 *
 * @author supply-chain
 * @since 2026-06-29
 */
@Data
@EqualsAndHashCode(callSuper = false)
@TableName(value = "file_upload_info", autoResultMap = true)
public class FileUploadInfo  extends BaseEntity {

    /**
     * 文件访问地址
     */
    private String url;

    /**
     * 文件大小，单位字节
     */
    private Long size;

    /**
     * 文件名称
     */
    private String filename;

    /**
     * 原始文件名
     */
    private String originalFilename;

    /**
     * 基础存储路径
     */
    private String basePath;

    /**
     * 存储路径
     */
    private String path;

    /**
     * 文件扩展名
     */
    private String ext;

    /**
     * MIME类型
     */
    private String contentType;

    /**
     * 存储平台
     */
    private String platform;

    /**
     * 缩略图访问路径
     */
    private String thUrl;

    /**
     * 缩略图名称
     */
    private String thFilename;

    /**
     * 缩略图大小，单位字节
     */
    private Long thSize;

    /**
     * 缩略图MIME类型
     */
    private String thContentType;

    /**
     * 文件所属对象id
     */
    private String objectId;

    /**
     * 文件所属对象类型，例如用户头像、评价图片等
     */
    private String objectType;

    /**
     * 文件元数据
     */
    @TableField(typeHandler = JacksonTypeHandler.class)
    private Map<String, String> metadata;

    /**
     * 文件用户元数据
     */
    @TableField(typeHandler = JacksonTypeHandler.class)
    private Map<String, String> userMetadata;

    /**
     * 缩略图元数据
     */
    @TableField(typeHandler = JacksonTypeHandler.class)
    private Map<String, String> thMetadata;

    /**
     * 缩略图用户元数据
     */
    @TableField(typeHandler = JacksonTypeHandler.class)
    private Map<String, String> thUserMetadata;

    /**
     * 状态：0-正常 1-已删除
     */
    private String status;
}
