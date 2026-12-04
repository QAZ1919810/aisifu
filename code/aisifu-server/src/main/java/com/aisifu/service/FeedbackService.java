package com.aisifu.service;

import com.aisifu.common.BizException;
import com.aisifu.entity.Bank;
import com.aisifu.entity.PracticeSession;
import com.aisifu.entity.Question;
import com.aisifu.entity.QuestionReport;
import com.aisifu.entity.User;
import com.aisifu.mapper.BankMapper;
import com.aisifu.mapper.QuestionMapper;
import com.aisifu.mapper.QuestionReportMapper;
import com.aisifu.mapper.SessionMapper;
import com.aisifu.mapper.UserMapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 题目报错反馈。
 * 用户提交 → 管理员处理（采纳/不采纳/已修正）→ 采纳时可把题目直接下架。
 * AI 生成题的质量闸门就落在这里：人工确认有问题，题就不会再被抽到。
 */
@Service
public class FeedbackService {

    /** 问题类型白名单：新增类型必须同步前端 constants.js */
    public static final Map<String, String> CATEGORIES = Map.of(
            "WRONG_ANSWER", "答案有误",
            "STEM_ERROR", "题干或选项有误",
            "WRONG_KP", "知识点标错",
            "ANALYSIS_BAD", "解析不清或有误",
            "DUPLICATE", "重复题目",
            "OTHER", "其他问题"
    );

    private static final Set<String> STATUSES = Set.of("OPEN", "ACCEPTED", "REJECTED", "FIXED");

    @Autowired
    private QuestionReportMapper reportMapper;
    @Autowired
    private QuestionMapper questionMapper;
    @Autowired
    private BankMapper bankMapper;
    @Autowired
    private UserMapper userMapper;
    @Autowired
    private SessionMapper sessionMapper;
    @Autowired
    private AdminService adminService;

