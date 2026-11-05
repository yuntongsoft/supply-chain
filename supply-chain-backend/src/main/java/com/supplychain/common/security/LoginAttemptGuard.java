package com.supplychain.common.security;

import com.supplychain.common.exception.BusinessException;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 登录失败次数限制：同一账号在窗口期内连续失败达到阈值后临时锁定。
 *
 * @author supply-chain
 * @since 2026-11-05
 */
@Component
public class LoginAttemptGuard {

    private static final int MAX_FAILURES = 5;
    private static final Duration FAILURE_WINDOW = Duration.ofMinutes(10);
    private static final Duration LOCK_DURATION = Duration.ofMinutes(10);
    private static final int MAX_TRACKED_ACCOUNTS = 10_000;

    private final Map<String, Attempt> attempts = new ConcurrentHashMap<>();

    public void checkAllowed(String scene, String account) {
        Attempt attempt = attempts.get(key(scene, account));
        if (attempt == null || attempt.lockedUntil() == null) {
            return;
        }
        Instant now = Instant.now();
        if (attempt.lockedUntil().isAfter(now)) {
            long remainingMinutes = Math.max(1, Duration.between(now, attempt.lockedUntil()).toMinutes() + 1);
            throw new BusinessException("LOGIN_LOCKED",
                    "登录失败次数过多，请 " + remainingMinutes + " 分钟后再试");
        }
    }

    public void recordFailure(String scene, String account) {
        Instant now = Instant.now();
        purgeExpired(now);
        String key = key(scene, account);
        if (attempts.size() >= MAX_TRACKED_ACCOUNTS && !attempts.containsKey(key)) {
            return;
        }
        attempts.compute(key, (k, current) -> {
            if (current == null || current.expired(now)) {
                return new Attempt(now, 1, null);
            }
            int failures = current.failures() + 1;
            return new Attempt(current.firstFailureAt(), failures,
                    failures >= MAX_FAILURES ? now.plus(LOCK_DURATION) : null);
        });
    }

    public void clear(String scene, String account) {
        attempts.remove(key(scene, account));
    }

    private void purgeExpired(Instant now) {
        if (attempts.size() < MAX_TRACKED_ACCOUNTS) {
            return;
        }
        attempts.entrySet().removeIf(entry -> entry.getValue().expired(now));
    }

    private String key(String scene, String account) {
        return scene + ":" + (account == null ? "" : account.trim().toLowerCase());
    }

    private record Attempt(Instant firstFailureAt, int failures, Instant lockedUntil) {

        boolean expired(Instant now) {
            Instant end = lockedUntil != null ? lockedUntil : firstFailureAt.plus(FAILURE_WINDOW);
            return end.isBefore(now);
        }
    }
}
