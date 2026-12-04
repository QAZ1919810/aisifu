package com.aisifu.service.imports;

import java.util.*;

/**
 * CSV 解析：逗号分隔、支持双引号包裹与转义。
 * 只做题库导入够用的部分，不做完整的 RFC4180（不支持多行单元格）。
 */
public final class CsvImportParser {

    private CsvImportParser() {
    }

    public static List<List<String>> rows(String text) {
        List<List<String>> out = new ArrayList<>();
        for (String line : text.replace("\r\n", "\n").replace("\r", "\n").split("\n")) {
            if (line.isBlank()) {
                continue;
            }
            out.add(split(line));
        }
        return out;
    }

    private static List<String> split(String line) {
        List<String> cells = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < line.length() && line.charAt(i + 1) == '"') {
                        cur.append('"');
                        i++;
                    } else {
                        quoted = false;
                    }
                } else {
                    cur.append(c);
                }
            } else if (c == '"') {
                quoted = true;
            } else if (c == ',' || c == '\t') {
                cells.add(cur.toString().trim());
                cur.setLength(0);
            } else {
                cur.append(c);
            }
        }
        cells.add(cur.toString().trim());
        return cells;
    }
}
