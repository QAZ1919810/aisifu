package com.aisifu.service.imports;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 纯文本 / Markdown 的解析器。
 *
 * 规则：
 *   1) 按**空行**分段；
 *   2) 段以「1.」「1、」「1)」「(1)」开头 → 一道题，段内所有行都归它（选项不会被切走）；
 *   3) 段以「【材料】/材料：/阅读/Passage」开头，或长文本含材料关键词 → 共享材料；
 *   4) 小节标题（一、/第三章/（二））→ 分组边界；
 *   5) 其余段 → 上一题的续行。
 *
 * 块内解析交给 {@link QuestionBlockParser}，与 Word 导入共用同一套规则。
 */
public final class TextImportParser {

    private static final Pattern Q_START =
            Pattern.compile("^\\s*[（(]?(\\d{1,3})\\s*[.、)．]\\s*(.*)$");
    private static final Pattern MATERIAL_HINT =
            Pattern.compile("(阅读|材料|根据以下|根据下面|阅读下列|背景|Passage|下文|短文|案例)");
    /** "回答 1-3 题" / "完成第 1～2 题" 这类范围提示 */
    private static final Pattern MATERIAL_RANGE =
            Pattern.compile("(\\d{1,3})\\s*[-~—～至]\\s*(\\d{1,3})\\s*[题小]");

    private TextImportParser() {
    }

    private static final int TEXT = 0;
    private static final int QUESTION = 1;

    private static class Seg {
        int kind;
        int no;
        List<String> lines = new ArrayList<>();
    }

    public static List<ParsedQuestion> parse(String raw) {
        String text = preprocess(raw);
        List<Seg> segs = split(text);

        List<ParsedQuestion> out = new ArrayList<>();
        String material = null;
        String materialTitle = null;
        int rangeFrom = -1;
        int rangeTo = -1;
        boolean gap = false;
        int idx = 0;

        for (Seg seg : segs) {
            if (seg.kind == TEXT) {
                String body = String.join("\n", seg.lines).trim();
                if (body.isEmpty()) {
                    gap = true;
                    continue;
                }
                if (isMaterial(body)) {
                    material = body;
                    materialTitle = firstLine(body, 24);
                    gap = false;
                    Matcher rm = MATERIAL_RANGE.matcher(body);
                    if (rm.find()) {
                        rangeFrom = Integer.parseInt(rm.group(1));
                        rangeTo = Integer.parseInt(rm.group(2));
                    } else {
                        rangeFrom = -1;
                        rangeTo = -1;
                    }
                } else {
                    gap = true;
                }
                continue;
            }
            ParsedQuestion q = QuestionBlockParser.parse(seg.lines, seg.no);
            q.index = ++idx;
            boolean inRange = rangeFrom > 0
                    ? seg.no >= rangeFrom && seg.no <= rangeTo
                    : !gap;
            if (material != null && inRange) {
                q.material = material;
                q.groupTitle = materialTitle;
            }
            QuestionRules.validate(q);
            out.add(q);
            if (rangeTo > 0 && seg.no >= rangeTo) {
                material = null;
                rangeFrom = -1;
                rangeTo = -1;
            }
        }
        return out;
    }

    // ---------------------------------------------------------------
    private static String preprocess(String raw) {
        if (raw == null) {
            return "";
        }
        String s = raw.replace("\r\n", "\n").replace("\r", "\n").replace("\t", "    ");
        if (s.startsWith("\uFEFF")) {
            s = s.substring(1);
        }
        return s;
    }

    private static List<Seg> split(String text) {
        List<Seg> segs = new ArrayList<>();
        Seg cur = null;
        for (String para : text.split("\\n\\s*\\n")) {
            List<String> lines = new ArrayList<>();
            for (String l : para.split("\\n")) {
                if (!l.isBlank()) {
                    lines.add(l);
                }
            }
            if (lines.isEmpty()) {
                continue;
            }
            String first = lines.get(0).trim();
            Matcher m = Q_START.matcher(first);
            if (m.matches()) {
                if (cur != null) {
                    segs.add(cur);
                }
                cur = new Seg();
                cur.kind = QUESTION;
                cur.no = Integer.parseInt(m.group(1));
                String rest = m.group(2);
                if (rest != null && !rest.isBlank()) {
                    cur.lines.add(rest);
                }
                for (int i = 1; i < lines.size(); i++) {
                    cur.lines.add(lines.get(i));
                }
                continue;
            }
            if (isMaterialParagraph(lines) || isHeading(first)) {
                if (cur != null) {
                    segs.add(cur);
                    cur = null;
                }
                Seg seg = new Seg();
                seg.kind = TEXT;
                seg.lines.addAll(lines);
                segs.add(seg);
                continue;
            }
            if (cur != null && cur.kind == QUESTION) {
                cur.lines.addAll(lines);
            } else {
                Seg seg = new Seg();
                seg.kind = TEXT;
                seg.lines.addAll(lines);
                segs.add(seg);
            }
        }
        if (cur != null) {
            segs.add(cur);
        }
        return segs;
    }

    private static boolean isMaterialParagraph(List<String> lines) {
        String body = String.join("\n", lines).trim();
        if (body.startsWith("【材料") || body.startsWith("材料：") || body.startsWith("材料:")
                || body.startsWith("阅读") || body.startsWith("Passage")) {
            return true;
        }
        return body.length() >= 60 && MATERIAL_HINT.matcher(body).find()
                && !QuestionBlockParser.OPTION.matcher(lines.get(0).trim()).matches()
                && !QuestionBlockParser.META.matcher(lines.get(0).trim()).matches();
    }

    private static boolean isMaterial(String body) {
        if (body == null || body.isBlank()) {
            return false;
        }
        String flat = body.replaceAll("\\s", "");
        if (flat.length() < 40) {
            return flat.contains("材料") && flat.length() >= 8;
        }
        return MATERIAL_HINT.matcher(body).find();
    }

    private static boolean isHeading(String line) {
        String t = line.trim();
        if (t.length() > 30) {
            return false;
        }
        return t.matches("^[一二三四五六七八九十]+\\s*[、.．].*")
                || t.matches("^第\\s*[一二三四五六七八九十\\d]+\\s*[章节课部分].*")
                || t.matches("^[（(]?[一二三四五六七八九十]+[）)]\\s*.*");
    }

    private static String firstLine(String body, int max) {
        for (String l : body.split("\n")) {
            if (!l.isBlank()) {
                return l.length() > max ? l.substring(0, max) : l;
            }
        }
        return "材料";
    }
}
