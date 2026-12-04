package com.aisifu.security;

import com.aisifu.common.BizException;

public final class UserContext {
    private static final ThreadLocal<Long> HOLDER = new ThreadLocal<>();

    private UserContext() {
    }

    public static void set(Long userId) {
        HOLDER.set(userId);
    }

    public static Long get() {
        return HOLDER.get();
    }

    public static Long require() {
        Long id = HOLDER.get();
        if (id == null) {
            throw new BizException(401, "未登录");
        }
        return id;
    }

    public static void clear() {
        HOLDER.remove();
    }
}
