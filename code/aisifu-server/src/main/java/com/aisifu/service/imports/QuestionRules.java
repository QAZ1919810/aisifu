package com.aisifu.service.imports;

import java.math.BigDecimal;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 题目归一化规则：题型识别、答案解析、选项构建、有效性校验。
 * 纯函数、无 IO，可单测——这是整条导入流水线里最值得测的一段。
 */
public final class QuestionRules {

    private static final Pattern LETTER = Pattern.compile("[A-Ha-h]");

    private QuestionRules() {
    }

    /**
     * 题干归一化：去掉所有空白并转小写。
     * 库里 stem_hash、导入查重、以后的手动录入查重，必须都走这一个方法，
     * 否则"看起来一样"的两道题算不出同一个指纹（已经踩过）。
     */
    public static String normalizeStem(String stem) {
        return stem == null ? "" : stem.replaceAll("\\s", "").toLowerCase();
    }

    public static String stemHash(String stem) {
        try {
            byte[] d = java.security.MessageDigest.getInstance("MD5")
                    .digest(normalizeStem(stem).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(normalizeStem(stem).hashCode());
        }
    }

    // ---------------------------------------------------------------
    // 题型
    // ----------------------------------------------------------------
    public static String normalizeType(String raw, int optionCount, String stem, String answerRaw) {
        String t = raw == null ? "" : raw.trim().toLowerCase();
        if (!t.isEmpty()) {
            if (t.contains("多选") || t.contains("多项") || t.equals("multi")) return "MULTI";
            if (t.contains("单选") || t.contains("单项") || t.equals("single")) return "SINGLE";
            if (t.contains("判断") || t.equals("judge") || t.equals("tf")) return "JUDGE";
            if (t.contains("填空") || t.equals("blank")) return "BLANK";
            if (t.contains("简答") || t.contains("问答") || t.contains("论述")
                    || t.equals("essay") || t.contains("主观")) return "ESSAY";
        }
        // 无显式题型时按形态推断
        if (optionCount >= 2) {
            return countLetters(answerRaw) >= 2 ? "MULTI" : "SINGLE";
        }
        String a = answerRaw == null ? "" : answerRaw.trim();
        if (a.matches("^(对|错|正确|错误|是|否|T|F|t|f|√|×|true|false)$")) {
            return "JUDGE";
        }
        if (stem != null && (stem.contains("___") || stem.contains("（ ）") || stem.contains("( )"))) {
            return "BLANK";
        }
        return "ESSAY";
    }

    // ---------------------------------------------------------------
    // 选项
    // ----------------------------------------------------------------
    public static List<Map<String, Object>> buildOptions(Map<String, String> rawOptions, String answerRaw) {
        Set<String> keys = parseLetterKeys(answerRaw);
        List<Map<String, Object>> list = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            String key = String.valueOf((char) ('A' + i));
            String content = rawOptions.get(key);
            if (content == null || content.isBlank()) {
                continue;
            }
            Map<String, Object> o = new LinkedHashMap<>();
            o.put("key", key);
            o.put("content", content.trim());
            o.put("correct", keys.contains(key));
            list.add(o);
        }
        return list;
    }

    public static Set<String> parseLetterKeys(String raw) {
        Set<String> keys = new LinkedHashSet<>();
        if (raw == null) {
            return keys;
        }
        Matcher m = LETTER.matcher(raw.toUpperCase());
        while (m.find()) {
            keys.add(m.group());
        }
        return keys;
    }

    private static int countLetters(String raw) {
        return parseLetterKeys(raw).size();
    }

