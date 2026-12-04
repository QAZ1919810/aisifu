package com.aisifu.service;

import com.aisifu.common.BizException;
import com.aisifu.entity.AiGrade;
import com.aisifu.entity.Answer;
import com.aisifu.entity.Bank;
import com.aisifu.entity.GradeAppeal;
import com.aisifu.entity.PracticeSession;
import com.aisifu.entity.Question;
import com.aisifu.entity.SessionQuestion;
import com.aisifu.entity.User;
import com.aisifu.mapper.AiGradeMapper;
import com.aisifu.mapper.AnswerMapper;
import com.aisifu.mapper.BankMapper;
import com.aisifu.mapper.GradeAppealMapper;
import com.aisifu.mapper.QuestionMapper;
import com.aisifu.mapper.SessionMapper;
import com.aisifu.mapper.SessionQuestionMapper;
import com.aisifu.mapper.UserMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 主观题评分申诉：用户对自评/AI 评分有异议 → 管理员复核 → 可维持、改分或驳回。
 * 改分回写 ls_answer（score_source=ADMIN），再由 PracticeService 统一重算成绩、错题与掌握度。
 */
@Service
public class AppealService {

    private static final ObjectMapper M = new ObjectMapper();
    private static final Set<String> ACTIONS = Set.of("UPHELD", "ADJUSTED", "REJECTED");

    @Autowired
    private GradeAppealMapper appealMapper;
    @Autowired
    private SessionMapper sessionMapper;
    @Autowired
    private SessionQuestionMapper sqMapper;
    @Autowired
    private AnswerMapper answerMapper;
    @Autowired
    private QuestionMapper questionMapper;
    @Autowired
    private BankMapper bankMapper;
    @Autowired
    private UserMapper userMapper;
    @Autowired
    private AiGradeMapper gradeMapper;
    @Autowired
    private PracticeService practiceService;
    @Autowired
    private AdminService adminService;

