package com.aisifu.security;

/**
 * 角色判断的唯一实现。
 * 目前有两种管理员（ADMIN / SUPER_ADMIN），任何地方判断"是不是管理员"都调这里，
 * 避免一处写 equals("ADMIN")、另一处写 contains("ADMIN") 造成权限不一致。
 */
public final class Roles {

    private Roles() {
    }

    public static boolean isAdmin(String role) {
        if (role == null) {
            return false;
        }
        String r = role.trim().toUpperCase();
        return r.equals("ADMIN") || r.equals("SUPER_ADMIN");
    }
}
