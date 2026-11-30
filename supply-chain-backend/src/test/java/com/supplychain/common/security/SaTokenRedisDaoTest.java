package com.supplychain.common.security;

import cn.dev33.satoken.dao.SaTokenDao;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.redisson.api.RBucket;
import org.redisson.api.RKeys;
import org.redisson.api.RedissonClient;
import org.redisson.client.codec.StringCodec;

import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SaTokenRedisDaoTest {

    private static final String KEY = "satoken:login:token:abc";
    private static final String NAMESPACE = "supply-chain:satoken:";

    @Mock
    private RedissonClient redissonClient;
    @Mock
    private RBucket<String> bucket;
    @InjectMocks
    private SaTokenRedisDao dao;

    @Test
    void setIgnoresNonPositiveTimeout() {
        dao.set(KEY, "v", 0);
        dao.set(KEY, "v", SaTokenDao.NOT_VALUE_EXPIRE);

        verifyNoInteractions(redissonClient);
    }

    @Test
    void setKeepsValueForeverWhenTimeoutIsNeverExpire() {
        when(redissonClient.<String>getBucket(NAMESPACE + KEY, StringCodec.INSTANCE)).thenReturn(bucket);

        dao.set(KEY, "v", SaTokenDao.NEVER_EXPIRE);

        verify(bucket).set("v");
        verify(bucket, never()).set(anyString(), any(Duration.class));
    }

    @Test
    void setAppliesExpireForPositiveTimeout() {
        when(redissonClient.<String>getBucket(NAMESPACE + KEY, StringCodec.INSTANCE)).thenReturn(bucket);

        dao.set(KEY, "v", 60);

        verify(bucket).set("v", Duration.ofSeconds(60));
    }

    @Test
    void updateKeepsExistingTtl() {
        when(redissonClient.<String>getBucket(NAMESPACE + KEY, StringCodec.INSTANCE)).thenReturn(bucket);

        dao.update(KEY, "v2");

        verify(bucket).setAndKeepTTL("v2");
    }

    @Test
    void getTimeoutPassesThroughRedisMarkersAndRoundsSeconds() {
        when(redissonClient.<String>getBucket(NAMESPACE + KEY, StringCodec.INSTANCE)).thenReturn(bucket);

        when(bucket.remainTimeToLive()).thenReturn(SaTokenDao.NOT_VALUE_EXPIRE);
        assertEquals(SaTokenDao.NOT_VALUE_EXPIRE, dao.getTimeout(KEY));

        when(bucket.remainTimeToLive()).thenReturn(SaTokenDao.NEVER_EXPIRE);
        assertEquals(SaTokenDao.NEVER_EXPIRE, dao.getTimeout(KEY));

        when(bucket.remainTimeToLive()).thenReturn(59_600L);
        assertEquals(60, dao.getTimeout(KEY));
    }

    @Test
    void updateTimeoutToNeverExpireRewritesValueWithoutTtl() {
        when(redissonClient.<String>getBucket(NAMESPACE + KEY, StringCodec.INSTANCE)).thenReturn(bucket);
        when(bucket.remainTimeToLive()).thenReturn(60_000L);
        when(bucket.get()).thenReturn("v");

        dao.updateTimeout(KEY, SaTokenDao.NEVER_EXPIRE);

        verify(bucket).set("v");
    }

    @Test
    void updateTimeoutToNeverExpireDoesNothingWhenAlreadyPersistent() {
        when(redissonClient.<String>getBucket(NAMESPACE + KEY, StringCodec.INSTANCE)).thenReturn(bucket);
        when(bucket.remainTimeToLive()).thenReturn(SaTokenDao.NEVER_EXPIRE);

        dao.updateTimeout(KEY, SaTokenDao.NEVER_EXPIRE);

        verify(bucket, never()).set(anyString());
        verify(bucket, never()).set(anyString(), any(Duration.class));
    }

    @Test
    void updateTimeoutAppliesExpireOrDeletes() {
        when(redissonClient.<String>getBucket(NAMESPACE + KEY, StringCodec.INSTANCE)).thenReturn(bucket);

        dao.updateTimeout(KEY, 120);
        verify(bucket).expire(Duration.ofSeconds(120));

        dao.updateTimeout(KEY, SaTokenDao.NOT_VALUE_EXPIRE);
        verify(bucket).delete();
    }

    @Test
    void searchDataUsesPatternScanAndPaging() {
        RKeys keys = org.mockito.Mockito.mock(RKeys.class);
        when(redissonClient.getKeys()).thenReturn(keys);
        when(keys.getKeysByPattern(NAMESPACE + "satoken:**", 1000))
                .thenReturn(List.of(NAMESPACE + "satoken:b", NAMESPACE + "satoken:a"));

        List<String> result = dao.searchData("satoken:", "", 0, 10, true);

        assertEquals(List.of("satoken:b", "satoken:a"), result);
    }
}