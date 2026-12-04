package com.aisifu.service.llm;

import com.aisifu.common.BizException;
import com.aisifu.entity.*;
import com.aisifu.mapper.*;
import com.aisifu.service.PracticeService;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.*;

/**
 * 主观题 AI 辅助评分。
 * 流程：取采分点 → 模型评分 → 结构校验（分数越界/无依据采分点/字段缺失）→ 落库 → 回写成绩。
 * 失败不扣配额，且不覆盖已有分数。
 */
@Slf4j
@Service
public class EssayGradingService {

    private static final ObjectMapper M = new ObjectMapper();
    private static final int MAX_ANSWER_CHARS = 4000;

    @Autowired
    private AiGradeMapper gradeMapper;
    @Autowired
    private QuestionMapper questionMapper;
    @Autowired
    private SessionQuestionMapper sqMapper;
    @Autowired
    private AnswerMapper answerMapper;
    @Autowired
    private SessionMapper sessionMapper;
    @Autowired
    private LlmClient llmClient;
    @Autowired
    private AiKeyService aiKeyService;
    @Autowired
    private PracticeService practiceService;

    @Transactional
    public Map<String, Object> grade(Long userId, Long sessionId, Long questionId) {
        PracticeSession s = sessionMapper.selectById(sessionId);
        if (s == null) {
            throw new BizException(404, "练习记录不存在");
        }
        if (!Objects.equals(s.getUserId(), userId)) {
            throw new BizException(403, "无权访问该练习");
        }
        Question q = questionMapper.selectById(questionId);
        if (q == null || !"ESSAY".equals(q.getType())) {
            throw new BizException("只有简答题支持 AI 评分");
        }
        SessionQuestion sq = sqMapper.selectOne(Wrappers.<SessionQuestion>lambdaQuery()
                .eq(SessionQuestion::getSessionId, sessionId)
                .eq(SessionQuestion::getQuestionId, questionId));
        if (sq == null) {
            throw new BizException("这道题不在本场练习中");
        }
        Answer a = answerMapper.selectOne(Wrappers.<Answer>lambdaQuery()
                .eq(Answer::getSessionId, sessionId)
                .eq(Answer::getQuestionId, questionId));
        String answerText = a == null ? "" : textOf(a.getAnswerJson());
        if (answerText.isBlank()) {
            throw new BizException(4012, "这道题还没有作答内容，先写点再来评分");
        }

        BigDecimal max = sq.getScore() == null ? BigDecimal.TEN : sq.getScore();
        String reference = referenceOf(q);
        String pointsText = pointsTextOf(q);

        LlmClient.Credentials cred = aiKeyService.credentialsFor(userId);
        LlmClient.Reply reply = llmClient.chat(cred, PromptTemplates.essaySystem(),
                PromptTemplates.essayUser(q.getStem(), plain(max), pointsText, reference,
                        sanitize(answerText)));

        JsonNode root = parseJson(reply.content());
        ObjectNode out = normalize(root, max, pointsText + "\n" + (reference == null ? "" : reference));

        AiGrade g = new AiGrade();
        g.setAnswerId(a.getId());
        g.setScore(decimal(out.path("score")));
        g.setScoreMin(decimal(out.path("scoreMin")));
        g.setScoreMax(decimal(out.path("scoreMax")));
        g.setLevel(out.path("level").asText(""));
        g.setHitPoints(out.path("hitPoints").toString());
        g.setMissPoints(out.path("missPoints").toString());
        g.setWrongPoints("[]");
        g.setComment(out.path("comment").asText(""));
        g.setSuggestions(out.path("suggestions").toString());
        g.setReferenceAnswer(reference);
        g.setConfidence(out.path("confidence").asText("low"));
        g.setRubricSource("QUESTION");
        g.setModel(cred.model());
        g.setPromptVersion(PromptTemplates.ESSAY_VERSION);
        g.setTokensIn(reply.tokensIn());
        g.setTokensOut(reply.tokensOut());
        g.setLatencyMs((int) reply.latencyMs());
        g.setStatus("OK");
        g.setRawResponse(truncate(reply.content(), 8000));
        g.setCreatedAt(LocalDateTime.now());
        // ls_ai_grade 对 answer_id 唯一：重复评分覆盖旧结果，不新增行
        AiGrade exist = gradeMapper.selectOne(Wrappers.<AiGrade>lambdaQuery()
                .eq(AiGrade::getAnswerId, a.getId()).last("LIMIT 1"));
        if (exist == null) {
            gradeMapper.insert(g);
        } else {
            g.setId(exist.getId());
            gradeMapper.updateById(g);
        }

        // 回写到作答记录：AI 分只作参考，用户仍可改为自评
        a.setScore(g.getScore());
        a.setScoreSource("AI");
        a.setIsCorrect(g.getScore().multiply(BigDecimal.valueOf(100))
                .compareTo(max.multiply(BigDecimal.valueOf(60))) >= 0);
        answerMapper.updateById(a);
        practiceService.applyEssayScore(userId, s, q, a, max, g.getComment());

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("gradeId", g.getId());
        data.put("score", g.getScore());
        data.put("scoreMin", g.getScoreMin());
        data.put("scoreMax", g.getScoreMax());
        data.put("level", g.getLevel());
        data.put("hitPoints", readArray(g.getHitPoints()));
        data.put("missPoints", readArray(g.getMissPoints()));
        data.put("comment", g.getComment());
        data.put("suggestions", readArray(g.getSuggestions()));
        data.put("confidence", g.getConfidence());
        data.put("referenceAnswer", reference);
        data.put("tokens", (reply.tokensIn() + reply.tokensOut()));
        data.put("latencyMs", reply.latencyMs());
        data.put("session", practiceService.essayResult(sessionId, questionId, s));
        return data;
    }

