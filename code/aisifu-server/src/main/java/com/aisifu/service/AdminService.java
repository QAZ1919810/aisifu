package com.aisifu.service;

import com.aisifu.common.BizException;
import com.aisifu.entity.Bank;
import com.aisifu.entity.User;
import com.aisifu.mapper.AdminMapper;
import com.aisifu.mapper.BankMapper;
import com.aisifu.mapper.QuestionMapper;
import com.aisifu.mapper.UserMapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;

/**
 * 管理后台：模板题库维护、用户启停、答题记录查看。
 * 所有方法的第一行都是 requireAdmin —— 权限判断不依赖 Controller 层的"记得加注解"。
 */
@Service
public class AdminService {

    @Autowired
    private UserMapper userMapper;
    @Autowired
    private BankMapper bankMapper;
    @Autowired
    private QuestionMapper questionMapper;
    @Autowired
    private AdminMapper adminMapper;
    @Autowired
    private com.aisifu.security.UserStatusCache statusCache;

    public User requireAdmin(Long userId) {
        User u = userMapper.selectById(userId);
        if (u == null) {
            throw new BizException(401, "用户不存在");
        }
        if (!com.aisifu.security.Roles.isAdmin(u.getRole())) {
            throw new BizException(403, "需要管理员权限");
        }
        return u;
    }

    public Map<String, Object> overview(Long userId) {
        requireAdmin(userId);
        Map<String, Object> data = new LinkedHashMap<>(adminMapper.overview());
        data.put("serverTime", LocalDateTime.now());
        return data;
    }

    // ---------------------------------------------------------------
    // 用户
    // ---------------------------------------------------------------
    public Map<String, Object> users(Long userId, String keyword, int page, int size) {
        requireAdmin(userId);
        int p = Math.max(1, page);
        int s = Math.min(100, Math.max(5, size));
        var q = Wrappers.<User>lambdaQuery();
        if (keyword != null && !keyword.isBlank()) {
            String kw = keyword.trim();
            q.and(w -> w.like(User::getUsername, kw).or().like(User::getNickname, kw));
        }
        q.orderByDesc(User::getId);
        Long total = userMapper.selectCount(q);
        List<User> list = userMapper.selectList(q.last("LIMIT " + ((p - 1) * s) + "," + s));

        List<Map<String, Object>> rows = new ArrayList<>();
        for (User u : list) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", u.getId());
            m.put("username", u.getUsername());
            m.put("nickname", u.getNickname());
            m.put("role", u.getRole());
            m.put("status", u.getStatus());
            m.put("mode", u.getCurrentMode());
            m.put("lastLoginAt", u.getLastLoginAt());
            m.put("createdAt", u.getCreatedAt());
            rows.add(m);
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("total", total == null ? 0 : total);
        data.put("page", p);
        data.put("size", s);
        data.put("rows", rows);
        return data;
    }

    @Transactional
    public void setUserStatus(Long adminId, Long targetId, boolean enabled) {
        requireAdmin(adminId);
        if (Objects.equals(adminId, targetId)) {
            throw new BizException("不能禁用自己的账号");
        }
        User target = userMapper.selectById(targetId);
        if (target == null) {
            throw new BizException(404, "用户不存在");
        }
        if (com.aisifu.security.Roles.isAdmin(target.getRole()) && !enabled) {
            throw new BizException("不能禁用管理员账号");
        }
        User patch = new User();
        patch.setId(targetId);
        patch.setStatus(enabled ? 1 : 0);
        userMapper.updateById(patch);
        // 立即失效，避免"禁用后旧令牌还能用 30 秒"
        statusCache.evict(targetId);
    }

    // ---------------------------------------------------------------
    // 模板题库
    // ---------------------------------------------------------------
    public List<Map<String, Object>> templates(Long userId) {
        requireAdmin(userId);
        List<Bank> list = bankMapper.selectList(Wrappers.<Bank>lambdaQuery()
                .eq(Bank::getIsTemplate, 1).orderByAsc(Bank::getId));
        List<Map<String, Object>> out = new ArrayList<>();
        for (Bank b : list) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", b.getId());
            m.put("name", b.getName());
            m.put("subject", b.getSubject());
            m.put("description", b.getDescription());
            m.put("status", b.getStatus());
            m.put("questionCount", b.getQuestionCount());
            m.put("groupCount", b.getGroupCount());
            m.put("createdAt", b.getCreatedAt());
            out.add(m);
        }
        return out;
    }

    @Transactional
    public Long createTemplate(Long userId, String name, String subject, String description) {
        requireAdmin(userId);
        if (name == null || name.isBlank()) {
            throw new BizException("题库名称不能为空");
        }
        Bank b = new Bank();
        b.setOwnerId(0L);
        b.setName(name.trim());
        b.setSubject(subject == null ? "" : subject.trim());
        b.setDescription(description == null ? "" : description.trim());
        b.setCover("");
        b.setIsTemplate(1);
        b.setQuestionCount(0);
        b.setGroupCount(0);
        b.setStatus("PUBLISHED");
        b.setCreatedAt(LocalDateTime.now());
        b.setUpdatedAt(LocalDateTime.now());
        b.setDeleted(0);
        bankMapper.insert(b);
        return b.getId();
    }

    @Transactional
    public void updateTemplate(Long userId, Long bankId, String name, String subject,
                               String description, String status) {
        requireAdmin(userId);
        Bank bank = bankMapper.selectById(bankId);
        if (bank == null || bank.getIsTemplate() == null || bank.getIsTemplate() != 1) {
            throw new BizException(404, "模板题库不存在");
        }
        Bank patch = new Bank();
        patch.setId(bankId);
        if (name != null && !name.isBlank()) {
            patch.setName(name.trim());
        }
        patch.setSubject(subject == null ? bank.getSubject() : subject.trim());
        patch.setDescription(description == null ? bank.getDescription() : description.trim());
        if (status != null && !status.isBlank()) {
            patch.setStatus(status);
        }
        patch.setUpdatedAt(LocalDateTime.now());
        bankMapper.updateById(patch);
    }

    @Transactional
    public void deleteTemplate(Long userId, Long bankId) {
        requireAdmin(userId);
        Bank bank = bankMapper.selectById(bankId);
        if (bank == null || bank.getIsTemplate() == null || bank.getIsTemplate() != 1) {
            throw new BizException(404, "模板题库不存在");
        }
        bankMapper.deleteById(bankId);
        for (var q : questionMapper.selectList(Wrappers.<com.aisifu.entity.Question>lambdaQuery()
                .eq(com.aisifu.entity.Question::getBankId, bankId))) {
            questionMapper.deleteById(q.getId());
        }
    }

    // ---------------------------------------------------------------
    // 答题记录
    // ---------------------------------------------------------------
    public Map<String, Object> sessions(Long userId, int page, int size) {
        requireAdmin(userId);
        int p = Math.max(1, page);
        int s = Math.min(100, Math.max(5, size));
        List<Map<String, Object>> rows = adminMapper.sessions((p - 1) * s, s);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("total", adminMapper.sessionCount());
        data.put("page", p);
        data.put("size", s);
        data.put("rows", rows);
        return data;
    }
}
