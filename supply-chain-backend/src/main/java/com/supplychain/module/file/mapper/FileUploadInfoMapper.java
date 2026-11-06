package com.supplychain.module.file.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.supplychain.module.file.entity.FileUploadInfo;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 文件上传记录Mapper接口
 *
 * @author supply-chain
 * @since 2026-06-08
 */
@Mapper
public interface FileUploadInfoMapper extends BaseMapper<FileUploadInfo> {

    /**
     * 根据业务类型查询记录
     *
     * @param objectType 业务类型
     * @return 记录列表
     */
    default List<FileUploadInfo> selectByBusinessType(String objectType) {
        return selectList(new LambdaQueryWrapper<FileUploadInfo>()
                .eq(FileUploadInfo::getObjectType, objectType)
                .eq(FileUploadInfo::getStatus, 0)
                .orderByDesc(FileUploadInfo::getCreateTime));
    }

    /**
     * 根据文件名查询记录
     *
     * @param filename 文件名
     * @return 记录列表
     */
    default FileUploadInfo selectByFilename(String filename){
        return selectOne(new LambdaQueryWrapper<FileUploadInfo>()
                .eq(FileUploadInfo::getFilename, filename)
                .orderByDesc(FileUploadInfo::getCreateTime));
    }

    /**
     * 根据业务ID查询记录
     *
     * @param objectId 业务ID
     * @return 记录列表
     */
    default List<FileUploadInfo> selectByBusinessId(String objectId) {
        return selectList(new LambdaQueryWrapper<FileUploadInfo>()
                .eq(FileUploadInfo::getObjectId, objectId)
                .eq(FileUploadInfo::getStatus, 0)
                .orderByDesc(FileUploadInfo::getCreateTime));
    }


    /**
     * 根据原始文件名查询记录
     *
     * @param originalFilename 原始文件名
     * @return 记录列表
     */
    default List<FileUploadInfo> selectByOriginalFilename(String originalFilename) {
        return selectList(new LambdaQueryWrapper<FileUploadInfo>()
                .like(FileUploadInfo::getOriginalFilename, originalFilename)
                .eq(FileUploadInfo::getStatus, 0)
                .orderByDesc(FileUploadInfo::getCreateTime));
    }

    /**
     * 根据URL查询记录
     *
     * @param url 文件URL
     * @return 记录列表
     */
    default List<FileUploadInfo> selectByUrl(String url) {
        return selectList(new LambdaQueryWrapper<FileUploadInfo>()
                .eq(FileUploadInfo::getUrl, url)
                .orderByDesc(FileUploadInfo::getCreateTime));
    }

    /**
     * 分页查询上传记录
     *
     * @param page         分页参数
     * @param queryWrapper 查询条件
     * @return 分页结果
     */
    default IPage<FileUploadInfo> selectPageWithCondition(Page<FileUploadInfo> page, LambdaQueryWrapper<FileUploadInfo> queryWrapper) {
        return selectPage(page, queryWrapper);
    }

    /**
     * 查询所有正常状态的记录
     *
     * @return 记录列表
     */
    default List<FileUploadInfo> selectAllNormal() {
        return selectList(new LambdaQueryWrapper<FileUploadInfo>()
                .eq(FileUploadInfo::getStatus, 0)
                .orderByDesc(FileUploadInfo::getCreateTime));
    }

    /**
     * 更新文件状态
     *
     * @param id     文件ID
     * @param status 状态
     * @return 更新条数
     */
    default int updateStatus(Long id, String status) {
        FileUploadInfo record = new FileUploadInfo();
        record.setId(id);
        record.setStatus(status);
        return updateById(record);
    }

    /**
     * 逻辑删除记录
     *
     * @param id 记录ID
     */
    default void deleteByIdWithLogic(Long id) {
        deleteById(id);
    }

    /**
     * 批量查询商品与异常工单中可能引用这些文件的 JSON，供删除前引用校验
     * <p>先用 LIKE 缩小范围，再由调用方精确解析比对，避免 JSON 字段格式异常导致 SQL 报错</p>
     */
    @Select("""
            <script>
            SELECT product_image AS candidate FROM quote_item
            WHERE deleted = 0 AND
            <foreach collection="fileIds" item="id" open="(" separator=" OR " close=")">
                product_image LIKE CONCAT('%', #{id}, '%')
            </foreach>
            UNION ALL
            SELECT product_video AS candidate FROM quote_item
            WHERE deleted = 0 AND
            <foreach collection="fileIds" item="id" open="(" separator=" OR " close=")">
                product_video LIKE CONCAT('%', #{id}, '%')
            </foreach>
            UNION ALL
            SELECT evidence_images AS candidate FROM purchase_order_abnormal
            WHERE deleted = 0 AND
            <foreach collection="fileIds" item="id" open="(" separator=" OR " close=")">
                evidence_images LIKE CONCAT('%', #{id}, '%')
            </foreach>
            UNION ALL
            SELECT evidence_files AS candidate FROM purchase_order_abnormal
            WHERE deleted = 0 AND
            <foreach collection="fileIds" item="id" open="(" separator=" OR " close=")">
                evidence_files LIKE CONCAT('%', #{id}, '%')
            </foreach>
            </script>
            """)
    List<String> selectReferencingJson(@Param("fileIds") List<Long> fileIds);
}
