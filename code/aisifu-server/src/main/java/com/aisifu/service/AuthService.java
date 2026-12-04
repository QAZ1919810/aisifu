package com.aisifu.service;

import com.aisifu.common.BizException;
import com.aisifu.entity.User;
import com.aisifu.mapper.UserMapper;
import com.aisifu.security.JwtUtil;
import com.aisifu.security.PasswordUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

@Service
public class AuthService {

    @Autowired
    private UserMapper userMapper;

    @Value("${app.jwt.secret}")
    private String secret;

    @Value("${app.jwt.expire-seconds}")
    private long expireSeconds;

    @org.springframework.beans.factory.annotation.Value("${app.register.invite-code:}")
    private String inviteCode;

    public Map<String, Object> register(String username, String password, String nickname, String invite) {
        String expected = inviteCode == null ? "" : inviteCode.trim();
        if (expected.isEmpty()) {
            throw new BizException(4030, "注册暂未开放，请联系管理员");
        }
        if (!expected.equals(invite == null ? "" : invite.trim())) {
            throw new BizException(4031, "邀请码不正确");
        }
        if (username == null || username.trim().length() < 3) {
            throw new BizException("用户名至少 3 个字符");
        }
        if (password == null || password.length() < 6) {
            throw new BizException("密码至少 6 位");
        }
        Long exists = userMapper.selectCount(Wrappers.<User>lambdaQuery().eq(User::getUsername, username));
        if (exists != null && exists > 0) {
            throw new BizException("用户名已被占用");
        }
        User user = new User();
        user.setUsername(username.trim());
        user.setPasswordHash(PasswordUtil.hash(password));
        user.setNickname(nickname == null || nickname.isBlank() ? username.trim() : nickname.trim());
        user.setRole("STUDENT");
        user.setCurrentMode("DEFAULT");
        user.setStatus(1);
        user.setDeleted(0);
        userMapper.insert(user);
        return tokenOf(user);
    }

    public Map<String, Object> login(String username, String password) {
        User user = userMapper.selectOne(Wrappers.<User>lambdaQuery()
                .eq(User::getUsername, username == null ? "" : username.trim()));
        if (user == null || !PasswordUtil.matches(password, user.getPasswordHash())) {
            throw new BizException("用户名或密码不正确");
        }
        if (user.getStatus() != null && user.getStatus() == 0) {
            throw new BizException("账号已被禁用，请联系管理员");
        }
        User patch = new User();
        patch.setId(user.getId());
        patch.setLastLoginAt(LocalDateTime.now());
        userMapper.updateById(patch);
        return tokenOf(user);
    }

    public Map<String, Object> tokenOf(User user) {
        Map<String, Object> data = new HashMap<>();
        data.put("token", JwtUtil.create(user.getId(), secret, expireSeconds));
        data.put("user", profile(user));
        return data;
    }

    public Map<String, Object> profile(User user) {
        Map<String, Object> m = new HashMap<>();
        m.put("id", user.getId());
        m.put("username", user.getUsername());
        m.put("nickname", user.getNickname());
        m.put("role", user.getRole());
        m.put("mode", user.getCurrentMode());
        return m;
    }

    public User requireUser(Long id) {
        User user = userMapper.selectById(id);
        if (user == null) {
            throw new BizException(401, "用户不存在或已注销");
        }
        return user;
    }
}