    // ---------------------------------------------------------------
    // 用户侧
    // ---------------------------------------------------------------
    @Transactional
    public Map<String, Object> appeal(Long userId, String mode, Map<String, Object> body) {
        Long sessionId = asLong(body.get("sessionId"));
        Long questionId = asLong(body.get("questionId"));
        String reason = str(body.get("reason"), "").trim();
        if (sessionId == null || questionId == null) {
            throw new BizException("缺少练习或题目编号");
        }
        if (reason.length() < 5) {
            throw new BizException("请简单说明你认为哪里判错了（至少 5 个字）");
        }
        if (reason.length() > 500) {
            reason = reason.substring(0, 500);
        }

        PracticeSession s = sessionMapper.selectById(sessionId);
        if (s == null || !Objects.equals(s.getUserId(), userId)) {
            throw new BizException(404, "练习记录不存在");
        }
        Question q = questionMapper.selectById(questionId);
        if (q == null || !"ESSAY".equals(q.getType())) {
            throw new BizException("只有主观题支持评分申诉");
        }
        Answer a = answerMapper.selectOne(Wrappers.<Answer>lambdaQuery()
                .eq(Answer::getSessionId, sessionId)
                .eq(Answer::getQuestionId, questionId));
        if (a == null) {
            throw new BizException("这道题还没有作答记录");
        }
        if (a.getScoreSource() == null) {
            throw new BizException("本题还没评分，先自评或让 AI 评分后再申诉");
        }

        BigDecimal max = q.getScore() == null ? BigDecimal.TEN : q.getScore();
        SessionQuestion sq = sqMapper.selectOne(Wrappers.<SessionQuestion>lambdaQuery()
                .eq(SessionQuestion::getSessionId, sessionId)
                .eq(SessionQuestion::getQuestionId, questionId));
        if (sq != null && sq.getScore() != null) {
            max = sq.getScore();
        }

        // 同一作答只保留一条待处理申诉，重复提交视为补充说明
        GradeAppeal exist = appealMapper.selectOne(Wrappers.<GradeAppeal>lambdaQuery()
                .eq(GradeAppeal::getAnswerId, a.getId())
                .eq(GradeAppeal::getStatus, "OPEN")
                .orderByDesc(GradeAppeal::getId)
                .last("LIMIT 1"));
        boolean duplicate = exist != null;
        GradeAppeal ap = duplicate ? exist : new GradeAppeal();
        ap.setUserId(userId);
        ap.setMode(mode);
        ap.setSessionId(sessionId);
        ap.setQuestionId(questionId);
        ap.setAnswerId(a.getId());
        ap.setScoreBefore(a.getScore() == null ? BigDecimal.ZERO : a.getScore());
        ap.setScoreMax(max);
        ap.setReason(reason);
        ap.setStatus("OPEN");
        if (duplicate) {
            ap.setAdminNote("");
            ap.setScoreAfter(null);
            ap.setHandledBy(null);
            ap.setHandledAt(null);
            appealMapper.updateById(ap);
        } else {
            ap.setAdminNote("");
            ap.setCreatedAt(LocalDateTime.now());
            appealMapper.insert(ap);
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", ap.getId());
        data.put("duplicate", duplicate);
        data.put("status", ap.getStatus());
        return data;
    }

    public List<Map<String, Object>> mine(Long userId) {
        List<GradeAppeal> list = appealMapper.selectList(Wrappers.<GradeAppeal>lambdaQuery()
                .eq(GradeAppeal::getUserId, userId)
                .orderByDesc(GradeAppeal::getId)
                .last("LIMIT 100"));
        return enrich(list, false);
    }

    // ---------------------------------------------------------------
    // 管理员侧
    // ---------------------------------------------------------------
    public Map<String, Object> adminList(Long adminId, String status, int page, int size) {
        adminService.requireAdmin(adminId);
        int p = Math.max(1, page);
        int s = Math.min(50, Math.max(5, size));

        Long total = appealMapper.selectCount(adminQuery(status));
        List<GradeAppeal> list = appealMapper.selectList(adminQuery(status)
                .last("ORDER BY (status = 'OPEN') DESC, id DESC LIMIT " + ((p - 1) * s) + "," + s));

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("total", total == null ? 0 : total);
        data.put("page", p);
        data.put("size", s);
        data.put("rows", enrich(list, true));
        return data;
    }

    private LambdaQueryWrapper<GradeAppeal> adminQuery(String status) {
        LambdaQueryWrapper<GradeAppeal> q = Wrappers.<GradeAppeal>lambdaQuery();
        if (status != null && !status.isBlank() && !"ALL".equals(status)) {
            q.eq(GradeAppeal::getStatus, status);
        }
        return q;
    }

    @Transactional
    public void handle(Long adminId, Long appealId, Map<String, Object> body) {
        adminService.requireAdmin(adminId);
        GradeAppeal ap = appealMapper.selectById(appealId);
        if (ap == null) {
            throw new BizException(404, "申诉不存在");
        }
        if (!"OPEN".equals(ap.getStatus())) {
            throw new BizException("该申诉已经处理过了");
        }
        String action = str(body.get("action"), "UPHELD");
        if (!ACTIONS.contains(action)) {
            throw new BizException("未知的处理方式");
        }
        String note = str(body.get("note"), "").trim();
        if (note.length() > 500) {
            note = note.substring(0, 500);
        }

        if ("ADJUSTED".equals(action)) {
            BigDecimal score = toDecimal(body.get("score"));
            BigDecimal max = ap.getScoreMax() == null ? BigDecimal.ZERO : ap.getScoreMax();
            if (score == null) {
                throw new BizException("改分需要填写复核分数");
            }
            if (score.compareTo(BigDecimal.ZERO) < 0 || score.compareTo(max) > 0) {
                throw new BizException("复核分数必须在 0 到 " + max.stripTrailingZeros().toPlainString() + " 之间");
            }
            Answer a = answerMapper.selectById(ap.getAnswerId());
            PracticeSession s = sessionMapper.selectById(ap.getSessionId());
            Question q = questionMapper.selectById(ap.getQuestionId());
            if (a == null || s == null || q == null) {
                throw new BizException("关联的作答或题目已不存在，无法改分");
            }
            boolean wasCorrect = Boolean.TRUE.equals(a.getIsCorrect());
            a.setScore(score);
            a.setScoreSource("ADMIN");
            a.setIsCorrect(score.multiply(BigDecimal.valueOf(100))
                    .compareTo(max.multiply(BigDecimal.valueOf(60))) >= 0);
            answerMapper.updateById(a);

            practiceService.applyAdminRegrade(ap.getUserId(), s, q, a, wasCorrect);
            ap.setScoreAfter(score);
        } else {
            ap.setScoreAfter(ap.getScoreBefore());
        }

        ap.setStatus(action);
        ap.setAdminNote(note);
        ap.setHandledBy(adminId);
        ap.setHandledAt(LocalDateTime.now());
        appealMapper.updateById(ap);
    }

    // ---------------------------------------------------------------
    // 展示字段
    // ---------------------------------------------------------------
    private List<Map<String, Object>> enrich(List<GradeAppeal> list, boolean withAdminInfo) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (list.isEmpty()) {
            return out;
        }
        Set<Long> sessionIds = list.stream().map(GradeAppeal::getSessionId).collect(Collectors.toSet());
        Set<Long> questionIds = list.stream().map(GradeAppeal::getQuestionId).collect(Collectors.toSet());
        Set<Long> answerIds = list.stream().map(GradeAppeal::getAnswerId).collect(Collectors.toSet());
        Set<Long> userIds = list.stream().map(GradeAppeal::getUserId).collect(Collectors.toSet());

        Map<Long, PracticeSession> sessions = sessionIds.isEmpty() ? Map.of()
                : sessionMapper.selectBatchIds(sessionIds).stream()
                    .collect(Collectors.toMap(PracticeSession::getId, x -> x, (a, b) -> a));
        Map<Long, Question> questions = questionMapper.selectBatchIds(questionIds).stream()
                .collect(Collectors.toMap(Question::getId, x -> x, (a, b) -> a));
        Map<Long, Answer> answers = answerMapper.selectBatchIds(answerIds).stream()
                .collect(Collectors.toMap(Answer::getId, x -> x, (a, b) -> a));
        Map<Long, User> users = withAdminInfo ? userMapper.selectBatchIds(userIds).stream()
                .collect(Collectors.toMap(User::getId, x -> x, (a, b) -> a)) : Map.of();

        Set<Long> bankIds = sessions.values().stream().map(PracticeSession::getBankId).collect(Collectors.toSet());
        Map<Long, Bank> banks = bankIds.isEmpty() ? Map.of()
                : bankMapper.selectBatchIds(bankIds).stream()
                    .collect(Collectors.toMap(Bank::getId, x -> x, (a, b) -> a));

        // 每条作答取最新一条 AI 评分（如果有）
        Map<Long, AiGrade> grades = new HashMap<>();
        List<AiGrade> gs = gradeMapper.selectList(Wrappers.<AiGrade>lambdaQuery()
                .in(AiGrade::getAnswerId, answerIds)
                .orderByAsc(AiGrade::getId));
        for (AiGrade g : gs) {
            grades.put(g.getAnswerId(), g);
        }

        for (GradeAppeal ap : list) {
            Question q = questions.get(ap.getQuestionId());
            PracticeSession s = sessions.get(ap.getSessionId());
            Answer a = answers.get(ap.getAnswerId());
            Bank b = s == null ? null : banks.get(s.getBankId());
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", ap.getId());
            m.put("sessionId", ap.getSessionId());
            m.put("questionId", ap.getQuestionId());
            m.put("bankName", b == null ? "已删除题库" : b.getName());
            m.put("questionStem", q == null ? "（题目已删除）" : q.getStem());
            m.put("scoreBefore", ap.getScoreBefore());
            m.put("scoreMax", ap.getScoreMax());
            m.put("scoreAfter", ap.getScoreAfter());
            m.put("reason", ap.getReason());
            m.put("status", ap.getStatus());
            m.put("adminNote", ap.getAdminNote());
            m.put("createdAt", ap.getCreatedAt());
            m.put("handledAt", ap.getHandledAt());
            if (a != null) {
                m.put("myAnswer", essayText(a.getAnswerJson()));
                m.put("scoreSource", a.getScoreSource());
            }
            if (q != null) {
                m.put("referenceAnswer", referenceOf(q));
                m.put("scorePoints", scorePointsOf(q));
            }
            AiGrade g = grades.get(ap.getAnswerId());
            if (g != null) {
                Map<String, Object> gm = new LinkedHashMap<>();
                gm.put("score", g.getScore());
                gm.put("scoreMin", g.getScoreMin());
                gm.put("scoreMax", g.getScoreMax());
                gm.put("level", g.getLevel());
                gm.put("comment", g.getComment());
                gm.put("confidence", g.getConfidence());
                gm.put("hitPoints", parseArray(g.getHitPoints()));
                gm.put("missPoints", parseArray(g.getMissPoints()));
                m.put("aiGrade", gm);
            }
            if (withAdminInfo) {
                User u = users.get(ap.getUserId());
                m.put("userId", ap.getUserId());
                m.put("reporter", u == null ? "用户" + ap.getUserId()
                        : (u.getNickname() == null || u.getNickname().isBlank()
                            ? u.getUsername() : u.getNickname()));
            }
            out.add(m);
        }
        return out;
    }