    // ---------------------------------------------------------------
    // 用户侧
    // ---------------------------------------------------------------
    @Transactional
    public Map<String, Object> report(Long userId, String mode, Map<String, Object> body) {
        Long questionId = asLong(body.get("questionId"));
        if (questionId == null) {
            throw new BizException("缺少题目编号");
        }
        Question q = questionMapper.selectById(questionId);
        if (q == null) {
            throw new BizException(404, "题目不存在");
        }
        String category = str(body.get("category"), "OTHER");
        if (!CATEGORIES.containsKey(category)) {
            category = "OTHER";
        }
        String detail = str(body.get("detail"), "").trim();
        if (detail.length() > 1000) {
            detail = detail.substring(0, 1000);
        }
        if ("OTHER".equals(category) && detail.isEmpty()) {
            throw new BizException("选「其他问题」时请补一句说明，方便我们定位");
        }

        Long sessionId = asLong(body.get("sessionId"));
        if (sessionId != null) {
            PracticeSession s = sessionMapper.selectById(sessionId);
            // 只记录确实是自己的场次，防止把别人的练习编号写进来
            if (s == null || !Objects.equals(s.getUserId(), userId)) {
                sessionId = null;
            }
        }

        // 同一用户对同一题只保留一条未处理记录，重复提交视为补充说明
        QuestionReport exist = reportMapper.selectOne(Wrappers.<QuestionReport>lambdaQuery()
                .eq(QuestionReport::getUserId, userId)
                .eq(QuestionReport::getQuestionId, questionId)
                .eq(QuestionReport::getStatus, "OPEN")
                .orderByDesc(QuestionReport::getId)
                .last("LIMIT 1"));
        boolean duplicate = exist != null;
        QuestionReport r = duplicate ? exist : new QuestionReport();
        r.setUserId(userId);
        r.setBankId(q.getBankId());
        r.setQuestionId(questionId);
        r.setSessionId(sessionId);
        r.setMode(mode);
        r.setCategory(category);
        r.setDetail(detail);
        r.setStatus("OPEN");
        if (duplicate) {
            r.setAdminNote("");
            r.setHandledBy(null);
            r.setHandledAt(null);
            reportMapper.updateById(r);
        } else {
            r.setAdminNote("");
            r.setCreatedAt(LocalDateTime.now());
            reportMapper.insert(r);
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", r.getId());
        data.put("duplicate", duplicate);
        data.put("status", r.getStatus());
        return data;
    }

    public List<Map<String, Object>> mine(Long userId) {
        List<QuestionReport> list = reportMapper.selectList(Wrappers.<QuestionReport>lambdaQuery()
                .eq(QuestionReport::getUserId, userId)
                .orderByDesc(QuestionReport::getId)
                .last("LIMIT 100"));
        return enrich(list, false);
    }

    // ---------------------------------------------------------------
    // 管理员侧
    // ---------------------------------------------------------------
    public Map<String, Object> adminList(Long adminId, String status, int page, int size) {
        adminService.requireAdmin(adminId);
        int p = Math.max(1, page);
        int s = Math.min(100, Math.max(5, size));
        var q = Wrappers.<QuestionReport>lambdaQuery();
        if (status != null && !status.isBlank() && !"ALL".equals(status)) {
            q.eq(QuestionReport::getStatus, status);
        }
        Long total = reportMapper.selectCount(q);
        // 未处理的排最前，同状态按时间倒序
        List<QuestionReport> list = reportMapper.selectList(q
                .last("ORDER BY (status = 'OPEN') DESC, id DESC LIMIT " + ((p - 1) * s) + "," + s));

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("total", total == null ? 0 : total);
        data.put("page", p);
        data.put("size", s);
        data.put("rows", enrich(list, true));
        return data;
    }

    @Transactional
    public void handle(Long adminId, Long reportId, Map<String, Object> body) {
        adminService.requireAdmin(adminId);
        QuestionReport r = reportMapper.selectById(reportId);
        if (r == null) {
            throw new BizException(404, "反馈不存在");
        }
        String status = str(body.get("status"), "FIXED");
        if (!STATUSES.contains(status)) {
            throw new BizException("未知的处理状态");
        }
        String note = str(body.get("note"), "").trim();
        if (note.length() > 500) {
            note = note.substring(0, 500);
        }
        boolean offline = Boolean.parseBoolean(String.valueOf(body.get("offline")));

        r.setStatus(status);
        r.setAdminNote(note);
        r.setHandledBy(adminId);
        r.setHandledAt(LocalDateTime.now());
        reportMapper.updateById(r);

        // 采纳/已修正时才允许顺手下架，避免误操作把好题藏起来
        if (offline && ("ACCEPTED".equals(status) || "FIXED".equals(status))) {
            Question q = questionMapper.selectById(r.getQuestionId());
            if (q != null) {
                Question patch = new Question();
                patch.setId(q.getId());
                patch.setStatus("OFFLINE");
                questionMapper.updateById(patch);
            }
        }
    }

    // ---------------------------------------------------------------
    // 组装展示字段
    // ---------------------------------------------------------------
    private List<Map<String, Object>> enrich(List<QuestionReport> list, boolean withReporter) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (list.isEmpty()) {
            return out;
        }
        List<Long> qids = list.stream().map(QuestionReport::getQuestionId).distinct().toList();
        List<Long> bids = list.stream().map(QuestionReport::getBankId).distinct().toList();
        List<Long> uids = list.stream().map(QuestionReport::getUserId).distinct().toList();

        Map<Long, Question> qmap = questionMapper.selectBatchIds(qids).stream()
                .collect(Collectors.toMap(Question::getId, x -> x, (a, b) -> a));
        Map<Long, Bank> bmap = bankMapper.selectBatchIds(bids).stream()
                .collect(Collectors.toMap(Bank::getId, x -> x, (a, b) -> a));
        Map<Long, User> umap = withReporter
                ? userMapper.selectBatchIds(uids).stream()
                    .collect(Collectors.toMap(User::getId, x -> x, (a, b) -> a))
                : Map.of();

        for (QuestionReport r : list) {
            Question q = qmap.get(r.getQuestionId());
            Bank b = bmap.get(r.getBankId());
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", r.getId());
            m.put("questionId", r.getQuestionId());
            m.put("bankId", r.getBankId());
            m.put("bankName", b == null ? "已删除题库" : b.getName());
            m.put("questionStem", q == null ? "（题目已删除）" : q.getStem());
            m.put("questionType", q == null ? null : q.getType());
            m.put("questionStatus", q == null ? null : q.getStatus());
            m.put("questionOrigin", q == null ? null : q.getOrigin());
            m.put("category", r.getCategory());
            m.put("categoryName", CATEGORIES.getOrDefault(r.getCategory(), "其他问题"));
            m.put("detail", r.getDetail());
            m.put("status", r.getStatus());
            m.put("adminNote", r.getAdminNote());
            m.put("sessionId", r.getSessionId());
            m.put("createdAt", r.getCreatedAt());
            m.put("handledAt", r.getHandledAt());
            if (withReporter) {
                User u = umap.get(r.getUserId());
                m.put("reporter", u == null ? "用户" + r.getUserId()
                        : (u.getNickname() == null || u.getNickname().isBlank()
                            ? u.getUsername() : u.getNickname()));
                m.put("userId", r.getUserId());
            }
            out.add(m);
        }
        return out;
    }

    private static Long asLong(Object o) {
        if (o == null || String.valueOf(o).isBlank()) {
            return null;
        }
        return Long.parseLong(String.valueOf(o));
    }

    private static String str(Object o, String def) {
        return o == null ? def : String.valueOf(o);
    }
}
