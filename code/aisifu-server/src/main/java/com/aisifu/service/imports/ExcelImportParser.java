package com.aisifu.service.imports;

import org.apache.poi.ss.usermodel.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.math.BigDecimal;
import java.util.*;

/**
 * Excel 题库解析（.xlsx / .xls）。
 *
 * 两种识别方式：
 *   A. 有表头：按列名匹配（题型/题干/选项A~/答案/解析/难度/分值/知识点/材料），列顺序随意；
 *   B. 无表头：按固定位置读（题型, 题干, A, B, C, D, 答案, 解析）。
 *
 * 题组：同一份"材料"列的连续若干行归为一个题组，首行材料即整组材料。
 */
public final class ExcelImportParser {

    private static final Map<String, String> HEADER = new LinkedHashMap<>();

    static {
        alias("type", "题型", "类型", "type", "题目类型");
        alias("stem", "题干", "题目", "问题", "试题", "题干内容", "stem");
        alias("answer", "答案", "正确答案", "参考答案", "answer", "解答");
        alias("analysis", "解析", "答案解析", "试题解析", "说明", "analysis");
        alias("difficulty", "难度", "难度系数", "difficulty", "星级");
        alias("score", "分值", "分数", "满分", "score");
        alias("kp", "知识点", "章节", "考点", "分类", "kp", "所属知识点");
        alias("material", "材料", "阅读材料", "题干材料", "材料内容", "背景", "material");
        alias("groupTitle", "材料标题", "题组", "题组标题", "group");
        alias("points", "采分点", "评分点", "评分细则", "points");
        for (int i = 0; i < 8; i++) {
            String k = String.valueOf((char) ('A' + i));
            alias(k, "选项" + k, k, k + "选项", "option" + k, "选项" + (i + 1));
        }
    }

    /** 表头文字 → 内部字段名；不是表头返回 null */
    public static String resolveHeader(String raw) {
        return raw == null ? null : HEADER.get(raw.trim().toLowerCase());
    }

    /** 无表头时的固定列序 */
    public static Map<Integer, String> positionalColumns() {
        return positional();
    }

    private static void alias(String key, String... names) {
        for (String n : names) {
            HEADER.put(n.toLowerCase(), key);
        }
    }

    private ExcelImportParser() {
    }

    public static List<ParsedQuestion> parse(MultipartFile file) {
        try (InputStream in = file.getInputStream();
             Workbook wb = WorkbookFactory.create(in)) {
            Sheet sheet = wb.getSheetAt(0);
            return parseSheet(sheet);
        } catch (Exception e) {
            throw new IllegalArgumentException("Excel 解析失败：" + e.getMessage(), e);
        }
    }

    private static List<ParsedQuestion> parseSheet(Sheet sheet) {
        DataFormatter fmt = new DataFormatter();
        FormulaEvaluator eval = sheet.getWorkbook().getCreationHelper().createFormulaEvaluator();

        Iterator<Row> it = sheet.iterator();
        if (!it.hasNext()) {
            return List.of();
        }
        Row first = it.next();
        Map<Integer, String> cols = detectHeader(first, fmt, eval);
        boolean hasHeader = !cols.isEmpty();
        if (!hasHeader) {
            cols = positional();
        }

        List<ParsedQuestion> out = new ArrayList<>();
        int idx = 0;
        Row row = hasHeader ? (it.hasNext() ? it.next() : null) : first;
        String lastMaterial = null;
        String lastGroupTitle = null;

        while (row != null) {
            Map<String, String> v = readRow(row, cols, fmt, eval);
            if (isBlankRow(v)) {
                row = it.hasNext() ? it.next() : null;
                continue;
            }
            ParsedQuestion q = fromValues(v, ++idx);
            // 材料列留空时沿用上一行（常见做法：整组只在首行写材料）
            String material = v.get("material");
            if (material == null || material.isBlank()) {
                material = lastMaterial;
            } else {
                lastMaterial = material;
            }
            String groupTitle = v.get("groupTitle");
            if (groupTitle == null || groupTitle.isBlank()) {
                groupTitle = lastGroupTitle;
            } else {
                lastGroupTitle = groupTitle;
            }
            if (material != null && !material.isBlank()) {
                q.material = material;
                q.groupTitle = groupTitle == null || groupTitle.isBlank()
                        ? material.substring(0, Math.min(24, material.length()))
                        : groupTitle;
            }
            QuestionRules.validate(q);
            out.add(q);
            row = it.hasNext() ? it.next() : null;
        }
        return out;
    }