    /** 最近一次评分结果（用于成绩单回显） */
    public Map<String, Object> latest(Long userId, Long questionId, Long sessionId) {
        Answer a = answerMapper.selectOne(Wrappers.<Answer>lambdaQuery()
                .eq(Answer::getSessionId, sessionId).eq(Answer::getQuestionId, questionId));
        if (a == null) {
            return null;
        }
        AiGrade g = gradeMapper.selectOne(Wrappers.<AiGrade>lambdaQuery()
                .eq(AiGrade::getAnswerId, a.getId())
                .orderByDesc(AiGrade::getId).last("LIMIT 1"));
        if (g == null) {
            return null;
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("score", g.getScore());
        m.put("scoreMin", g.getScoreMin());
        m.put("scoreMax", g.getScoreMax());
        m.put("level", g.getLevel());
        m.put("hitPoints", readArray(g.getHitPoints()));
        m.put("missPoints", readArray(g.getMissPoints()));
        m.put("comment", g.getComment());
        m.put("suggestions", readArray(g.getSuggestions()));
        m.put("confidence", g.getConfidence());
        return m;
    }

    // ---------------------------------------------------------------
    // 校验与清洗
    // ---------------------------------------------------------------

    private ObjectNode normalize(JsonNode root, BigDecimal max, String evidence) {
        if (root == null || !root.isObject()) {
            throw new BizException(4013, "模型返回的内容不是有效 JSON，请重试");
        }
        ObjectNode out = (ObjectNode) root;

        BigDecimal score = decimal(root.path("score"));
        if (score == null) {
            throw new BizException(4013, "模型没有给出分数，请重试");
        }
        // 越界一律夹到合法区间，绝不让异常分数进库
        if (score.compareTo(BigDecimal.ZERO) < 0) {
            score = BigDecimal.ZERO;
        }
        if (score.compareTo(max) > 0) {
            score = max;
        }
        BigDecimal min = decimal(root.path("scoreMin"));
        BigDecimal high = decimal(root.path("scoreMax"));
        if (min == null || min.compareTo(score) > 0) {
            min = score;
        }
        if (high == null || high.compareTo(score) < 0) {
            high = score;
        }
        if (min.compareTo(BigDecimal.ZERO) < 0) {
            min = BigDecimal.ZERO;
        }
        if (high.compareTo(max) > 0) {
            high = max;
        }
        out.put("score", score);
        out.put("scoreMin", min);
        out.put("scoreMax", high);

        if (out.has("hitPoints") && out.get("hitPoints").isArray()) {
            ArrayNode kept = M.createArrayNode();
            String flat = flatten(evidence);
            for (JsonNode p : out.get("hitPoints")) {
                String text = p.asText("").trim();
                if (text.isEmpty()) {
                    continue;
                }
                // 只保留能在采分点/参考答案里找到依据的命中项
                if (flat.contains(flatten(text))) {
                    kept.add(text);
                } else {
                    log.warn("丢弃无依据的命中采分点：{}", text);
                }
            }
            out.set("hitPoints", kept);
        }
        if (!out.has("missPoints") || !out.get("missPoints").isArray()) {
            out.set("missPoints", M.createArrayNode());
        }
        if (!out.has("suggestions") || !out.get("suggestions").isArray()) {
            out.set("suggestions", M.createArrayNode());
        }
        String level = out.path("level").asText("");
        if (!List.of("优秀", "良好", "及格", "待提高").contains(level)) {
            double rate = max.compareTo(BigDecimal.ZERO) == 0 ? 0 : score.doubleValue() / max.doubleValue();
            out.put("level", rate >= 0.9 ? "优秀" : rate >= 0.75 ? "良好" : rate >= 0.6 ? "及格" : "待提高");
        }
        String conf = out.path("confidence").asText("");
        if (!List.of("high", "medium", "low").contains(conf)) {
            out.put("confidence", "low");
        }
        return out;
    }

    private JsonNode parseJson(String raw) {
        if (raw == null) {
            throw new BizException(4013, "模型没有返回内容");
        }
        String text = raw.trim();
        if (text.startsWith("```")) {
            int first = text.indexOf('\n');
            int last = text.lastIndexOf("```");
            if (first > 0 && last > first) {
                text = text.substring(first + 1, last).trim();
            }
        }
        int a = text.indexOf('{');
        int b = text.lastIndexOf('}');
        if (a >= 0 && b > a) {
            text = text.substring(a, b + 1);
        }
        try {
            return M.readTree(text);
        } catch (Exception e) {
            throw new BizException(4013, "模型返回的内容无法解析，请重试");
        }
    }

    /** 去掉所有空白与常见标点，用于"依据比对"的宽松匹配 */
    private String flatten(String s) {
        if (s == null) {
            return "";
        }
        return s.replaceAll("[\\\\s\\\\p{Punct}，。、；：（）【】“”‘’！？]", "").toLowerCase();
    }

    /** 学生作答里如果出现结束标签，替换掉，防止提示词结构被破坏 */
    private String sanitize(String text) {
        String t = text.replace("</answer>", "＜/answer＞").replace("<answer>", "＜answer＞");
        return truncate(t, MAX_ANSWER_CHARS);
    }

    private static String truncate(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() <= max ? s : s.substring(0, max);
    }

    private String textOf(String answerJson) {
        if (answerJson == null || answerJson.isBlank()) {
            return "";
        }
        try {
            JsonNode n = M.readTree(answerJson);
            return n.path("text").asText("");
        } catch (Exception e) {
            return "";
        }
    }

    private String referenceOf(Question q) {
        try {
            JsonNode ans = M.readTree(q.getAnswerJson() == null ? "{}" : q.getAnswerJson());
            return ans.path("reference").asText("");
        } catch (Exception e) {
            return "";
        }
    }

    private String pointsTextOf(Question q) {
        StringBuilder sb = new StringBuilder();
        try {
            JsonNode ans = M.readTree(q.getAnswerJson() == null ? "{}" : q.getAnswerJson());
            int i = 1;
            for (JsonNode p : ans.path("points")) {
                sb.append(i++).append(". ").append(p.path("text").asText())
                        .append("（").append(p.path("score").asText("0")).append(" 分）\n");
            }
        } catch (Exception ignored) {
        }
        return sb.length() == 0 ? "（未提供采分点，请依据参考答案判断）" : sb.toString();
    }

    private BigDecimal decimal(JsonNode n) {
        if (n == null || n.isMissingNode() || n.isNull()) {
            return null;
        }
        if (n.isNumber()) {
            return n.decimalValue().setScale(1, RoundingMode.HALF_UP);
        }
        try {
            return new BigDecimal(n.asText()).setScale(1, RoundingMode.HALF_UP);
        } catch (Exception e) {
            return null;
        }
    }

    private String plain(BigDecimal d) {
        return d.stripTrailingZeros().toPlainString();
    }

    private List<String> readArray(String json) {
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
}
