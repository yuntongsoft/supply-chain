package com.supplychain.common.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 文件存储类型枚举，定义 x-file-storage 支持的存储平台编码与展示名称
 *
 * @author supply-chain
 * @since 2026-05-28
 */
@Getter
@AllArgsConstructor
public enum FileStorageEnum {
    // 华为云OBS
    HUAWEI_OBS("HUAWEI_OBS", "华为云OBS"),
    // 阿里云OSS
    ALIYUN_OSS("ALIYUN_OSS", "阿里云OSS"),
    // 七牛云Kodo
    QINIU_KODO("QINIU_KODO", "七牛云Kodo"),
    // 腾讯云COS
    TENCENT_COS("TENCENT_COS", "腾讯云COS"),
    // 百度云BOS
    BAIDU_BOS("BAIDU_BOS", "百度云BOS"),
    // 又拍云USS
    UPYUN_USS("UPYUN_USS", "又拍云USS"),
    // Minio
    MINIO("MINIO", "Minio"),
    // Amazon S3
    AMAZON_S3("AMAZON_S3", "Amazon S3"),
    // FTP
    FTP("FTP", "FTP"),
    // SFTP
    SFTP("SFTP", "SFTP"),
    // WebDAV
    WEBDAV("WEBDAV", "WebDAV"),
    // GoogleCloud Storage
    GOOGLE_CLOUD_STORAGE("GOOGLE_CLOUD_STORAGE", "GoogleCloud Storage"),
    // 本地
    LOCAL("LOCAL", "本地");

    /** 存储平台编码，与 x-file-storage 配置文件中的 platform 名称一致 */
    private final String code;
    /** 存储平台中文名称，用于后台下拉展示 */
    private final String name;

    /**
     * 按平台编码查找枚举，未匹配时返回 null
     *
     * @param code 存储平台编码，区分大小写
     * @return 对应枚举，找不到则为 null
     */
    public static FileStorageEnum getByCode(String code) {
        for (FileStorageEnum item : FileStorageEnum.values()) {
            if (item.getCode()==code){
                return item;
            }
        }
        return null;
    }
}
