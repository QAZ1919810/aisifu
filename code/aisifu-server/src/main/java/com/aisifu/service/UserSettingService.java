package com.aisifu.service;

import com.aisifu.entity.UserSetting;
import com.aisifu.mapper.UserSettingMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserSettingService {

    @Autowired
    private UserSettingMapper settingMapper;

    public UserSetting get(Long userId) {
        UserSetting s = settingMapper.selectById(userId);
        if (s == null) {
            s = new UserSetting();
            s.setUserId(userId);
            s.setDefaultCount(20);
            s.setDefaultUnit("QUESTION");
            s.setAutoAnalysis(1);
            s.setTheme("light");
            s.setAiReadClassic(0);
            settingMapper.insert(s);
        }
        return s;
    }

    public boolean aiReadClassic(Long userId) {
        UserSetting s = settingMapper.selectById(userId);
        return s != null && s.getAiReadClassic() != null && s.getAiReadClassic() == 1;
    }

    @Transactional
    public boolean setAiReadClassic(Long userId, boolean allow) {
        UserSetting s = get(userId);
        s.setAiReadClassic(allow ? 1 : 0);
        settingMapper.updateById(s);
        return allow;
    }

    /**
     * 是否允许跨模式读取：只有当前处于 AI 模式且用户已授权时为 1。
     * 经典模式永远只读自己的数据。
     */
    public int crossMode(Long userId, String mode) {
        if (!"AI".equals(mode)) {
            return 0;
        }
        return aiReadClassic(userId) ? 1 : 0;
    }
}
