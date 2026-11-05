package com.supplychain.module.file.service.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.io.FileUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.common.exception.BusinessException;
import com.supplychain.common.enums.FileStorageEnum;
import com.supplychain.common.dto.PageParam;
import com.supplychain.common.dto.PageResult;
import com.supplychain.module.file.dto.FileConfigDto;
import com.supplychain.module.file.entity.FileStorageConfig;
import com.supplychain.module.file.mapper.FileStorageConfigMapper;
import com.supplychain.module.file.service.FileConfigService;
import com.supplychain.module.file.vo.FileConfigAddVO;
import com.supplychain.module.file.vo.FileConfigEditVO;
import com.supplychain.module.file.vo.FileConfigPageVO;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.x.file.storage.core.FileStorageProperties;
import org.dromara.x.file.storage.core.FileStorageService;
import org.dromara.x.file.storage.core.FileStorageServiceBuilder;
import org.dromara.x.file.storage.core.platform.FileStorage;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 文件配置服务实现类
 *
 * @author supply-chain
 * @since 2026-07-09
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FileConfigServiceImpl implements FileConfigService {

    /**
     * 文件存储配置 Mapper，负责配置的增删改查与主配置标记维护
     */
    private final FileStorageConfigMapper fileStorageConfigMapper;

    /**
     * x-file-storage 存储服务，运行时按配置动态注册各云厂商存储平台
     */
    @Autowired
    private FileStorageService fileStorageService;

    /**
     * 初始化文件存储配置
     */
    @PostConstruct
    public void init() {
        refreshStorages();
    }

    /**
     * 按数据库中的启用配置重建运行时存储平台
     * <p>
     * 平台实例只在启动时注册过一次，配置增删改后不重建就一直用旧参数，
     * 表现为「改了文件配置必须重启服务才生效」。这里先构建新实例再从头部插入，
     * 保证切换期间上传仍能按平台名命中新配置；旧实例最后移出并关闭。
     * </p>
     * <p>
     * 构建失败时保留原有平台，避免一条错误配置导致所有上传不可用。
     * </p>
     */
    private synchronized void refreshStorages() {
        List<FileStorage> fresh = new ArrayList<>();
        Set<String> freshPlatforms = new HashSet<>();
        for (FileStorageConfig fileConfig : fileStorageConfigMapper.selectAllEnabled()) {
            try {
                List<FileStorage> built = buildStorages(fileConfig);
                fresh.addAll(built);
                for (FileStorage storage : built) {
                    if (storage.getPlatform() != null) freshPlatforms.add(storage.getPlatform());
                }
            } catch (Exception e) {
                // 单条脏配置不影响其他平台加载
                log.error("加载文件存储配置失败: id={}, storage={}", fileConfig.getId(), fileConfig.getStorage(), e);
            }
        }

        // 主配置平台没构建出来时保留旧平台，避免把还能用的上传链路清空
        FileStorageConfig master = fileStorageConfigMapper.selectMasterConfig();
        if (master != null && !freshPlatforms.contains(master.getStorage())) {
            log.error("主配置平台构建失败，保留原有平台: masterId={}, storage={}", master.getId(), master.getStorage());
            fresh.forEach(this::closeQuietly);
            return;
        }

        CopyOnWriteArrayList<FileStorage> list = fileStorageService.getFileStorageList();
        List<FileStorage> stale = new ArrayList<>();
        for (FileStorage storage : list) {
            if (isManagedPlatform(storage.getPlatform())) {
                stale.add(storage);
            }
        }

        // 新实例排在前面，平台名相同时优先命中新配置
        list.addAll(0, fresh);
        list.removeAll(stale);
        for (FileStorage storage : stale) {
            closeQuietly(storage);
        }
        log.info("文件存储配置已刷新: 平台={}", freshPlatforms);
    }

    /**
     * 关闭不再使用的存储平台，释放连接与句柄
     */
    private void closeQuietly(FileStorage storage) {
        try {
            storage.close();
        } catch (Exception e) {
            log.warn("关闭文件存储平台失败: platform={}", storage.getPlatform(), e);
        }
    }

    /**
     * 事务提交后再刷新，避免回滚时运行时平台与数据库不一致
     */
    private void refreshStoragesAfterCommit() {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            refreshStorages();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                refreshStorages();
            }
        });
    }

    /**
     * 判断平台是否由数据库配置托管（刷新时只清理这些实例）
     */
    private boolean isManagedPlatform(String platform) {
        for (FileStorageEnum item : FileStorageEnum.values()) {
            if (item.getCode().equals(platform)) return true;
        }
        return false;
    }

    /**
     * 新增文件存储配置，配置内容以 JSON 字符串落库
     * <p>
     * 若标记为主配置则先清除其他配置的主配置状态；编号 code 由随机字符串生成
     * </p>
     *
     * @param fileConfigAddVO 配置新增参数，含名称、存储类型、配置项与备注
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void createFileConfig(FileConfigAddVO fileConfigAddVO) {
        FileStorageConfig config = new FileStorageConfig();
        config.setName(fileConfigAddVO.getName());
        config.setStorage(fileConfigAddVO.getStorage());
        config.setConfig(JSONUtil.toJsonStr(fileConfigAddVO.getConfig()));
        config.setRemark(fileConfigAddVO.getRemark());
        
        // 处理主配置标志
        if (Boolean.TRUE.equals(fileConfigAddVO.getMaster())) {
            // 先取消所有主配置
            fileStorageConfigMapper.clearMaster();
            config.setMaster(true);
        } else {
            config.setMaster(false);
        }
        
        // 生成唯一的存储编号
        config.setCode(cn.hutool.core.util.RandomUtil.randomString(10));

        fileStorageConfigMapper.insert(config);
        log.info("创建文件配置成功: id={}, name={}", config.getId(), config.getName());
        refreshStoragesAfterCommit();
    }

    /**
     * 修改文件存储配置
     * <p>
     * 设为主配置时会先清除其他配置的主配置标记；明确传 false 时取消当前主配置
     * </p>
     *
     * @param fileConfigEditVO 配置编辑参数
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateFileConfig(FileConfigEditVO fileConfigEditVO) {
        FileStorageConfig config = fileStorageConfigMapper.selectById(fileConfigEditVO.getId());
        if (config == null) {
            throw new BusinessException("文件配置不存在");
        }

        config.setName(fileConfigEditVO.getName());
        config.setStorage(fileConfigEditVO.getStorage());
        config.setConfig(JSONUtil.toJsonStr(keepStoredSecrets(fileConfigEditVO.getConfig(), config.getConfig())));
        config.setRemark(fileConfigEditVO.getRemark());
        
        // 处理主配置标志
        if (Boolean.TRUE.equals(fileConfigEditVO.getMaster()) && !Boolean.TRUE.equals(config.getMaster())) {
            // 如果要设为主配置且当前不是主配置
            fileStorageConfigMapper.clearMaster();
            config.setMaster(true);
        } else if (Boolean.FALSE.equals(fileConfigEditVO.getMaster())) {
            // 如果明确取消主配置
            config.setMaster(false);
        }

        fileStorageConfigMapper.updateById(config);
        log.info("更新文件配置成功: id={}, name={}", config.getId(), config.getName());
        refreshStoragesAfterCommit();
    }

    /**
     * 将指定配置设为主配置，同时取消其他配置的主配置标记
     *
     * @param id 配置 ID
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateFileConfigMaster(Long id) {
        FileStorageConfig config = fileStorageConfigMapper.selectById(id);
        if (config == null) {
            throw new BusinessException("文件配置不存在");
        }

        // 先取消所有主配置
        fileStorageConfigMapper.clearMaster();

        // 设置当前配置为主配置
        config.setMaster(true);
        fileStorageConfigMapper.updateById(config);

        log.info("设置文件配置为主配置: id={}", id);
        refreshStoragesAfterCommit();
    }

    /**
     * 删除文件存储配置，主配置不允许删除
     *
     * @param id 配置 ID
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteFileConfig(Long id) {
        FileStorageConfig config = fileStorageConfigMapper.selectById(id);
        if (config == null) {
            throw new BusinessException("文件配置不存在");
        }

        if (Boolean.TRUE.equals(config.getMaster())) {
            throw new BusinessException("不能删除主配置");
        }
        fileStorageConfigMapper.deleteById(config);
        log.info("删除文件配置成功: id={}", id);
        refreshStoragesAfterCommit();
    }

    /**
     * 按 ID 查询文件配置详情，配置项以 JSON 对象形式返回
     *
     * @param id 配置 ID
     * @return 配置详情，含名称、存储类型、配置项、是否主配置与创建时间
     */
    @Override
    public FileConfigDto getFileConfig(Long id) {
        FileStorageConfig config = fileStorageConfigMapper.selectById(id);
        if (config == null) {
            throw new BusinessException("文件配置不存在");
        }

        return convertToDto(config);
    }

    /**
     * 分页查询文件配置，支持按名称模糊搜索与存储类型过滤，按创建时间倒序
     *
     * @param pageParam        分页参数
     * @param fileConfigPageVO 查询条件，可为空
     * @return 配置分页结果
     */
    @Override
    public PageResult<FileConfigDto> page(PageParam pageParam, FileConfigPageVO fileConfigPageVO) {
        Page<FileStorageConfig> page = new Page<>(pageParam.getPageNum(), pageParam.getPageSize());

        LambdaQueryWrapper<FileStorageConfig> queryWrapper = new LambdaQueryWrapper<>();

        if (fileConfigPageVO != null) {
            if (fileConfigPageVO.getKeyword() != null && !fileConfigPageVO.getKeyword().isEmpty()) {
                queryWrapper.like(FileStorageConfig::getName, fileConfigPageVO.getKeyword());
            }
            if (fileConfigPageVO.getStorage() != null && !fileConfigPageVO.getStorage().isEmpty()) {
                queryWrapper.eq(FileStorageConfig::getStorage, fileConfigPageVO.getStorage());
            }
        }

        queryWrapper.orderByDesc(FileStorageConfig::getCreateTime);

        IPage<FileStorageConfig> resultPage = fileStorageConfigMapper.selectPage(page, queryWrapper);

        PageResult<FileConfigDto> pageResult = new PageResult<>();
        pageResult.setTotal(resultPage.getTotal());
        pageResult.setPageNum((int) resultPage.getCurrent());
        pageResult.setPageSize((int) resultPage.getSize());
        pageResult.setRecords(resultPage.getRecords().stream().map(this::convertToDto).toList());

        return pageResult;
    }

    /**
     * 转换为DTO
     */
    private FileConfigDto convertToDto(FileStorageConfig config) {
        FileConfigDto dto = new FileConfigDto();
        dto.setId(config.getId());
        dto.setName(config.getName());
        dto.setStorage(config.getStorage());
        dto.setConfig(maskSecrets(config.getConfig()));
        dto.setRemark(config.getRemark());
        dto.setMaster(config.getMaster());
        dto.setCreateTime(config.getCreateTime());
        dto.setCode(config.getCode());
        return dto;
    }

    /** 密钥字段在接口中只返回掩码，避免存储凭证回显到浏览器 */
    private static final String SECRET_MASK = "******";

    private Map<String, Object> maskSecrets(String configJson) {
        JSONObject masked = StrUtil.isBlank(configJson) ? JSONUtil.createObj() : JSONUtil.parseObj(configJson);
        for (String key : masked.keySet()) {
            Object value = masked.get(key);
            if (isSecretKey(key) && value != null && StrUtil.isNotBlank(value.toString())) {
                masked.set(key, SECRET_MASK);
            }
        }
        return masked;
    }

    /**
     * 编辑时前端回传的是掩码，密钥没改过就沿用库里的真实值
     */
    private Map<String, Object> keepStoredSecrets(Map<String, Object> incoming, String storedJson) {
        JSONObject merged = JSONUtil.parseObj(incoming);
        JSONObject stored = StrUtil.isBlank(storedJson) ? JSONUtil.createObj() : JSONUtil.parseObj(storedJson);
        for (String key : merged.keySet()) {
            if (SECRET_MASK.equals(merged.getStr(key)) && stored.containsKey(key)) {
                merged.set(key, stored.get(key));
            }
        }
        return merged;
    }

    private boolean isSecretKey(String key) {
        String lower = key.toLowerCase(Locale.ROOT);
        return lower.contains("secret") || lower.contains("password") || lower.contains("token")
                || "accesskey".equals(lower) || "accesskeyid".equals(lower);
    }

    /**
     * 按单条配置构建存储平台实例，未匹配到存储类型时返回空列表
     */
    private List<FileStorage> buildStorages(FileStorageConfig fileConfig) {
        CopyOnWriteArrayList<FileStorage> list = new CopyOnWriteArrayList<>();
        addStorageAll(fileConfig, list);
        return list;
    }

    /**
     * 增加文件存储配置
     * @param fileConfig
     * @param list
     */
    private void addStorageAll(FileStorageConfig fileConfig, CopyOnWriteArrayList<FileStorage> list){
        //增加文件存储配置
        //华为云OBS
        if(FileStorageEnum.HUAWEI_OBS.getCode().equals(fileConfig.getStorage())){
            FileStorageProperties.HuaweiObsConfig config = BeanUtil.toBean(fileConfig.getConfig(), FileStorageProperties.HuaweiObsConfig.class);
            config.setPlatform(fileConfig.getStorage());
            list.addAll(FileStorageServiceBuilder.buildHuaweiObsFileStorage(Collections.singletonList(config),null));
        }
        //阿里云OSS
        if(FileStorageEnum.ALIYUN_OSS.getCode().equals(fileConfig.getStorage())){
            FileStorageProperties.AliyunOssConfig config = BeanUtil.toBean(fileConfig.getConfig(), FileStorageProperties.AliyunOssConfig.class);
            config.setPlatform(fileConfig.getStorage());
            list.addAll(FileStorageServiceBuilder.buildAliyunOssFileStorage(Collections.singletonList(config),null));
        }
        //七牛云Kodo
        if(FileStorageEnum.QINIU_KODO.getCode().equals(fileConfig.getStorage())){
            FileStorageProperties.QiniuKodoConfig config = BeanUtil.toBean(fileConfig.getConfig(), FileStorageProperties.QiniuKodoConfig.class);
            config.setPlatform(fileConfig.getStorage());
            list.addAll(FileStorageServiceBuilder.buildQiniuKodoFileStorage(Collections.singletonList(config),null));
        }
        //腾讯云COS
        if(FileStorageEnum.TENCENT_COS.getCode().equals(fileConfig.getStorage())){
            FileStorageProperties.TencentCosConfig config = BeanUtil.toBean(fileConfig.getConfig(), FileStorageProperties.TencentCosConfig.class);
            config.setPlatform(fileConfig.getStorage());
            list.addAll(FileStorageServiceBuilder.buildTencentCosFileStorage(Collections.singletonList(config),null));
        }
        //百度云BOS
        if(FileStorageEnum.BAIDU_BOS.getCode().equals(fileConfig.getStorage())){
            FileStorageProperties.BaiduBosConfig config = BeanUtil.toBean(fileConfig.getConfig(), FileStorageProperties.BaiduBosConfig.class);
            config.setPlatform(fileConfig.getStorage());
            list.addAll(FileStorageServiceBuilder.buildBaiduBosFileStorage(Collections.singletonList(config),null));
        }
        //又拍云USS
        if(FileStorageEnum.UPYUN_USS.getCode().equals(fileConfig.getStorage())){
            FileStorageProperties.UpyunUssConfig config = BeanUtil.toBean(fileConfig.getConfig(), FileStorageProperties.UpyunUssConfig.class);
            config.setPlatform(fileConfig.getStorage());
            list.addAll(FileStorageServiceBuilder.buildUpyunUssFileStorage(Collections.singletonList(config),null));
        }
        //Minio
        if(FileStorageEnum.MINIO.getCode().equals(fileConfig.getStorage())){
            FileStorageProperties.MinioConfig config = BeanUtil.toBean(fileConfig.getConfig(), FileStorageProperties.MinioConfig.class);
            config.setPlatform(fileConfig.getStorage());
            list.addAll(FileStorageServiceBuilder.buildMinioFileStorage(Collections.singletonList(config),null));
        }
        //Amazon S3
        if(FileStorageEnum.AMAZON_S3.getCode().equals(fileConfig.getStorage())){
            FileStorageProperties.AmazonS3Config config = BeanUtil.toBean(fileConfig.getConfig(), FileStorageProperties.AmazonS3Config.class);
            config.setPlatform(fileConfig.getStorage());
            list.addAll(FileStorageServiceBuilder.buildAmazonS3FileStorage(Collections.singletonList(config),null));
        }
        //FTP
        if(FileStorageEnum.FTP.getCode().equals(fileConfig.getStorage())){
            FileStorageProperties.FtpConfig config = BeanUtil.toBean(fileConfig.getConfig(), FileStorageProperties.FtpConfig.class);
            config.setPlatform(fileConfig.getStorage());
            list.addAll(FileStorageServiceBuilder.buildFtpFileStorage(Collections.singletonList(config),null));
        }
        //SFTP
        if(FileStorageEnum.SFTP.getCode().equals(fileConfig.getStorage())){
            FileStorageProperties.SftpConfig config = BeanUtil.toBean(fileConfig.getConfig(), FileStorageProperties.SftpConfig.class);
            config.setPlatform(fileConfig.getStorage());
            list.addAll(FileStorageServiceBuilder.buildSftpFileStorage(Collections.singletonList(config),null));
        }
        //WebDAV
        if(FileStorageEnum.WEBDAV.getCode().equals(fileConfig.getStorage())){
            FileStorageProperties.WebDavConfig config = BeanUtil.toBean(fileConfig.getConfig(), FileStorageProperties.WebDavConfig.class);
            config.setPlatform(fileConfig.getStorage());
            list.addAll(FileStorageServiceBuilder.buildWebDavFileStorage(Collections.singletonList(config),null));
        }
        //GoogleCloud Storage
        if(FileStorageEnum.GOOGLE_CLOUD_STORAGE.getCode().equals(fileConfig.getStorage())){
            FileStorageProperties.GoogleCloudStorageConfig config = BeanUtil.toBean(fileConfig.getConfig(), FileStorageProperties.GoogleCloudStorageConfig.class);
            config.setPlatform(fileConfig.getStorage());
            list.addAll(FileStorageServiceBuilder.buildGoogleCloudStorageFileStorage(Collections.singletonList(config),null));
        }
        //本地存储
        if(FileStorageEnum.LOCAL.getCode().equals(fileConfig.getStorage())){
            JSONObject configJson = JSONUtil.parseObj(fileConfig.getConfig());
            FileStorageProperties.LocalConfig config = BeanUtil.toBean(configJson, FileStorageProperties.LocalConfig.class);
            // 确保存储目录存在
            FileUtil.mkdir(config.getBasePath());
            config.setPlatform(fileConfig.getStorage());
            list.addAll(FileStorageServiceBuilder.buildLocalFileStorage(Collections.singletonList(config)));
        }
    }
}