    private String essayText(String answerJson) {
        if (answerJson == null) {
            return "";
        }
        try {
            return M.readTree(answerJson).path("text").asText("");
        } catch (Exception e) {
            return "";
        }
    }

    private String referenceOf(Question q) {
        if (q.getAnswerJson() == null) {
            return null;
        }
        try {
            JsonNode ans = M.readTree(q.getAnswerJson());
            return ans.path("reference").isMissingNode() ? null : ans.path("reference").asText();
        } catch (Exception e) {
            return null;
        }
    }

    private List<Map<String, Object>> scorePointsOf(Question q) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (q.getAnswerJson() == null) {
            return out;
        }
        try {
            for (JsonNode pt : M.readTree(q.getAnswerJson()).path("points")) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("text", pt.path("text").asText());
                m.put("score", pt.path("score").asDouble(0));
                out.add(m);
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    private List<String> parseArray(String json) {
        List<String> out = new ArrayList<>();
        if (json == null || json.isBlank()) {
            return out;
        }
        try {
            for (JsonNode n : M.readTree(json)) {
                out.add(n.asText());
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    private static Long asLong(Object o) {
        if (o == null || String.valueOf(o).isBlank()) {
            return null;
        }
        return Long.parseLong(String.valueOf(o));
    }

    private static BigDecimal toDecimal(Object o) {
        if (o == null || String.valueOf(o).isBlank()) {
            return null;
        }
        return new BigDecimal(String.valueOf(o));
    }

    private static String str(Object o, String def) {
        return o == null ? def : String.valueOf(o);
    }
}
