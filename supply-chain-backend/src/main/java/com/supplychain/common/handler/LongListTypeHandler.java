package com.supplychain.common.handler;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.extension.handlers.AbstractJsonTypeHandler;
import org.apache.ibatis.type.JdbcType;
import org.apache.ibatis.type.MappedJdbcTypes;
import org.apache.ibatis.type.MappedTypes;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/**
 * List<Long> 的类型转换器类
 *
 * @author supply-chain
 * @since 2026-05-25
 */
@MappedTypes(List.class)
@MappedJdbcTypes({JdbcType.VARCHAR,JdbcType.LONGVARCHAR})
public class LongListTypeHandler  extends AbstractJsonTypeHandler<List<Long>> {

    /** 字段值中 Long 元素之间的分隔符（英文逗号） */
    private static final String COMMA = ",";

    public LongListTypeHandler() {
        super(List.class);
    }

    public LongListTypeHandler(Class<?> type) {
        super(type);
    }

    /**
     * 将数据库中的逗号分隔数字串解析为 Long 列表，空串返回 null
     *
     * @param value 数据库字段值，如 "1,2,3"
     * @return Long 列表
     */
    @Override
    public List<Long> parse(String value) {
        if (StrUtil.isNotBlank(value)){
            long[] longs = StrUtil.splitToLong(value, COMMA);
            return  Arrays.stream(longs).boxed().collect(Collectors.toList());
        }
        return null;
    }

    /**
     * 将 Long 列表拼接为逗号分隔的字符串写入数据库
     *
     * @param obj 待序列化的 Long 列表
     * @return 形如 "1,2,3" 的字符串
     */
    @Override
    public String toJson(List<Long> obj) {
        return CollUtil.join(obj, COMMA);

    }
}
