package com.aisifu.service.imports;

import org.apache.poi.xwpf.usermodel.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Word（.docx）题库解析。
 *
 * 比纯文本多拿到的三个信号，正是切块准的原因：
 *   1) **样式**：Heading 1/2 是小节标题，天然是题组边界；
 *   2) **自动编号**：题目若用 Word 编号（而不是手打"1."），正文里没有数字，
 *      纯文本解析会整篇当一段；这里能拿到 numId / ilvl，自己补出题号；
 *   3) **缩进**：选项通常比题干缩进更深，能辅助判断"这行是不是选项"。
 *
 * 切完块后交给 {@link QuestionBlockParser}，与纯文本共用同一套块内规则。
 */
public final class DocxImportParser {

    private static final Pattern Q_START =
            Pattern.compile("^\\s*[（(]?(\\d{1,3})\\s*[.、)．]\\s*(.*)$");
    private static final Pattern MATERIAL_HINT =
            Pattern.compile("(阅读|材料|根据以下|根据下面|阅读下列|背景|Passage|下文|短文|案例)");
    private static final Pattern MATERIAL_RANGE =
            Pattern.compile("(\\d{1,3})\\s*[-~—～至]\\s*(\\d{1,3})\\s*[题小]");
    private static final Pattern HEADING_TEXT =
            Pattern.compile("^([一二三四五六七八九十]+\\s*[、.．]|第\\s*[一二三四五六七八九十\\d]+\\s*[章节课部分]|[（(][一二三四五六七八九十]+[）)].*)$");

    private DocxImportParser() {
    }

    public static List<ParsedQuestion> parse(MultipartFile file) {
        try (InputStream in = file.getInputStream()) {
            return parse(in);
        } catch (Exception e) {
            throw new IllegalArgumentException("Word 解析失败：" + e.getMessage(), e);
        }
    }

    public static List<ParsedQuestion> parse(InputStream in) {
        try (XWPFDocument doc = new XWPFDocument(in)) {
            Collector c = new Collector();
            for (IBodyElement el : doc.getBodyElements()) {
                if (el instanceof XWPFParagraph p) {
                    c.feedParagraph(p);
                } else if (el instanceof XWPFTable t) {
                    for (XWPFTableRow row : t.getRows()) {
                        for (XWPFTableCell cell : row.getTableCells()) {
                            for (XWPFParagraph p : cell.getParagraphs()) {
                                c.feedParagraph(p);
                            }
                        }
                    }
                }
            }
            return c.finish();
        } catch (Exception e) {
            throw new IllegalArgumentException("Word 解析失败：" + e.getMessage(), e);
        }
    }

    /** 收集段落、按块归属，最后统一交给 QuestionBlockParser */
    private static class Collector {

        private final List<ParsedQuestion> out = new ArrayList<>();
        private List<String> block = null;
        private int blockNo = 0;
        private int seq = 0;

        private String material = null;
        private StringBuilder materialBuf = null;
        private String materialTitle = null;
        private int rangeFrom = -1;
        private int rangeTo = -1;
        private boolean gap = false;

        private final Map<Integer, Integer> numCounter = new HashMap<>();
        private final Map<Integer, Integer> numMinIlvl = new HashMap<>();

