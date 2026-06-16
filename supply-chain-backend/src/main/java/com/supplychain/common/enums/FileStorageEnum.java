package com.supplychain.common.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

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

    private final String code;
    private final String name;
    public static FileStorageEnum getByCode(String code) {
        for (FileStorageEnum item : FileStorageEnum.values()) {
            if (item.getCode()==code){
                return item;
            }
        }
        return null;
    }
}
