package com.aisifu.service;

import com.aisifu.common.BizException;
import com.aisifu.entity.*;
import com.aisifu.mapper.*;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class PracticeService {

    private static final ObjectMapper M = new ObjectMapper();

    @Autowired
    private SessionMapper sessionMapper;
    @Autowired
    private SessionQuestionMapper sqMapper;
    @Autowired
    private AnswerMapper answerMapper;
    @Autowired
    private QuestionMapper questionMapper;
    @Autowired
    private QuestionGroupMapper groupMapper;
    @Autowired
    private KnowledgePointMapper kpMapper;
    @Autowired
    private WrongBookMapper wrongMapper;
    @Autowired
    private BankMapper bankMapper;
    @Autowired
    private BankLoadMapper loadMapper;
    @Autowired
    private FavoriteMapper favoriteMapper;
    @Autowired
    private BankService bankService;
    @Autowired
    private MasteryService masteryService;

    // ---------------------------------------------------------------
    // 组卷
    // ---------------------------------------------------------------
    @Transactional
    public Map<String, Object> createSession(Long userId, String mode, Map<String, Object> body) {
        Long bankId = asLong(body.get("bankId"));
        if (bankId == null) {
            throw new BizException("请选择题库");
        }
        bankService.requireOwnedBank(userId, bankId);

        String scopeType = str(body.get("scopeType"), "ALL");
        // 错题复做来自错题本，题目已经做过，不要求题库此刻仍挂在刷题区
        if (!"REVIEW".equals(scopeType)) {
            Long loaded = loadMapper.selectCount(Wrappers.<BankLoad>lambdaQuery()
                    .eq(BankLoad::getUserId, userId).eq(BankLoad::getMode, mode)
                    .eq(BankLoad::getBankId, bankId));
            if (loaded == null || loaded == 0) {
                throw new BizException("该题库还没有加载到刷题区");
            }
        }

        String targetUnit = str(body.get("targetUnit"), "QUESTION");
        String practiceType = str(body.get("practiceType"), "PRACTICE");
        int targetCount = (int) Math.max(1, Math.min(100, asInt(body.get("targetCount"), 20)));
        Integer timeLimit = body.get("timeLimitSec") == null ? null : asInt(body.get("timeLimitSec"), 0);

        List<Question> pool = buildPool(userId, mode, bankId, scopeType, body);
        if (pool.isEmpty()) {
            throw new BizException("该范围内没有可抽的题目");
        }

        // 按题组聚合：groupId 为空时用负数保证不与真实组冲突
        Map<Long, List<Question>> groups = new LinkedHashMap<>();
        for (Question q : pool) {
            long key = q.getGroupId() == null ? -q.getId() : q.getGroupId();
            groups.computeIfAbsent(key, k -> new ArrayList<>()).add(q);
        }
        List<Long> keys = new ArrayList<>(groups.keySet());
        Collections.shuffle(keys);

        List<Question> picked = new ArrayList<>();
        int pickedCount = 0;
        for (Long key : keys) {
            List<Question> g = groups.get(key);
            if ("GROUP".equals(targetUnit)) {
                if (pickedCount >= targetCount) {
                    break;
                }
                picked.addAll(g);
                pickedCount++;
            } else {
                if (pickedCount >= targetCount) {
                    break;
                }
                picked.addAll(g);
                pickedCount += g.size();
            }
        }

        PracticeSession s = new PracticeSession();
        s.setUserId(userId);
        s.setMode(mode);
        s.setBankId(bankId);
        s.setPracticeType(practiceType);
        s.setScopeType(scopeType);
        s.setScopeJson(writeJson(body));
        s.setTargetUnit(targetUnit);
        s.setTargetCount(targetCount);
        s.setActualCount(picked.size());
        s.setGroupCount((int) picked.stream()
                .map(q -> q.getGroupId() == null ? -q.getId() : q.getGroupId()).distinct().count());
        s.setTimeLimitSec(timeLimit != null && timeLimit > 0 ? timeLimit : null);
        s.setDurationSec(0);
        s.setPausedSec(0);
        s.setPauseCount(0);
        s.setStatus("ONGOING");
        s.setScoreTotal(BigDecimal.ZERO);
        s.setScoreGot(BigDecimal.ZERO);
        s.setCorrectCount(0);
        s.setStartedAt(LocalDateTime.now());
        s.setCreatedAt(LocalDateTime.now());
        s.setDeleted(0);
        sessionMapper.insert(s);

        int sort = 0;
        for (Question q : picked) {
            SessionQuestion sq = new SessionQuestion();
            sq.setSessionId(s.getId());
            sq.setQuestionId(q.getId());
            sq.setGroupId(q.getGroupId());
            sq.setQuestionVersion(q.getVersion() == null ? 1 : q.getVersion());
            sq.setSortNo(++sort);
            sq.setScore(q.getScore() == null ? BigDecimal.ONE : q.getScore());
            sqMapper.insert(sq);
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("sessionId", s.getId());
        data.put("targetCount", targetCount);
        data.put("actualCount", picked.size());
        data.put("groupCount", s.getGroupCount());
        data.put("targetUnit", targetUnit);
        if ("QUESTION".equals(targetUnit) && picked.size() != targetCount) {
            data.put("notice", "目标 " + targetCount + " 题，实际 " + picked.size()
                    + " 题（含 " + s.getGroupCount() + " 个题组，按整组保留）");
        }
        return data;
    }

    private List<Question> buildPool(Long userId, String mode, Long bankId, String scopeType, Map<String, Object> body) {
        List<Question> all = questionMapper.selectList(Wrappers.<Question>lambdaQuery()
                .eq(Question::getBankId, bankId).eq(Question::getStatus, "PUBLISHED")
                .orderByAsc(Question::getId));

        switch (scopeType) {
            case "KP" -> {
                List<Long> kpIds = asLongList(body.get("kpIds"));
                if (kpIds.isEmpty()) {
                    throw new BizException("请选择至少一个知识点");
                }
                Set<Long> expanded = new HashSet<>(kpIds);
                List<KnowledgePoint> kps = kpMapper.selectList(Wrappers.<KnowledgePoint>lambdaQuery()
                        .eq(KnowledgePoint::getBankId, bankId));
                boolean added = true;
                while (added) {
                    added = false;
                    for (KnowledgePoint kp : kps) {
                        if (expanded.contains(kp.getParentId()) && expanded.add(kp.getId())) {
                            added = true;
                        }
                    }
                }
                return all.stream().filter(q -> questionMapper.findKpIds(q.getId()).stream()
                        .anyMatch(expanded::contains)).collect(Collectors.toList());
            }
            case "FAVORITE" -> {
                List<Long> ids = favoriteMapper.findQuestionIds(userId, mode, bankId);
                return all.stream().filter(q -> ids.contains(q.getId())).collect(Collectors.toList());
            }
            case "WRONG" -> {
                List<Long> ids = wrongMapper.selectList(Wrappers.<WrongBook>lambdaQuery()
                                .eq(WrongBook::getUserId, userId).eq(WrongBook::getMode, mode)
                                .eq(WrongBook::getBankId, bankId))
                        .stream().map(WrongBook::getQuestionId).toList();
                return all.stream().filter(q -> ids.contains(q.getId())).collect(Collectors.toList());
            }
            case "REVIEW" -> {
                var wq = Wrappers.<WrongBook>lambdaQuery()
                        .eq(WrongBook::getUserId, userId).eq(WrongBook::getMode, mode)
                        .eq(WrongBook::getBankId, bankId)
                        .ne(WrongBook::getMastery, "MASTERED");
                // DUE=只练今天到期的；ALL=提前练（后端不让前端传时间，边界一律交给数据库）
                if (!"ALL".equals(str(body.get("reviewScope"), "DUE"))) {
                    wq.apply("(next_review_at IS NULL OR next_review_at <= NOW())");
                }
                List<Long> target = wrongMapper.selectList(wq).stream()
                        .map(WrongBook::getQuestionId).toList();
                // 单题复做：只在给定题目里取
                List<Long> only = asLongList(body.get("questionIds"));
                List<Long> ids = only.isEmpty() ? target
                        : target.stream().filter(only::contains).toList();
                return all.stream().filter(q -> ids.contains(q.getId())).collect(Collectors.toList());
            }
            default -> {
                return all;
            }
        }
    }

    /** 标记/取消"待回看"：只作用于本场这道题，交卷后不能再改 */
    public void markQuestion(Long userId, Long sessionId, Long questionId, boolean marked) {
        PracticeSession s = requireSession(userId, sessionId);
        if (!"ONGOING".equals(s.getStatus())) {
            throw new BizException("本场已交卷，不能再修改标记");
        }
        SessionQuestion sq = sqMapper.selectOne(Wrappers.<SessionQuestion>lambdaQuery()
                .eq(SessionQuestion::getSessionId, sessionId)
                .eq(SessionQuestion::getQuestionId, questionId));
        if (sq == null) {
            throw new BizException(404, "这道题不在本场练习中");
        }
        SessionQuestion patch = new SessionQuestion();
        patch.setId(sq.getId());
        patch.setMarked(marked ? 1 : 0);
        sqMapper.updateById(patch);
    }

    // ---------------------------------------------------------------
    // 作答视图
    // ---------------------------------------------------------------
    public Map<String, Object> detail(Long userId, Long sessionId) {
        PracticeSession s = requireSession(userId, sessionId);
        Bank bank = bankMapper.selectById(s.getBankId());
        List<SessionQuestion> sqs = sqMapper.selectList(Wrappers.<SessionQuestion>lambdaQuery()
                .eq(SessionQuestion::getSessionId, sessionId).orderByAsc(SessionQuestion::getSortNo));
        List<Long> qids = sqs.stream().map(SessionQuestion::getQuestionId).toList();
        Map<Long, Question> qmap = qids.isEmpty() ? Map.of()
                : questionMapper.selectBatchIds(qids).stream()
                .collect(Collectors.toMap(Question::getId, q -> q));

        Map<Long, Answer> amap = answerMapper.selectList(Wrappers.<Answer>lambdaQuery()
                        .eq(Answer::getSessionId, sessionId)).stream()
                .collect(Collectors.toMap(Answer::getQuestionId, a -> a, (a, b) -> a));

        Map<Long, QuestionGroup> gmap = new HashMap<>();
        Set<Long> gids = sqs.stream().map(SessionQuestion::getGroupId).filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (!gids.isEmpty()) {
            groupMapper.selectBatchIds(gids).forEach(g -> gmap.put(g.getId(), g));
        }

        List<Map<String, Object>> items = new ArrayList<>();
        for (SessionQuestion sq : sqs) {
            Question q = qmap.get(sq.getQuestionId());
            if (q == null) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("sortNo", sq.getSortNo());
            item.put("questionId", q.getId());
            item.put("type", q.getType());
            item.put("stem", q.getStem());
            item.put("difficulty", q.getDifficulty());
            item.put("score", sq.getScore());
            item.put("marked", sq.getMarked() != null && sq.getMarked() == 1);
            item.put("groupId", q.getGroupId());
            QuestionGroup g = q.getGroupId() == null ? null : gmap.get(q.getGroupId());
            item.put("groupTitle", g == null ? null : g.getTitle());
            item.put("material", g == null ? null : g.getMaterial());
            item.put("options", optionsOf(q));
            item.put("blankCount", blanksOf(q).size());
            Answer a = amap.get(q.getId());
            item.put("myAnswer", a == null ? null : a.getAnswerJson());
            items.add(item);
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", s.getId());
        data.put("bankId", s.getBankId());
        data.put("bankName", bank == null ? "" : bank.getName());
        data.put("status", s.getStatus());
        data.put("practiceType", s.getPracticeType());
        data.put("scopeType", s.getScopeType());
        data.put("targetCount", s.getTargetCount());
        data.put("actualCount", s.getActualCount());
        data.put("groupCount", s.getGroupCount());
        data.put("durationSec", s.getDurationSec());
        data.put("timeLimitSec", s.getTimeLimitSec());
        data.put("submittedAt", s.getSubmittedAt());
        data.put("questions", items);
        return data;
    }

    private List<Map<String, Object>> optionsOf(Question q) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (q.getOptionsJson() == null || q.getOptionsJson().isBlank()) {
            return out;
        }
        try {
            JsonNode arr = M.readTree(q.getOptionsJson());
            for (JsonNode o : arr) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("key", o.path("key").asText());
                m.put("content", o.path("content").asText());
                out.add(m);
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    // ---------------------------------------------------------------
    // 保存单题作答（客观题即时判分，练习模式可直接看解析）
    // ---------------------------------------------------------------
    @Transactional
    public Map<String, Object> saveAnswer(Long userId, Long sessionId, Map<String, Object> body) {
        PracticeSession s = requireSession(userId, sessionId);
        if (!"ONGOING".equals(s.getStatus())) {
            throw new BizException("本场已交卷，不能继续作答");
        }
        Long questionId = asLong(body.get("questionId"));
        String answerJson = writeJson(body.get("answer"));
        int timeSpent = asInt(body.get("timeSpentSec"), 0);
        int pauseSec = asInt(body.get("pauseSec"), 0);
        int wallSec = asInt(body.get("wallSec"), 0);

        Question q = questionMapper.selectById(questionId);
        if (q == null) {
            throw new BizException(404, "题目不存在");
        }
        boolean idle = timeSpent > 1800;
        Grader.Result r = Grader.grade(q, answerJson);

        Answer exist = answerMapper.selectOne(Wrappers.<Answer>lambdaQuery()
                .eq(Answer::getSessionId, sessionId).eq(Answer::getQuestionId, questionId));
        Answer a = exist == null ? new Answer() : exist;
        a.setSessionId(sessionId);
        a.setQuestionId(questionId);
        a.setUserId(userId);
        a.setMode(s.getMode());
        a.setAnswerJson(answerJson);
        if (r.graded()) {
            a.setIsCorrect(r.correct());
            a.setScore(r.score());
            a.setScoreSource("AUTO");
        } else {
            // 简答题：保留作答内容，等待自评或 AI 评分
            a.setIsCorrect(null);
            a.setScore(BigDecimal.ZERO);
            a.setScoreSource(null);
        }
        a.setTimeSpentSec(timeSpent);
        a.setPauseSec(pauseSec);
        a.setWallSec(wallSec);
        a.setIsIdle(idle);
        a.setAnsweredAt(LocalDateTime.now());
        if (exist == null) {
            a.setCreatedAt(LocalDateTime.now());
            answerMapper.insert(a);
        } else {
            answerMapper.updateById(a);
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("isCorrect", r.correct());
        data.put("score", r.score());
        data.put("graded", r.graded());
        data.put("saved", true);
        return data;
    }

    // ---------------------------------------------------------------
    // 交卷
    // ---------------------------------------------------------------
    @Transactional
    public Map<String, Object> submit(Long userId, Long sessionId) {
        PracticeSession s = requireSession(userId, sessionId);
        if (!"ONGOING".equals(s.getStatus())) {
            return summary(s);
        }
        List<SessionQuestion> sqs = sqMapper.selectList(Wrappers.<SessionQuestion>lambdaQuery()
                .eq(SessionQuestion::getSessionId, sessionId).orderByAsc(SessionQuestion::getSortNo));
        Map<Long, Question> qmap = loadQuestionMap(sqs);
        Map<Long, Answer> amap = loadAnswers(sessionId);

        // 1) 未作答的题补一条 0 分记录，保证成绩单完整；简答题记为"待评分"而不是 0 分
        for (SessionQuestion sq : sqs) {
            if (amap.containsKey(sq.getQuestionId())) {
                continue;
            }
            Question q = qmap.get(sq.getQuestionId());
            boolean essay = q != null && "ESSAY".equals(q.getType());
            Answer empty = new Answer();
            empty.setSessionId(sessionId);
            empty.setQuestionId(sq.getQuestionId());
            empty.setUserId(userId);
            empty.setMode(s.getMode());
            empty.setScore(BigDecimal.ZERO);
            empty.setIsCorrect(null);
            empty.setScoreSource(essay ? null : "AUTO");
            empty.setTimeSpentSec(0);
            empty.setPauseSec(0);
            empty.setWallSec(0);
            empty.setIsIdle(false);
            empty.setAnsweredAt(LocalDateTime.now());
            empty.setCreatedAt(LocalDateTime.now());
            answerMapper.insert(empty);
        }
        amap = loadAnswers(sessionId);

        // 2) 客观题的错题归集与题目统计（简答题等评分后再处理，见 applyEssayScore）
        for (SessionQuestion sq : sqs) {
            Question q = qmap.get(sq.getQuestionId());
            if (q == null || "ESSAY".equals(q.getType())) {
                continue;
            }
            Answer a = amap.get(sq.getQuestionId());
            boolean ok = a != null && Boolean.TRUE.equals(a.getIsCorrect());
            // 答错归集错题；答对则推进复习阶段（记录不存在时不会凭空造错题）
            recordOutcome(userId, s.getMode(), s.getBankId(), sq.getQuestionId(), ok);
            updateQuestionStat(sq.getQuestionId(), ok);
        }

        // 3) 汇总：只统计已评分题目，简答题未评前不计入得分率（BR-09）
        Map<String, Object> totals = recomputeTotals(s, sqs, amap);
        s.setStatus("GRADED");
        s.setSubmittedAt(LocalDateTime.now());
        sessionMapper.updateById(s);

        // 掌握度重算：唯一写入口是 MasteryService（BR-26）
        Set<Long> kpIds = new HashSet<>();
        for (SessionQuestion sq : sqs) {
            kpIds.addAll(questionMapper.findKpIds(sq.getQuestionId()));
        }
        masteryService.recalc(userId, s.getMode(), kpIds);

        Map<String, Object> data = summary(s);
        data.putAll(totals);
        return data;
    }

    /**
     * 按"已评分"口径重算本场成绩。简答题在自评或 AI 评分前不计入总分，
     * 单独给出 pendingEssay / pendingScore，避免"没评分=全错"的误导。
     */
    private Map<String, Object> recomputeTotals(PracticeSession s, List<SessionQuestion> sqs,
                                                Map<Long, Answer> amap) {
        BigDecimal total = BigDecimal.ZERO;
        BigDecimal got = BigDecimal.ZERO;
        BigDecimal pendingScore = BigDecimal.ZERO;
        int correct = 0;
        int pending = 0;
        int duration = 0;
        for (SessionQuestion sq : sqs) {
            Answer a = amap.get(sq.getQuestionId());
            if (a != null && a.getTimeSpentSec() != null) {
                duration += a.getTimeSpentSec();
            }
            if (a == null || a.getScoreSource() == null) {
                pending++;
                pendingScore = pendingScore.add(sq.getScore());
                continue;
            }
            total = total.add(sq.getScore());
            got = got.add(a.getScore() == null ? BigDecimal.ZERO : a.getScore());
            if (Boolean.TRUE.equals(a.getIsCorrect())) {
                correct++;
            }
        }
        s.setScoreTotal(total);
        s.setScoreGot(got);
        s.setCorrectCount(correct);
        s.setDurationSec(duration);
        sessionMapper.updateById(s);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("pendingEssay", pending);
        data.put("pendingScore", pendingScore);
        return data;
    }

    private Map<Long, Question> loadQuestionMap(List<SessionQuestion> sqs) {
        List<Long> qids = sqs.stream().map(SessionQuestion::getQuestionId).toList();
        if (qids.isEmpty()) {
            return Map.of();
        }
        return questionMapper.selectBatchIds(qids).stream()
                .collect(Collectors.toMap(Question::getId, q -> q, (a, b) -> a));
    }

    private Map<Long, Answer> loadAnswers(Long sessionId) {
        return answerMapper.selectList(Wrappers.<Answer>lambdaQuery()
                        .eq(Answer::getSessionId, sessionId)).stream()
                .collect(Collectors.toMap(Answer::getQuestionId, a -> a, (a, b) -> a));
    }

    // ---------------------------------------------------------------
    // 简答题评分（自评 / AI 评分共用）
    // ---------------------------------------------------------------
    @Transactional
    public Map<String, Object> selfEval(Long userId, Long sessionId, Long questionId,
                                        BigDecimal score, String comment) {
        PracticeSession s = requireSession(userId, sessionId);
        Question q = questionMapper.selectById(questionId);
        if (q == null || !"ESSAY".equals(q.getType())) {
            throw new BizException("只有简答题支持自评");
        }
        SessionQuestion sq = sqMapper.selectOne(Wrappers.<SessionQuestion>lambdaQuery()
                .eq(SessionQuestion::getSessionId, sessionId)
                .eq(SessionQuestion::getQuestionId, questionId));
        if (sq == null) {
            throw new BizException("这道题不在本场练习中");
        }
        BigDecimal max = sq.getScore() == null ? BigDecimal.TEN : sq.getScore();
        if (score == null) {
            throw new BizException("请填写自评分数");
        }
        if (score.compareTo(BigDecimal.ZERO) < 0 || score.compareTo(max) > 0) {
            throw new BizException("分数必须在 0 到 " + max.stripTrailingZeros().toPlainString() + " 之间");
        }
        Answer a = answerMapper.selectOne(Wrappers.<Answer>lambdaQuery()
                .eq(Answer::getSessionId, sessionId).eq(Answer::getQuestionId, questionId));
        if (a == null) {
            a = new Answer();
            a.setSessionId(sessionId);
            a.setQuestionId(questionId);
            a.setUserId(userId);
            a.setMode(s.getMode());
            a.setAnswerJson("{\"text\":\"\"}");
            a.setTimeSpentSec(0);
            a.setPauseSec(0);
            a.setWallSec(0);
            a.setIsIdle(false);
            a.setAnsweredAt(LocalDateTime.now());
            a.setCreatedAt(LocalDateTime.now());
            answerMapper.insert(a);
        }
        a.setScore(score);
        a.setScoreSource("SELF");
        a.setIsCorrect(isEssayPass(score, max));
        answerMapper.updateById(a);

        applyEssayScore(userId, s, q, a, max, comment);
        return essayResult(sessionId, questionId, s);
    }

    /** 评分落库后的统一副作用：错题归集 + 题目统计 + 成绩重算 + 掌握度重算 */
    public void applyEssayScore(Long userId, PracticeSession s, Question q, Answer a,
                                   BigDecimal max, String comment) {
        applyGradedEffects(userId, s, q, a, true, null);
    }

    /**
     * 管理员复核改分：不重复累加题目作答统计；只有"通过/不通过"发生变化时才动错题本，
     * 避免同一次评分被反复推进复习阶段。
     */
    public void applyAdminRegrade(Long userId, PracticeSession s, Question q, Answer a,
                                  boolean wasCorrect) {
        applyGradedEffects(userId, s, q, a, false, wasCorrect);
    }

    private void applyGradedEffects(Long userId, PracticeSession s, Question q, Answer a,
                                    boolean countStat, Boolean wasCorrect) {
        boolean pass = Boolean.TRUE.equals(a.getIsCorrect());
        boolean changed = wasCorrect == null || wasCorrect != pass;
        if (changed) {
            recordOutcome(userId, s.getMode(), s.getBankId(), q.getId(), pass);
        }
        if (countStat) {
            updateQuestionStat(q.getId(), pass);
        }

        List<SessionQuestion> sqs = sqMapper.selectList(Wrappers.<SessionQuestion>lambdaQuery()
                .eq(SessionQuestion::getSessionId, s.getId()).orderByAsc(SessionQuestion::getSortNo));
        recomputeTotals(s, sqs, loadAnswers(s.getId()));

        Set<Long> kpIds = new HashSet<>(questionMapper.findKpIds(q.getId()));
        masteryService.recalc(userId, s.getMode(), kpIds);
    }

    private boolean isEssayPass(BigDecimal score, BigDecimal max) {
        if (max == null || max.compareTo(BigDecimal.ZERO) <= 0) {
            return false;
        }
        // 得分率 ≥ 60% 视为通过，用于错题归集与掌握度
        return score.multiply(BigDecimal.valueOf(100))
                .compareTo(max.multiply(BigDecimal.valueOf(60))) >= 0;
    }

    public Map<String, Object> essayResult(Long sessionId, Long questionId, PracticeSession s) {
        Map<String, Object> data = new LinkedHashMap<>();
        Answer a = answerMapper.selectOne(Wrappers.<Answer>lambdaQuery()
                .eq(Answer::getSessionId, sessionId).eq(Answer::getQuestionId, questionId));
        data.put("questionId", questionId);
        data.put("score", a == null ? null : a.getScore());
        data.put("scoreSource", a == null ? null : a.getScoreSource());
        data.put("isCorrect", a == null ? null : a.getIsCorrect());
        data.putAll(summary(s));
        return data;
    }

    private Map<String, Object> summary(PracticeSession s) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("sessionId", s.getId());
        data.put("scoreGot", s.getScoreGot());
        data.put("scoreTotal", s.getScoreTotal());
        data.put("correctCount", s.getCorrectCount());
        data.put("actualCount", s.getActualCount());
        data.put("durationSec", s.getDurationSec());
        return data;
    }

    /** 复做节奏：阶段 0~3 答对后分别顺延 1/3/7/15 天，第 4 次答对即判定已掌握 */
    private static final int[] REVIEW_DAYS = {1, 3, 7, 15};
    private static final int REVIEW_LAST_STAGE = 3;

    /**
     * 一次作答对错对错题本的全部影响，唯一入口，避免"提交时归集一次、评分后再归集一次"重复计数。
     * 答错：错次 +1、阶段清零、明天复习；答对：阶段 +1，到顶则标记已掌握、不再排期。
     */
    private void recordOutcome(Long userId, String mode, Long bankId, Long questionId, boolean correct) {
        WrongBook w = wrongMapper.selectOne(Wrappers.<WrongBook>lambdaQuery()
                .eq(WrongBook::getUserId, userId).eq(WrongBook::getMode, mode)
                .eq(WrongBook::getQuestionId, questionId));
        LocalDateTime now = LocalDateTime.now();

        if (w == null) {
            if (correct) {
                return; // 本来就不是错题，答对不需要记录
            }
            w = new WrongBook();
            w.setUserId(userId);
            w.setMode(mode);
            w.setBankId(bankId);
            w.setQuestionId(questionId);
            w.setWrongCount(1);
            w.setLastWrongAt(now);
            w.setMastery("UNMASTERED");
            w.setReviewStage(0);
            w.setNextReviewAt(now.plusDays(REVIEW_DAYS[0]));
            w.setLastReviewAt(now);
            w.setReason("");
            w.setNote("");
            w.setCreatedAt(now);
            wrongMapper.insert(w);
            return;
        }

        if (correct) {
            if ("MASTERED".equals(w.getMastery())) {
                return; // 已掌握，保持毕业状态
            }
            int stage = w.getReviewStage() == null ? 0 : w.getReviewStage();
            if (stage >= REVIEW_LAST_STAGE) {
                w.setReviewStage(REVIEW_LAST_STAGE);
                w.setMastery("MASTERED");
                w.setNextReviewAt(null);
            } else {
                int next = stage + 1;
                w.setReviewStage(next);
                w.setMastery("REVIEWING");
                w.setNextReviewAt(now.plusDays(REVIEW_DAYS[next]));
            }
            w.setLastReviewAt(now);
        } else {
            w.setWrongCount((w.getWrongCount() == null ? 0 : w.getWrongCount()) + 1);
            w.setLastWrongAt(now);
            w.setMastery("UNMASTERED");
            w.setReviewStage(0);
            w.setNextReviewAt(now.plusDays(REVIEW_DAYS[0]));
            w.setLastReviewAt(now);
        }
        wrongMapper.updateById(w);
    }

    private void updateQuestionStat(Long questionId, boolean correct) {
        Question q = questionMapper.selectById(questionId);
        if (q == null) {
            return;
        }
        Question patch = new Question();
        patch.setId(questionId);
        patch.setAnswerCount((q.getAnswerCount() == null ? 0 : q.getAnswerCount()) + 1);
        patch.setCorrectCount((q.getCorrectCount() == null ? 0 : q.getCorrectCount()) + (correct ? 1 : 0));
        questionMapper.updateById(patch);
    }

    // ---------------------------------------------------------------
    // 成绩单（含答案与解析）
    // ---------------------------------------------------------------
    public Map<String, Object> result(Long userId, Long sessionId) {
        PracticeSession s = requireSession(userId, sessionId);
        Map<String, Object> base = detail(userId, sessionId);
        List<SessionQuestion> sqs = sqMapper.selectList(Wrappers.<SessionQuestion>lambdaQuery()
                .eq(SessionQuestion::getSessionId, sessionId).orderByAsc(SessionQuestion::getSortNo));
        Map<Long, Answer> amap = answerMapper.selectList(Wrappers.<Answer>lambdaQuery()
                        .eq(Answer::getSessionId, sessionId)).stream()
                .collect(Collectors.toMap(Answer::getQuestionId, a -> a, (a, b) -> a));

        List<Map<String, Object>> rows = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        BigDecimal got = BigDecimal.ZERO;
        for (SessionQuestion sq : sqs) {
            Question q = questionMapper.selectById(sq.getQuestionId());
            if (q == null) {
                continue;
            }
            Answer a = amap.get(q.getId());
            BigDecimal myScore = a == null || a.getScore() == null ? BigDecimal.ZERO : a.getScore();
            boolean graded = a != null && a.getScoreSource() != null;
            // 未评分的简答题不计入总分，避免"没评分"被算成"全错"
            if (graded) {
                total = total.add(sq.getScore());
                got = got.add(myScore);
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("sortNo", sq.getSortNo());
            row.put("questionId", q.getId());
            row.put("type", q.getType());
            row.put("stem", q.getStem());
            row.put("options", optionsOf(q));
            row.put("correctKeys", correctKeysOf(q));
            row.put("blanks", blanksOf(q));
            row.put("referenceAnswer", referenceOf(q));
            row.put("scorePoints", scorePointsOf(q));
            row.put("scoreSource", a == null ? null : a.getScoreSource());
            row.put("pending", a != null && a.getScoreSource() == null);
            row.put("analysis", q.getAnalysis());
            row.put("myAnswer", a == null ? null : a.getAnswerJson());
            row.put("isCorrect", a != null && Boolean.TRUE.equals(a.getIsCorrect()));
            row.put("myScore", myScore);
            row.put("maxScore", sq.getScore());
            row.put("timeSpentSec", a == null ? 0 : a.getTimeSpentSec());
            row.put("groupId", q.getGroupId());
            row.put("slow", a != null && a.getTimeSpentSec() != null && a.getTimeSpentSec() > 90);
            rows.add(row);
        }
        Map<String, Object> data = new LinkedHashMap<>(base);
        data.put("rows", rows);
        data.put("scoreGot", got);
        data.put("scoreTotal", total);
        data.put("correctCount", rows.stream().filter(r -> Boolean.TRUE.equals(r.get("isCorrect"))).count());
        data.put("pendingEssay", rows.stream().filter(r -> Boolean.TRUE.equals(r.get("pending"))).count());
        data.put("avgSec", rows.isEmpty() ? 0
                : rows.stream().mapToInt(r -> (int) r.get("timeSpentSec")).sum() / rows.size());
        return data;
    }

    private List<String> correctKeysOf(Question q) {
        List<String> keys = new ArrayList<>();
        if (q.getOptionsJson() == null) {
            return keys;
        }
        try {
            for (JsonNode o : M.readTree(q.getOptionsJson())) {
                if (o.path("correct").asBoolean(false)) {
                    keys.add(o.path("key").asText());
                }
            }
        } catch (Exception ignored) {
        }
        return keys;
    }

    /** 简答题参考答案 */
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

    /** 简答题采分点：[{text, score}] */
    private List<Map<String, Object>> scorePointsOf(Question q) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (q.getAnswerJson() == null) {
            return out;
        }
        try {
            JsonNode ans = M.readTree(q.getAnswerJson());
            for (JsonNode pt : ans.path("points")) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("text", pt.path("text").asText());
                m.put("score", pt.path("score").asDouble(0));
                out.add(m);
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    private List<String> blanksOf(Question q) {
        List<String> out = new ArrayList<>();
        if (q.getAnswerJson() == null) {
            return out;
        }
        try {
            JsonNode ans = M.readTree(q.getAnswerJson());
            for (JsonNode b : ans.path("blanks")) {
                if (b.isArray() && b.size() > 0) {
                    out.add(b.get(0).asText());
                }
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    // ---------------------------------------------------------------
    // 错题本 / 统计
    // ---------------------------------------------------------------
    public List<Map<String, Object>> wrongBook(Long userId, String mode) {
        List<WrongBook> list = wrongMapper.selectList(Wrappers.<WrongBook>lambdaQuery()
                .eq(WrongBook::getUserId, userId).eq(WrongBook::getMode, mode)
                .orderByDesc(WrongBook::getLastWrongAt));
        LocalDateTime now = LocalDateTime.now();
        List<Map<String, Object>> out = new ArrayList<>();
        for (WrongBook w : list) {
            Question q = questionMapper.selectById(w.getQuestionId());
            if (q == null) {
                continue;
            }
            Bank b = bankMapper.selectById(w.getBankId());
            boolean due = isDue(w, now);
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", w.getId());
            m.put("questionId", q.getId());
            m.put("bankId", w.getBankId());
            m.put("bankName", b == null ? "" : b.getName());
            m.put("type", q.getType());
            m.put("stem", q.getStem());
            m.put("analysis", q.getAnalysis());
            m.put("correctKeys", correctKeysOf(q));
            m.put("blanks", blanksOf(q));
            m.put("wrongCount", w.getWrongCount());
            m.put("mastery", w.getMastery());
            m.put("reviewStage", w.getReviewStage());
            m.put("due", due);
            m.put("lastWrongAt", w.getLastWrongAt());
            m.put("lastReviewAt", w.getLastReviewAt());
            m.put("nextReviewAt", w.getNextReviewAt());
            m.put("reason", w.getReason());
            out.add(m);
        }
        return out;
    }

    private boolean isDue(WrongBook w, LocalDateTime now) {
        if ("MASTERED".equals(w.getMastery())) {
            return false;
        }
        return w.getNextReviewAt() == null || !w.getNextReviewAt().isAfter(now);
    }

    /** 错题本顶部统计：今日待复习、按题库分布、下一批复习时间 */
    public Map<String, Object> reviewSummary(Long userId, String mode) {
        List<WrongBook> list = wrongMapper.selectList(Wrappers.<WrongBook>lambdaQuery()
                .eq(WrongBook::getUserId, userId).eq(WrongBook::getMode, mode));
        LocalDateTime now = LocalDateTime.now();

        int due = 0;
        int mastered = 0;
        int reviewing = 0;
        LocalDateTime nextAt = null;
        Map<Long, Map<String, Object>> byBank = new LinkedHashMap<>();

        for (WrongBook w : list) {
            if ("MASTERED".equals(w.getMastery())) {
                mastered++;
            } else {
                reviewing++;
            }
            boolean dueFlag = isDue(w, now);
            if (dueFlag) {
                due++;
            } else if (w.getNextReviewAt() != null
                    && (nextAt == null || w.getNextReviewAt().isBefore(nextAt))) {
                nextAt = w.getNextReviewAt();
            }
            // 每个题库都要出现（复做对话框按题库选），所以不只在到期时才建条目
            Map<String, Object> bm = byBank.computeIfAbsent(w.getBankId(), k -> {
                Bank b = bankMapper.selectById(k);
                Map<String, Object> x = new LinkedHashMap<>();
                x.put("bankId", k);
                x.put("bankName", b == null ? "已删除题库" : b.getName());
                x.put("dueCount", 0);
                x.put("totalCount", 0);
                return x;
            });
            bm.put("totalCount", (int) bm.get("totalCount") + 1);
            if (dueFlag) {
                bm.put("dueCount", (int) bm.get("dueCount") + 1);
            }
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("total", list.size());
        data.put("due", due);
        data.put("mastered", mastered);
        data.put("reviewing", reviewing);
        data.put("nextReviewAt", nextAt);
        data.put("banks", new ArrayList<>(byBank.values()));
        return data;
    }

    /** 手动标记已掌握：不再排期，保留记录用于回顾 */
    public void markMastered(Long userId, Long wrongId) {
        WrongBook w = requireWrong(userId, wrongId);
        w.setMastery("MASTERED");
        w.setReviewStage(REVIEW_LAST_STAGE);
        w.setNextReviewAt(null);
        w.setLastReviewAt(LocalDateTime.now());
        wrongMapper.updateById(w);
    }

    /** 移出错题本：彻底删除，答对答错都不再跟踪 */
    public void removeWrong(Long userId, Long wrongId) {
        requireWrong(userId, wrongId);
        wrongMapper.deleteById(wrongId);
    }

    private WrongBook requireWrong(Long userId, Long wrongId) {
        WrongBook w = wrongMapper.selectById(wrongId);
        if (w == null) {
            throw new BizException(404, "错题记录不存在");
        }
        if (!Objects.equals(w.getUserId(), userId)) {
            throw new BizException(403, "无权操作该错题");
        }
        return w;
    }

    /**
     * 用户自己的练习记录：按模式隔离、可按状态筛选、分页。
     * 行内带题库名、题组数、待评分简答数，点进去既能看成绩也能继续未完成的场次。
     */
    public Map<String, Object> history(Long userId, String mode, String status, int page, int size) {
        int p = Math.max(1, page);
        int s = Math.min(50, Math.max(5, size));
        boolean filter = status != null && !status.isBlank() && !"ALL".equals(status);

        Long total = sessionMapper.selectCount(historyQuery(userId, mode, filter ? status : null));
        List<PracticeSession> list = sessionMapper.selectList(
                historyQuery(userId, mode, filter ? status : null)
                        .orderByDesc(PracticeSession::getId)
                        // count 与 list 用两份 wrapper，避免 LIMIT 混进 COUNT（P-31）
                        .last("LIMIT " + ((p - 1) * s) + "," + s));

        Set<Long> bankIds = list.stream().map(PracticeSession::getBankId).collect(Collectors.toSet());
        Map<Long, Bank> banks = bankIds.isEmpty() ? Map.of()
                : bankMapper.selectBatchIds(bankIds).stream()
                    .collect(Collectors.toMap(Bank::getId, b -> b, (a, b) -> a));
        Map<Long, Integer> pending = pendingEssayBySession(list);

        List<Map<String, Object>> rows = new ArrayList<>();
        for (PracticeSession x : list) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", x.getId());
            Bank b = banks.get(x.getBankId());
            m.put("bankId", x.getBankId());
            m.put("bankName", b == null ? "已删除题库" : b.getName());
            m.put("scopeType", x.getScopeType());
            m.put("practiceType", x.getPracticeType());
            m.put("status", x.getStatus());
            m.put("targetCount", x.getTargetCount());
            m.put("actualCount", x.getActualCount());
            m.put("groupCount", x.getGroupCount());
            m.put("correctCount", x.getCorrectCount());
            m.put("scoreGot", x.getScoreGot());
            m.put("scoreTotal", x.getScoreTotal());
            m.put("durationSec", x.getDurationSec());
            m.put("pendingEssay", pending.getOrDefault(x.getId(), 0));
            m.put("startedAt", x.getStartedAt());
            m.put("submittedAt", x.getSubmittedAt());
            m.put("createdAt", x.getCreatedAt());
            rows.add(m);
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("total", total == null ? 0 : total);
        data.put("page", p);
        data.put("size", s);
        data.put("rows", rows);
        return data;
    }

    private LambdaQueryWrapper<PracticeSession> historyQuery(Long userId, String mode, String status) {
        LambdaQueryWrapper<PracticeSession> q = Wrappers.<PracticeSession>lambdaQuery()
                .eq(PracticeSession::getUserId, userId)
                .eq(PracticeSession::getMode, mode);
        if (status != null) {
            q.eq(PracticeSession::getStatus, status);
        }
        return q;
    }

    /** 每场还有多少道简答没评分：成绩单上显示"待评分"，列表也要能提示 */
    private Map<Long, Integer> pendingEssayBySession(List<PracticeSession> list) {
        if (list.isEmpty()) {
            return Map.of();
        }
        List<Long> ids = list.stream().map(PracticeSession::getId).toList();
        List<Answer> rows = answerMapper.selectList(Wrappers.<Answer>lambdaQuery()
                .in(Answer::getSessionId, ids)
                .isNull(Answer::getScoreSource));
        if (rows.isEmpty()) {
            return Map.of();
        }
        Set<Long> qids = rows.stream().map(Answer::getQuestionId).collect(Collectors.toSet());
        Set<Long> essayIds = questionMapper.selectBatchIds(qids).stream()
                .filter(q -> "ESSAY".equals(q.getType()))
                .map(Question::getId).collect(Collectors.toSet());
        Map<Long, Integer> out = new HashMap<>();
        for (Answer a : rows) {
            if (essayIds.contains(a.getQuestionId())) {
                out.merge(a.getSessionId(), 1, Integer::sum);
            }
        }
        return out;
    }

    public Map<String, Object> stats(Long userId, String mode) {
        List<PracticeSession> sessions = sessionMapper.selectList(Wrappers.<PracticeSession>lambdaQuery()
                .eq(PracticeSession::getUserId, userId).eq(PracticeSession::getMode, mode)
                .orderByDesc(PracticeSession::getCreatedAt));
        List<Answer> answers = answerMapper.selectList(Wrappers.<Answer>lambdaQuery()
                .eq(Answer::getUserId, userId).eq(Answer::getMode, mode));
        long correct = answers.stream().filter(a -> Boolean.TRUE.equals(a.getIsCorrect())).count();
        int totalSec = answers.stream().mapToInt(a -> a.getTimeSpentSec() == null ? 0 : a.getTimeSpentSec()).sum();
        long wrong = wrongMapper.selectCount(Wrappers.<WrongBook>lambdaQuery()
                .eq(WrongBook::getUserId, userId).eq(WrongBook::getMode, mode));

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("sessionCount", sessions.size());
        data.put("answerCount", answers.size());
        data.put("correctRate", answers.isEmpty() ? null
                : BigDecimal.valueOf(correct * 100.0 / answers.size()).setScale(1, RoundingMode.HALF_UP));
        data.put("wrongCount", wrong);
        data.put("studySeconds", totalSec);

        List<PracticeSession> recent = sessions.stream().limit(5).toList();
        Set<Long> recentBanks = recent.stream().map(PracticeSession::getBankId).collect(Collectors.toSet());
        Map<Long, Bank> bankMap = recentBanks.isEmpty() ? Map.of()
                : bankMapper.selectBatchIds(recentBanks).stream()
                    .collect(Collectors.toMap(Bank::getId, b -> b, (a, b) -> a));
        data.put("recent", recent.stream().map(s -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", s.getId());
            m.put("bankId", s.getBankId());
            Bank b = bankMap.get(s.getBankId());
            m.put("bankName", b == null ? "已删除题库" : b.getName());
            m.put("scopeType", s.getScopeType());
            m.put("status", s.getStatus());
            m.put("actualCount", s.getActualCount());
            m.put("scoreGot", s.getScoreGot());
            m.put("scoreTotal", s.getScoreTotal());
            m.put("createdAt", s.getCreatedAt());
            return m;
        }).toList());
        return data;
    }

    private PracticeSession requireSession(Long userId, Long sessionId) {
        PracticeSession s = sessionMapper.selectById(sessionId);
        if (s == null) {
            throw new BizException(404, "练习记录不存在");
        }
        if (!Objects.equals(s.getUserId(), userId)) {
            throw new BizException(403, "无权访问该练习");
        }
        return s;
    }

    // ---------------------------------------------------------------
    // 小工具
    // ---------------------------------------------------------------
    private String writeJson(Object o) {
        try {
            return o == null ? null : M.writeValueAsString(o);
        } catch (Exception e) {
            return null;
        }
    }

    private static Long asLong(Object o) {
        if (o == null) {
            return null;
        }
        return Long.parseLong(String.valueOf(o));
    }

    private static int asInt(Object o, int def) {
        if (o == null) {
            return def;
        }
        return Integer.parseInt(String.valueOf(o));
    }

    private static String str(Object o, String def) {
        return o == null ? def : String.valueOf(o);
    }

    private static List<Long> asLongList(Object o) {
        List<Long> out = new ArrayList<>();
        if (o instanceof List<?> list) {
            for (Object item : list) {
                out.add(Long.parseLong(String.valueOf(item)));
            }
        }
        return out;
    }
}