        void feedParagraph(XWPFParagraph p) {
            String text = p.getText() == null ? "" : p.getText().trim();
            String style = styleId(p);
            boolean numbered = p.getNumID() != null;
            int ilvl = p.getNumIlvl() == null ? 0 : p.getNumIlvl().intValue();

            if (text.isEmpty()) {
                // 空段落只作为分隔，不切块：Word 里题目之间常有一个空行
                return;
            }

            if (isHeadingStyle(style) || HEADING_TEXT.matcher(text).matches()) {
                flushBlock();
                flushMaterial();
                gap = true;
                return;
            }

            boolean materialLike = isMaterialText(text);
            if (materialLike && block == null) {
                if (materialBuf == null) {
                    materialBuf = new StringBuilder();
                    materialTitle = text.length() > 24 ? text.substring(0, 24) : text;
                } else {
                    materialBuf.append("\n");
                }
                materialBuf.append(text);
                return;
            }

            if (numbered) {
                int minIlvl = numMinIlvl.computeIfAbsent(p.getNumID().intValue(), k -> ilvl);
                if (ilvl > minIlvl) {
                    // 同级编号里的下级（常见于"（1）（2）"的子问）当作续行
                    appendLine(text);
                    return;
                }
            }

            Matcher m = Q_START.matcher(text);
            boolean questionStart = m.matches();
            if (!questionStart && numbered && !QuestionBlockParser.OPTION.matcher(text).matches()
                    && !QuestionBlockParser.META.matcher(text).matches()) {
                questionStart = true;
            }

            if (questionStart) {
                flushBlock();
                settleMaterial();
                block = new ArrayList<>();
                if (m.matches()) {
                    try {
                        blockNo = Integer.parseInt(m.group(1));
                    } catch (NumberFormatException e) {
                        blockNo = ++seq;
                    }
                    String rest = m.group(2);
                    if (rest != null && !rest.isBlank()) {
                        block.add(rest);
                    }
                } else {
                    // 自动编号：正文里没有题号，自己补上（只用于排序，不写进题干）
                    int id = p.getNumID().intValue();
                    int n = numCounter.merge(id, 1, Integer::sum);
                    blockNo = n;
                    block.add(text);
                }
                seq = Math.max(seq, blockNo);
                return;
            }

            appendLine(text);
        }

        private void appendLine(String text) {
            if (block != null) {
                block.add(text);
            } else if (materialBuf != null) {
                materialBuf.append("\n").append(text);
            } else {
                // 文首的标题行之类，忽略但不影响后续
                gap = true;
            }
        }

        private void settleMaterial() {
            if (materialBuf == null) {
                return;
            }
            material = materialBuf.toString().trim();
            materialBuf = null;
            gap = false;
            Matcher rm = MATERIAL_RANGE.matcher(material);
            if (rm.find()) {
                rangeFrom = Integer.parseInt(rm.group(1));
                rangeTo = Integer.parseInt(rm.group(2));
            } else {
                rangeFrom = -1;
                rangeTo = -1;
            }
            if (material.isBlank()) {
                material = null;
            }
        }

        private void flushMaterial() {
            material = null;
            materialBuf = null;
            rangeFrom = -1;
            rangeTo = -1;
        }

        private void flushBlock() {
            if (block == null || block.isEmpty()) {
                block = null;
                return;
            }
            ParsedQuestion q = QuestionBlockParser.parse(block, blockNo);
            q.index = out.size() + 1;
            boolean inRange = rangeFrom > 0
                    ? blockNo >= rangeFrom && blockNo <= rangeTo
                    : !gap;
            if (material != null && inRange) {
                q.material = material;
                q.groupTitle = materialTitle;
            }
            QuestionRules.validate(q);
            out.add(q);
            block = null;
            if (rangeTo > 0 && blockNo >= rangeTo) {
                flushMaterial();
            }
        }

        List<ParsedQuestion> finish() {
            flushBlock();
            return out;
        }

        private boolean isHeadingStyle(String style) {
            if (style == null) {
                return false;
            }
            String s = style.toLowerCase();
            return s.startsWith("heading") || s.equals("title") || s.matches("^[1-9]$");
        }

        private boolean isMaterialText(String text) {
            if (text.startsWith("【材料") || text.startsWith("材料：") || text.startsWith("材料:")
                    || text.startsWith("阅读") || text.startsWith("Passage")) {
                return true;
            }
            return text.length() >= 60 && MATERIAL_HINT.matcher(text).find();
        }

        private String styleId(XWPFParagraph p) {
            try {
                String id = p.getStyle();
                if (id != null) {
                    return id;
                }
                return p.getStyleID();
            } catch (Exception e) {
                return null;
            }
        }
    }
}
