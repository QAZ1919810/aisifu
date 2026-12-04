package com.aisifu.service;

import com.aisifu.entity.Question;
import com.aisifu.security.PasswordUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

/** 客观题判分器：单选/多选/判断/填空 */
public final class Grader {

    private static final ObjectMapper M = new ObjectMapper();

    /**
     * @param graded 是否已完成判分。false 表示该题必须人工/AI 评分（简答题），
     *               score 无意义，调用方应记为"待评分"。
     */
    public record Result(boolean correct, BigDecimal score, BigDecimal max, boolean graded) {
    }

    private Grader() {
    }

    public static Result grade(Question q, String userAnswerJson) {
        BigDecimal max = q.getScore() == null ? BigDecimal.ONE : q.getScore();
        // 简答题没有客观答案，无论是否作答都交给自评或 AI 评分（BR-09）
        if ("ESSAY".equals(q.getType())) {
            return new Result(false, BigDecimal.ZERO, max, false);
        }
        if (userAnswerJson == null || userAnswerJson.isBlank()) {
            return new Result(false, BigDecimal.ZERO, max, true);
        }
        try {
            JsonNode user = M.readTree(userAnswerJson);
            String type = q.getType();
            if ("BLANK".equals(type)) {
                return gradeBlank(q, user, max);
            }
            return gradeChoice(q, user, max, type);
        } catch (Exception e) {
            return new Result(false, BigDecimal.ZERO, max, true);
        }
    }

    private static Result gradeChoice(Question q, JsonNode user, BigDecimal max, String type) {
        Set<String> correctKeys = new LinkedHashSet<>();
        try {
            JsonNode opts = q.getOptionsJson() == null ? null : M.readTree(q.getOptionsJson());
            if (opts != null && opts.isArray()) {
                for (JsonNode o : opts) {
                    if (o.path("correct").asBoolean(false)) {
                        correctKeys.add(o.path("key").asText());
                    }
                }
            }
            if (correctKeys.isEmpty() && q.getAnswerJson() != null) {
                JsonNode ans = M.readTree(q.getAnswerJson());
                for (JsonNode k : ans.path("keys")) {
                    correctKeys.add(k.asText());
                }
            }
        } catch (Exception ignored) {
        }

        Set<String> userKeys = new LinkedHashSet<>();
        for (JsonNode k : user.path("keys")) {
            userKeys.add(k.asText());
        }
        if (userKeys.isEmpty()) {
            return new Result(false, BigDecimal.ZERO, max, true);
        }

        if ("MULTI".equals(type)) {
            boolean allRight = userKeys.equals(correctKeys);
            if (allRight) {
                return new Result(true, max, max, true);
            }
            boolean subset = correctKeys.containsAll(userKeys);
            if (subset) {
                // 漏选给半分（BR：默认策略）
                return new Result(false, max.divide(BigDecimal.valueOf(2), 1, RoundingMode.HALF_UP), max, true);
            }
            return new Result(false, BigDecimal.ZERO, max, true);
        }

        boolean ok = userKeys.equals(correctKeys);
        return new Result(ok, ok ? max : BigDecimal.ZERO, max, true);
    }

    private static Result gradeBlank(Question q, JsonNode user, BigDecimal max) {
        List<List<String>> blanks = new ArrayList<>();
        try {
            if (q.getAnswerJson() != null) {
                JsonNode ans = M.readTree(q.getAnswerJson());
                for (JsonNode blank : ans.path("blanks")) {
                    List<String> aliases = new ArrayList<>();
                    for (JsonNode a : blank) {
                        aliases.add(PasswordUtil.normalizeForAnswer(a.asText()));
                    }
                    blanks.add(aliases);
                }
            }
        } catch (Exception ignored) {
        }
        if (blanks.isEmpty()) {
            return new Result(false, BigDecimal.ZERO, max, true);
        }
        List<String> texts = new ArrayList<>();
        for (JsonNode t : user.path("texts")) {
            texts.add(PasswordUtil.normalizeForAnswer(t.asText()));
        }
        int hit = 0;
        for (int i = 0; i < blanks.size(); i++) {
            String val = i < texts.size() ? texts.get(i) : "";
            if (!val.isEmpty() && blanks.get(i).contains(val)) {
                hit++;
            }
        }
        BigDecimal score = max.multiply(BigDecimal.valueOf(hit))
                .divide(BigDecimal.valueOf(blanks.size()), 1, RoundingMode.HALF_UP);
        return new Result(hit == blanks.size(), score, max, true);
    }
}