    private static Map<Integer, String> positional() {
        Map<Integer, String> m = new LinkedHashMap<>();
        m.put(0, "type");
        m.put(1, "stem");
        m.put(2, "A");
        m.put(3, "B");
        m.put(4, "C");
        m.put(5, "D");
        m.put(6, "answer");
        m.put(7, "analysis");
        return m;
    }

    private static Map<Integer, String> detectHeader(Row row, DataFormatter fmt, FormulaEvaluator eval) {
        Map<Integer, String> m = new LinkedHashMap<>();
        int matched = 0;
        for (Cell c : row) {
            String text = cellText(c, fmt, eval).trim().toLowerCase();
            if (text.isEmpty()) {
                continue;
            }
            String key = HEADER.get(text);
            if (key != null) {
                m.put(c.getColumnIndex(), key);
                matched++;
            }
        }
        // 至少命中"题干"与另外一列才算表头，避免把数据行当表头
        boolean hasStem = m.containsValue("stem");
        return matched >= 2 && hasStem ? m : Map.of();
    }

    private static Map<String, String> readRow(Row row, Map<Integer, String> cols,
                                               DataFormatter fmt, FormulaEvaluator eval) {
        Map<String, String> v = new LinkedHashMap<>();
        for (Map.Entry<Integer, String> e : cols.entrySet()) {
            Cell c = row.getCell(e.getKey());
            String text = cellText(c, fmt, eval).trim();
            if (!text.isEmpty()) {
                v.put(e.getValue(), text);
            }
        }
        return v;
    }

    private static String cellText(Cell c, DataFormatter fmt, FormulaEvaluator eval) {
        if (c == null) {
            return "";
        }
        try {
            return fmt.formatCellValue(c, eval);
        } catch (Exception e) {
            return fmt.formatCellValue(c);
        }
    }

    private static boolean isBlankRow(Map<String, String> v) {
        return v.get("stem") == null || v.get("stem").isBlank();
    }

    /** 供 CSV 复用：把一行「列名→值」转成候选题目 */
    public static ParsedQuestion fromValues(Map<String, String> v, int idx) {
        ParsedQuestion q = new ParsedQuestion();
        q.index = idx;
        q.stem = v.getOrDefault("stem", "").trim();

        Map<String, String> rawOptions = new LinkedHashMap<>();
        for (int i = 0; i < 8; i++) {
            String k = String.valueOf((char) ('A' + i));
            String content = v.get(k);
            if (content != null && !content.isBlank()) {
                rawOptions.put(k, content);
            }
        }
        String answerRaw = v.get("answer");
        q.type = QuestionRules.normalizeType(v.get("type"), rawOptions.size(), q.stem, answerRaw);
        q.options = "JUDGE".equals(q.type) ? new ArrayList<>()
                : QuestionRules.buildOptions(rawOptions, answerRaw);
        q.answer = QuestionRules.parseAnswer(q.type, answerRaw, v.get("points"));
        q.analysis = v.get("analysis");
        q.kpName = v.get("kp");
        q.difficulty = clampInt(v.get("difficulty"), 3, 1, 5);
        q.score = decimal(v.get("score"));
        QuestionRules.syncCorrectFlags(q);
        return q;
    }

    private static BigDecimal decimal(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return new BigDecimal(raw.replaceAll("[^0-9.]", ""));
        } catch (Exception e) {
            return null;
        }
    }

    private static int clampInt(String raw, int def, int min, int max) {
        if (raw == null || raw.isBlank()) {
            return def;
        }
        try {
            int v = (int) Double.parseDouble(raw.replaceAll("[^0-9.]", ""));
            return Math.max(min, Math.min(max, v));
        } catch (Exception e) {
            return def;
        }
    }
}
