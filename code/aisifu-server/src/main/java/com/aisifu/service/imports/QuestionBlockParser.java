package com.aisifu.service.imports;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 「一道题」的块内解析：把一组文本行解析成题目。
 *
 * 纯文本、Word、以后可能的 PDF 都共用这一份规则——
 * 差异只在"怎么把文档切成块"，切完之后大家都走这里，避免同一条规则实现三遍。
 */
public final class QuestionBlockParser {

    public static final Pattern OPTION =
            Pattern.compile("^\\s*([A-Ha-h])\\s*[.、)．]\\s*(.+)$");

    public static final Pattern META = Pattern.compile(
            "^\\s*(答案|正确答案|参考答案|解析|答案解析|知识点|章节|难度|分值|分数|题型|采分点|评分点)\\s*[:：]?\\s*(.*)$");

    private QuestionBlockParser() {
    }

    public static ParsedQuestion parse(List<String> lines, int no) {
        ParsedQuestion q = new ParsedQuestion();
        q.index = no;

        StringBuilder stem = new StringBuilder();
        Map<String, String> options = new LinkedHashMap<>();
        String answer = null;
        String points = null;
        String analysis = null;
        String kp = null;
        String typeRaw = null;
        String difficulty = null;
        String score = null;

        String currentOption = null;

        for (String line : lines) {
            String t = line == null ? "" : line.trim();
            if (t.isEmpty()) {
                continue;
            }
            Matcher meta = META.matcher(t);
            if (meta.matches()) {
                String k = meta.group(1);
                String v = meta.group(2) == null ? "" : meta.group(2).trim();
                switch (k) {
                    case "答案", "正确答案", "参考答案" -> answer = v;
                    case "解析", "答案解析" -> analysis = v;
                    case "知识点", "章节" -> kp = v;
                    case "难度" -> difficulty = v;
                    case "分值", "分数" -> score = v;
                    case "题型" -> typeRaw = v;
                    case "采分点", "评分点" -> points = v;
                    default -> {
                    }
                }
                currentOption = null;
                continue;
            }
            Matcher om = OPTION.matcher(t);
            if (om.matches()) {
                currentOption = om.group(1).toUpperCase();
                options.put(currentOption, om.group(2).trim());
                continue;
            }
            // 选项的续行（Word 里换行常被拆成独立段落）
            if (currentOption != null) {
                options.put(currentOption, options.get(currentOption) + " " + t);
                continue;
            }
            stem.append(stem.length() > 0 ? "\n" : "").append(t);
        }

        q.stem = stem.toString().trim();
        q.type = QuestionRules.normalizeType(typeRaw, options.size(), q.stem, answer);
        q.options = "JUDGE".equals(q.type) ? new ArrayList<>()
                : QuestionRules.buildOptions(options, answer);
        q.answer = QuestionRules.parseAnswer(q.type, answer, points);
        q.analysis = analysis;
        q.kpName = kp;
        q.difficulty = clampInt(difficulty, 3, 1, 5);
        if (score != null) {
            try {
                q.score = new java.math.BigDecimal(score.replaceAll("[^0-9.]", ""));
            } catch (Exception ignored) {
            }
        }
        QuestionRules.syncCorrectFlags(q);
        return q;
    }

    private static int clampInt(String raw, int def, int min, int max) {
        if (raw == null) {
            return def;
        }
        try {
            int v = Integer.parseInt(raw.replaceAll("[^0-9]", ""));
            return Math.max(min, Math.min(max, v));
        } catch (Exception e) {
            return def;
        }
    }
}
