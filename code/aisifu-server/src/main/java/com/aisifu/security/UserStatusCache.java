package com.aisifu.security;

import com.aisifu.common.BizException;
import com.aisifu.entity.User;
import com.aisifu.mapper.UserMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 账号可用性缓存。
 *
 * JWT 是无状态的，签发后无法修改；如果每次请求都查库，"禁用账号"才有效，
 * 但每个接口都多一次查询。折中：缓存 30 秒 + 管理员操作时主动失效。
 */
@Component
public class UserStatusCache {

    private static final long TTL_MS = 30_000L;
    private final Map<Long, long[]> cache = new ConcurrentHashMap<>();

    @Autowired
    private UserMapper userMapper;

    /** 校验账号仍可用；不可用直接抛 401 */
    public void require(Long userId) {
        long now = System.currentTimeMillis();
        long[] hit = cache.get(userId);
        if (hit != null && now - hit[0] < TTL_MS) {
            if (hit[1] == 0) {
                throw new BizException(401, "账号已被禁用，请联系管理员");
            }
            return;
        }
        User user = userMapper.selectById(userId);
        if (user == null) {
            cache.put(userId, new long[]{now, 0});
            throw new BizException(401, "账号不存在或已注销");
        }
        if (user.getDeleted() != null && user.getDeleted() == 1) {
            cache.put(userId, new long[]{now, 0});
            throw new BizException(401, "账号不存在或已注销");
        }
        boolean enabled = user.getStatus() == null || user.getStatus() != 0;
        cache.put(userId, new long[]{now, enabled ? 1 : 0});
        if (!enabled) {
            throw new BizException(401, "账号已被禁用，请联系管理员");
        }
    }

    /** 状态变更后立刻失效，避免"禁用后还能用 30 秒" */
    public void evict(Long userId) {
        cache.remove(userId);
    }
}
