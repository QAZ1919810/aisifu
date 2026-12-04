package com.aisifu.init;

import com.aisifu.entity.User;
import com.aisifu.mapper.UserMapper;
import com.aisifu.security.PasswordUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.ApplicationArguments;
import org.springframework.stereotype.Component;

/** 首次启动时创建管理员与演示账号（密码经 PBKDF2 哈希，不能写死在 SQL 里） */
@Slf4j
@Component
public class DataInitializer implements ApplicationRunner {

    @Autowired
    private UserMapper userMapper;

    @Value("${app.init.admin-username}")
    private String adminUsername;
    @Value("${app.init.admin-password}")
    private String adminPassword;
    @Value("${app.init.demo-username}")
    private String demoUsername;
    @Value("${app.init.demo-password}")
    private String demoPassword;

    @Override
    public void run(ApplicationArguments args) {
        ensure(adminUsername, adminPassword, "平台管理员", "SUPER_ADMIN");
        ensure(demoUsername, demoPassword, "演示同学", "STUDENT");
    }

    private void ensure(String username, String password, String nickname, String role) {
        Long count = userMapper.selectCount(Wrappers.<User>lambdaQuery().eq(User::getUsername, username));
        if (count != null && count > 0) {
            return;
        }
        User u = new User();
        u.setUsername(username);
        u.setPasswordHash(PasswordUtil.hash(password));
        u.setNickname(nickname);
        u.setRole(role);
        u.setCurrentMode("DEFAULT");
        u.setStatus(1);
        u.setDeleted(0);
        userMapper.insert(u);
        log.info("已创建初始账号：{} / {}", username, password);
    }
}
