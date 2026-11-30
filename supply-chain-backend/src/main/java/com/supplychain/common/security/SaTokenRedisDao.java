package com.supplychain.common.security;

import cn.dev33.satoken.dao.SaTokenDao;
import cn.dev33.satoken.dao.auto.SaTokenDaoByObjectFollowString;
import cn.dev33.satoken.util.SaFoxUtil;
import lombok.RequiredArgsConstructor;
import org.redisson.api.RBucket;
import org.redisson.api.RedissonClient;
import org.redisson.client.codec.StringCodec;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Sa-Token 登录态会话的 Redis 存储。
 *
 * <p>不复用 sa-token-redis-template：它更新会话时发 SET ... KEEPTTL，而 Redisson 的连接适配器
 * 只在该命令的 setGet 分支处理 KEEPTTL，走普通 set 会拼出非法的过期时间。项目已有 Redisson 客户端，
 * 直接用它读写可以保持单一连接，也避开该不兼容点。</p>
 *
 * <p>读写固定用 StringCodec：会话值本身是 JSON 文本，用默认 Kryo 编解码会和客户端实例、类注册表绑定，
 * 换一次客户端或重启就可能解不开。</p>
 *
 * <p>所有键统一加本项目的命名空间前缀：本机 Redis 可能和别的应用共用同一个库，Sa-Token 的
 * 会话键只带 token 名（默认 Authorization），不加前缀会和其他 Sa-Token 应用互相覆盖。</p>
 *
 * @author supply-chain
 * @since 2026-11-30
 */
@Component
@RequiredArgsConstructor
public class SaTokenRedisDao implements SaTokenDaoByObjectFollowString {

    private static final int SCAN_COUNT = 1000;
    private static final String NAMESPACE = "supply-chain:satoken:";

    private final RedissonClient redissonClient;

    @Override
    public String get(String key) {
        return bucket(key).get();
    }

    @Override
    public void set(String key, String value, long timeout) {
        if (timeout == 0 || timeout <= SaTokenDao.NOT_VALUE_EXPIRE) {
            return;
        }
        RBucket<String> bucket = bucket(key);
        if (timeout == SaTokenDao.NEVER_EXPIRE) {
            bucket.set(value);
        } else {
            bucket.set(value, Duration.ofSeconds(timeout));
        }
    }

    @Override
    public void update(String key, String value) {
        bucket(key).setAndKeepTTL(value);
    }

    @Override
    public void delete(String key) {
        bucket(key).delete();
    }

    @Override
    public long getTimeout(String key) {
        long remainMs = bucket(key).remainTimeToLive();
        if (remainMs == SaTokenDao.NEVER_EXPIRE || remainMs == SaTokenDao.NOT_VALUE_EXPIRE) {
            return remainMs;
        }
        // 与 Redis TTL 一致按四舍五入到秒，避免不足 1 秒的会话被当成已过期
        return (remainMs + 500) / 1000;
    }

    @Override
    public void updateTimeout(String key, long timeout) {
        if (timeout == SaTokenDao.NEVER_EXPIRE) {
            if (getTimeout(key) != SaTokenDao.NEVER_EXPIRE) {
                String value = get(key);
                if (value != null) {
                    set(key, value, SaTokenDao.NEVER_EXPIRE);
                }
            }
            return;
        }
        if (timeout <= 0) {
            bucket(key).delete();
            return;
        }
        bucket(key).expire(Duration.ofSeconds(timeout));
    }

    @Override
    public List<String> searchData(String prefix, String keyword, int start, int size, boolean sortType) {
        List<String> keys = new ArrayList<>();
        String pattern = NAMESPACE + prefix + "*" + keyword + "*";
        for (String key : redissonClient.getKeys().getKeysByPattern(pattern, SCAN_COUNT)) {
            keys.add(key.substring(NAMESPACE.length()));
        }
        return SaFoxUtil.searchList(keys, start, size, sortType);
    }

    private RBucket<String> bucket(String key) {
        return redissonClient.getBucket(NAMESPACE + key, StringCodec.INSTANCE);
    }
}