    // ---------------------------------------------------------------
    // 答案
    // ----------------------------------------------------------------
    public static Map<String, Object> parseAnswer(String type, String answerRaw, String pointsRaw) {
        Map<String, Object> ans = new LinkedHashMap<>();
        String raw = answerRaw == null ? "" : answerRaw.trim();
        switch (type) {
            case "SINGLE" -> ans.put("keys", new ArrayList<>(parseLetterKeys(raw)));
            case "MULTI" -> ans.put("keys", new ArrayList<>(parseLetterKeys(raw)));
            case "JUDGE" -> ans.put("keys", List.of(toJudge(raw) ? "T" : "F"));
            case "BLANK" -> {
                List<List<String>> blanks = new ArrayList<>();
                for (String part : raw.split("[;；]")) {
                    if (part.isBlank()) {
                        continue;
                    }
                    List<String> aliases = new ArrayList<>();
                    for (String a : part.split("[|｜/／]")) {
                        if (!a.isBlank()) {
                            aliases.add(a.trim());
                        }
                    }
                    if (!aliases.isEmpty()) {
                        blanks.add(aliases);
                    }
                }
                ans.put("blanks", blanks);
            }
            default -> {
                ans.put("reference", raw);
                List<Map<String, Object>> points = new ArrayList<>();
                String src = pointsRaw == null || pointsRaw.isBlank() ? "" : pointsRaw;
                for (String line : src.split("[\\n；;]")) {
                    String text = line.trim();
                    if (text.isEmpty()) {
                        continue;
                    }
                    Map<String, Object> p = new LinkedHashMap<>();
                    p.put("text", text);
                    p.put("score", 0);
                    points.add(p);
                }
                ans.put("points", points);
            }
        }
        return ans;
    }

    private static boolean toJudge(String raw) {
        String v = raw.trim().toLowerCase();
        return v.equals("对") || v.equals("正确") || v.equals("是") || v.equals("t")
                || v.equals("true") || v.equals("√") || v.equals("y") || v.equals("yes");
    }

    // ---------------------------------------------------------------
    // 校验：把问题标出来，但不擅自改内容
    // ----------------------------------------------------------------
    @SuppressWarnings("unchecked")
    public static void validate(ParsedQuestion q) {
        if (q.stem == null || q.stem.isBlank()) {
            q.error("题干为空");
            return;
        }
        if (q.score == null || q.score.compareTo(BigDecimal.ZERO) <= 0) {
            // 解析阶段就把默认分值定下来，让校对台看到的分值 = 实际入库的分值
            q.score = switch (q.type == null ? "" : q.type) {
                case "ESSAY" -> BigDecimal.TEN;
                case "MULTI" -> BigDecimal.valueOf(3);
                default -> BigDecimal.valueOf(2);
            };
        }
        switch (q.type) {
            case "SINGLE", "MULTI" -> {
                if (q.options.size() < 2) {
                    q.error("选择题少于 2 个选项");
                    return;
                }
                long correct = q.options.stream()
                        .filter(o -> Boolean.TRUE.equals(o.get("correct"))).count();
                if (correct == 0) {
                    q.issue("没有标记正确答案");
                } else if ("SINGLE".equals(q.type) && correct > 1) {
                    q.issue("单选题标了 " + correct + " 个正确答案，已按多选题处理");
                    q.type = "MULTI";
                } else if ("MULTI".equals(q.type) && correct < 2) {
                    q.issue("多选题只有 1 个正确答案");
                }
            }
            case "JUDGE" -> {
                if (q.options.isEmpty()) {
                    q.options = new ArrayList<>(List.of(
                            Map.of("key", "T", "content", "正确", "correct", true),
                            Map.of("key", "F", "content", "错误", "correct", false)));
                }
            }
            case "BLANK" -> {
                Object blanks = q.answer.get("blanks");
                if (!(blanks instanceof List<?> l) || l.isEmpty()) {
                    q.error("填空题没有答案");
                }
            }
            case "ESSAY" -> {
                Object ref = q.answer.get("reference");
                if (ref == null || String.valueOf(ref).isBlank()) {
                    q.issue("简答题缺少参考答案");
                }
            }
            default -> q.error("未知题型");
        }
    }

    /** 校验后按答案回填选项的 correct 标记（判断题除外） */
    public static void syncCorrectFlags(ParsedQuestion q) {
        if (!"SINGLE".equals(q.type) && !"MULTI".equals(q.type)) {
            return;
        }
        Object keys = q.answer.get("keys");
        Set<String> set = new LinkedHashSet<>();
        if (keys instanceof List<?> l) {
            for (Object k : l) {
                set.add(String.valueOf(k));
            }
        }
        for (Map<String, Object> o : q.options) {
            o.put("correct", set.contains(String.valueOf(o.get("key"))));
        }
    }
}
