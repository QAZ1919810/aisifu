package com.aisifu.service.imports;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 导入流水线中的"一条候选题目"。
 * 从任何来源（Excel / 纯文本 / 后续的 Word、PDF）解析出来的中间态，
 * 都先变成这个结构，再进入校对台，最后才落库。
 */
public class ParsedQuestion {

    /** 文档内序号，仅用于展示与定位 */
    public int index;
    public String type;
    public String stem;
    public List<Map<String, Object>> options = new ArrayList<>();
    /** 与 qb_question.answer_json 同构 */
    public Map<String, Object> answer = new LinkedHashMap<>();
    public String analysis;
    public int difficulty = 3;
    public BigDecimal score;
    public String kpName;
    /** 共享材料（题组） */
    public String material;
    public String groupTitle;
    /** OK / NEED_REVIEW / DUP / ERROR */
    public String status = "OK";
    public List<String> issues = new ArrayList<>();
    /** 重复命中时指向库内已有题目 */
    public Long dupOf;

    public void issue(String msg) {
        issues.add(msg);
        if ("OK".equals(status)) {
            status = "NEED_REVIEW";
        }
    }

    public void error(String msg) {
        issues.add(msg);
        status = "ERROR";
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("index", index);
        m.put("type", type);
        m.put("stem", stem);
        m.put("options", options);
        m.put("answer", answer);
        m.put("analysis", analysis);
        m.put("difficulty", difficulty);
        m.put("score", score);
        m.put("kpName", kpName);
        m.put("material", material);
        m.put("groupTitle", groupTitle);
        m.put("status", status);
        m.put("issues", issues);
        m.put("dupOf", dupOf);
        return m;
    }
}
