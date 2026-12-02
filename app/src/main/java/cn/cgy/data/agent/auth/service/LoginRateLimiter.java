package cn.cgy.data.agent.auth.service;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;

/** A short Redis lockout for repeated failed login attempts. */
@Component
@RequiredArgsConstructor
public class LoginRateLimiter {

    private static final Duration WINDOW = Duration.ofMinutes(5);
    private static final int ACCOUNT_LIMIT = 5;
    private static final int ADDRESS_LIMIT = 20;
    private final StringRedisTemplate redis;

    public void check(HttpServletRequest request, String username) {
        if (count(accountKey(request, username)) >= ACCOUNT_LIMIT
                || count(addressKey(request)) >= ADDRESS_LIMIT) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "登录尝试过于频繁，请稍后再试");
        }
    }

    public void recordFailure(HttpServletRequest request, String username) {
        increment(accountKey(request, username));
        increment(addressKey(request));
    }

    public void clearAccountFailures(HttpServletRequest request, String username) {
        redis.delete(accountKey(request, username));
    }

    private long count(String key) {
        String value = redis.opsForValue().get(key);
        return value == null ? 0 : Long.parseLong(value);
    }

    private void increment(String key) {
        redis.opsForValue().increment(key);
        redis.expire(key, WINDOW);
    }

    private String accountKey(HttpServletRequest request, String username) {
        return "dataagent:login:account:" + hash(address(request) + ':' +
                (username == null ? "" : username.trim().toLowerCase(java.util.Locale.ROOT)));
    }

    private String addressKey(HttpServletRequest request) {
        return "dataagent:login:address:" + hash(address(request));
    }

    private String address(HttpServletRequest request) {
        String remote = request.getRemoteAddr();
        if ("127.0.0.1".equals(remote) || "::1".equals(remote)) {
            String forwarded = request.getHeader("X-Real-IP");
            if (forwarded != null && !forwarded.isBlank()) {
                return forwarded;
            }
        }
        return remote;
    }

    private String hash(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
