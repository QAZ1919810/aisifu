package com.aisifu.service.llm;

import com.aisifu.common.BizException;
import com.aisifu.entity.AiGeneratedDoc;
import com.aisifu.mapper.AiGeneratedDocMapper;
import com.aisifu.service.LearningStatusService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

/**
 * 学习报告生成：统计层取数 → 模型归纳 → 结构化校验 → 落库。
 * 失败不扣配额（BR-32）。
 */
@Slf4j
@Service
public class ReportService {

    private static final ObjectMapper M = new ObjectMapper();
    private static final int DAILY_QUOTA = 10;

    @Autowired
    private AiGeneratedDocMapper docMapper;
    @Autowired
    private LearningStatusService learningStatusService;
    @Autowired
    private LlmClient llmClient;
    @Autowired
    private AiKeyService aiKeyService;

    @Transactional
    public Map<String, Object> generate(Long userId, String mode, Long bankId) {
        int used = todayCount(userId, mode);
        if (used >= DAILY_QUOTA) {
            throw new BizException(4010, "今天的 AI 分析次数已用完（" + DAILY_QUOTA + " 次），明天再来");
        }

        Map<String, Object> today = learningStatusService.status(userId, mode, "TODAY", bankId);
        Map<String, Object> week = learningStatusService.status(userId, mode, "WEEK", bankId);
        Map<String, Object> all = learningStatusService.status(userId, mode, "ALL", bankId);

        if (num(today.get("summary"), "questions") == 0 && num(week.get("summary"), "questions") == 0) {
            throw new BizException(4011, "还没有作答记录，先刷几道题再来分析");
        }

        Map<String, Object> charts = chartsOf(week, all);
        String dataJson = buildPayload(today, week, all, charts);
        LlmClient.Credentials cred = aiKeyService.credentialsFor(userId);

        LlmClient.Reply reply = llmClient.chat(cred, PromptTemplates.reportSystem(),
                PromptTemplates.reportUser(dataJson));

        JsonNode root = parseJson(reply.content());
        ObjectNode normalized = normalize(root);
        // 图表快照：报告是"当时的样子"，所以连图数据一起存，之后数据变了也不影响回看
        normalized.set("charts", M.valueToTree(charts));
        // 记录建议练习所属题库，便于前端一键组卷时自动加载
        Object practiceBank = firstBankId(today);
        if (practiceBank != null) {
            ((ObjectNode) normalized.path("practice")).put("bankId", String.valueOf(practiceBank));
        }
        // 报告作用域：全部题库 or 某一套
        if (bankId != null) {
            ObjectNode bank = M.createObjectNode();
            bank.put("id", bankId);
            bank.put("name", String.valueOf(week.get("bankName")));
            normalized.set("bank", bank);
        }

        String markdown = toMarkdown(normalized);
        AiGeneratedDoc doc = new AiGeneratedDoc();
        doc.setUserId(userId);
        doc.setMode(mode);
        doc.setDocType("REPORT");
        doc.setTitle((bankId != null && week.get("bankName") != null
                ? week.get("bankName") + " · 学习报告 "
                : "学习报告 ") + LocalDate.now());
        doc.setContent(markdown);
        doc.setSourceJson(normalized.toString());
        doc.setStatus("PUBLISHED");
        doc.setTokens(reply.tokensIn() + reply.tokensOut());
        doc.setCreatedAt(LocalDateTime.now());
        doc.setDeleted(0);
        docMapper.insert(doc);

        Map<String, Object> out = view(doc);
        out.put("latencyMs", reply.latencyMs());
        out.put("quotaUsed", used + 1);
        out.put("quotaTotal", DAILY_QUOTA);
        return out;
    }

    public Map<String, Object> latest(Long userId, String mode) {
        AiGeneratedDoc doc = docMapper.selectOne(Wrappers.<AiGeneratedDoc>lambdaQuery()
                .eq(AiGeneratedDoc::getUserId, userId)
                .eq(AiGeneratedDoc::getMode, mode)
                .eq(AiGeneratedDoc::getDocType, "REPORT")
                .orderByDesc(AiGeneratedDoc::getId)
                .last("LIMIT 1"));
        return doc == null ? null : view(doc);
    }

    /** 报告历史：分页列表，行内带摘要与规模信息，正文不下发（详情再取） */
    public Map<String, Object> list(Long userId, String mode, int page, int size) {
        int p = Math.max(1, page);
        int s = Math.min(50, Math.max(5, size));
        Long total = docMapper.selectCount(reportQuery(userId, mode));
        List<AiGeneratedDoc> docs = docMapper.selectList(reportQuery(userId, mode)
                .orderByDesc(AiGeneratedDoc::getId)
                // 分页交给数据库；count 与 list 用两个 wrapper，避免 LIMIT 混进 COUNT（P-31）
                .last("LIMIT " + ((p - 1) * s) + "," + s));

        List<Map<String, Object>> rows = new ArrayList<>();
        for (AiGeneratedDoc doc : docs) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", doc.getId());
            m.put("title", doc.getTitle());
            m.put("createdAt", doc.getCreatedAt());
            m.put("tokens", doc.getTokens());
            JsonNode data = null;
            try {
                data = doc.getSourceJson() == null ? null : M.readTree(doc.getSourceJson());
            } catch (Exception ignored) {
            }
            if (data != null) {
                String summary = data.path("summary").asText("");
                m.put("summary", cut(summary, 120));
                m.put("weakCount", data.path("weaknesses").size());
                m.put("suggestionCount", data.path("suggestions").size());
                m.put("chartCount", data.path("charts").size());
                m.put("typeRange", data.path("charts").path("typeRange").asText(""));
                m.put("bankName", data.path("bank").path("name").asText(""));
                m.put("hasPractice", !data.path("practice").path("kps").isEmpty());
            } else {
                m.put("summary", "");
                m.put("weakCount", 0);
                m.put("suggestionCount", 0);
                m.put("chartCount", 0);
                m.put("typeRange", "");
                m.put("hasPractice", false);
            }
            rows.add(m);
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("total", total == null ? 0 : total);
        data.put("page", p);
        data.put("size", s);
        data.put("rows", rows);
        return data;
    }

    @Transactional
    public void delete(Long userId, Long id) {
        AiGeneratedDoc doc = docMapper.selectById(id);
        if (doc == null || !Objects.equals(doc.getUserId(), userId)) {
            throw new BizException(404, "报告不存在");
        }
        if (!"REPORT".equals(doc.getDocType())) {
            throw new BizException("只能删除学习报告");
        }
        docMapper.deleteById(id);
    }

    private LambdaQueryWrapper<AiGeneratedDoc> reportQuery(Long userId, String mode) {
        return Wrappers.<AiGeneratedDoc>lambdaQuery()
                .eq(AiGeneratedDoc::getUserId, userId)
                .eq(AiGeneratedDoc::getMode, mode)
                .eq(AiGeneratedDoc::getDocType, "REPORT");
    }

    public Map<String, Object> get(Long userId, Long id) {
        AiGeneratedDoc doc = docMapper.selectById(id);
        if (doc == null || !Objects.equals(doc.getUserId(), userId)) {
            throw new BizException(404, "报告不存在");
        }
        return view(doc);
    }

    // ---------------------------------------------------------------
    private String buildPayload(Map<String, Object> today, Map<String, Object> week,
                                Map<String, Object> all, Map<String, Object> charts) {
        try {
            ObjectNode root = M.createObjectNode();
            root.put("题库", today.get("bankName") == null ? "全部题库" : String.valueOf(today.get("bankName")));
            root.set("今日", M.valueToTree(today.get("summary")));
            root.set("本周", M.valueToTree(week.get("summary")));
            root.set("累计", M.valueToTree(all.get("summary")));
            root.set("掌握度分布", M.valueToTree(today.get("mastery")));
            root.set("薄弱知识点", M.valueToTree(today.get("painPoints")));
            root.set("已掌握知识点", M.valueToTree(today.get("strengths")));
            root.set("未测知识点", M.valueToTree(today.get("untested")));

            // 图表数据：给模型"图上能看到的东西"，让它引用而不是自己编
            root.set("知识点掌握度（雷达图）", radarForPrompt(charts));
            root.set("近14天趋势（折线图）", trendForPrompt(charts));
            root.set("题型分布（" + charts.get("typeRange") + "）", typeDistForPrompt(charts));
            return M.writerWithDefaultPrettyPrinter().writeValueAsString(root);
        } catch (Exception e) {
            throw new BizException(500, "组装分析数据失败");
        }
    }

    /** 图表快照：雷达用累计（掌握度本身是快照），趋势固定 14 天，题型分布优先本周 */
    private Map<String, Object> chartsOf(Map<String, Object> week, Map<String, Object> all) {
        Map<String, Object> c = new LinkedHashMap<>();
        boolean weekHasData = num(week.get("summary"), "questions") > 0;
        Map<String, Object> src = weekHasData ? week : all;
        c.put("radar", all.get("radar"));
        c.put("trend", all.get("trend"));
        c.put("typeDist", src.get("typeDist"));
        c.put("typeRange", weekHasData ? "本周" : "全部");
        return c;
    }

    @SuppressWarnings("unchecked")
    private ArrayNode radarForPrompt(Map<String, Object> charts) {
        ArrayNode arr = M.createArrayNode();
        Object list = charts.get("radar");
        if (list instanceof List<?> l) {
            for (Object o : l) {
                if (o instanceof Map<?, ?> m) {
                    ObjectNode n = arr.addObject();
                    n.put("知识点", String.valueOf(m.get("name")));
                    n.put("掌握度", m.get("p") == null ? null : ((Number) m.get("p")).doubleValue());
                    n.put("题量", m.get("answered") == null ? 0 : ((Number) m.get("answered")).intValue());
                    n.put("状态", stateCn(String.valueOf(m.get("state"))));
                }
            }
        }
        return arr;
    }

    @SuppressWarnings("unchecked")
    private ObjectNode trendForPrompt(Map<String, Object> charts) {
        ObjectNode node = M.createObjectNode();
        ArrayNode days = node.putArray("每日");
        int withData = 0;
        Object list = charts.get("trend");
        if (list instanceof List<?> l) {
            for (Object o : l) {
                if (!(o instanceof Map<?, ?> m)) {
                    continue;
                }
                int q = m.get("questions") == null ? 0 : ((Number) m.get("questions")).intValue();
                if (q == 0) {
                    continue;
                }
                withData++;
                ObjectNode n = days.addObject();
                n.put("日期", String.valueOf(m.get("date")));
                n.put("题量", q);
                n.put("正确率", m.get("accuracy") == null ? null : ((Number) m.get("accuracy")).doubleValue());
            }
        }
        node.put("有作答天数", withData);
        return node;
    }

    @SuppressWarnings("unchecked")
    private ArrayNode typeDistForPrompt(Map<String, Object> charts) {
        ArrayNode arr = M.createArrayNode();
        Object list = charts.get("typeDist");
        if (list instanceof List<?> l) {
            for (Object o : l) {
                if (o instanceof Map<?, ?> m) {
                    ObjectNode n = arr.addObject();
                    n.put("题型", typeCn(String.valueOf(m.get("type"))));
                    n.put("作答", m.get("total") == null ? 0 : ((Number) m.get("total")).intValue());
                    n.put("已评分", m.get("graded") == null ? 0 : ((Number) m.get("graded")).intValue());
                    n.put("正确率", m.get("accuracy") == null ? null : ((Number) m.get("accuracy")).doubleValue());
                }
            }
        }
        return arr;
    }

    private static String typeCn(String type) {
        return switch (type) {
            case "SINGLE" -> "单选";
            case "MULTI" -> "多选";
            case "JUDGE" -> "判断";
            case "BLANK" -> "填空";
            case "ESSAY" -> "简答";
            default -> type;
        };
    }

    private static String stateCn(String state) {
        return switch (state == null ? "" : state) {
            case "MASTERED" -> "已掌握";
            case "LEARNING" -> "复习中";
            case "WEAK" -> "薄弱";
            default -> "未测";
        };
    }

    private JsonNode parseJson(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new BizException(4012, "模型没有返回内容，请重试");
        }
        String text = raw.trim();
        // 容忍模型加了 ```json 包裹
        if (text.startsWith("```")) {
            int first = text.indexOf('\n');
            int last = text.lastIndexOf("```");
            if (first > 0 && last > first) {
                text = text.substring(first + 1, last).trim();
            }
        }
        int s = text.indexOf('{');
        int e = text.lastIndexOf('}');
        if (s < 0 || e <= s) {
            throw new BizException(4013, "模型返回格式异常，请重试一次");
        }
        try {
            return M.readTree(text.substring(s, e + 1));
        } catch (Exception ex) {
            throw new BizException(4013, "模型返回的不是合法 JSON，请重试一次");
        }
    }

    /** 兜底：字段缺失就补空，长度超限就截断，绝不让脏数据落库 */
    private ObjectNode normalize(JsonNode root) {
        ObjectNode out = M.createObjectNode();
        out.put("summary", cut(root.path("summary").asText(""), 200));
        out.set("chartNotes", chartNotes(root.path("chartNotes")));
        out.set("strengths", array(root.path("strengths"), new String[]{"name", "evidence"}, 3));
        out.set("weaknesses", array(root.path("weaknesses"), new String[]{"name", "evidence", "advice"}, 3));
        out.set("suggestions", array(root.path("suggestions"), new String[]{"action"}, 4));

        JsonNode p = root.path("practice");
        ObjectNode practice = M.createObjectNode();
        ArrayNode kps = M.createArrayNode();
        for (JsonNode k : p.path("kps")) {
            String name = k.asText("").trim();
            if (!name.isEmpty() && kps.size() < 3) {
                kps.add(cut(name, 40));
            }
        }
        practice.set("kps", kps);
        practice.put("count", clamp(p.path("count").asInt(8), 5, 20));
        practice.put("difficulty", clamp(p.path("difficulty").asInt(3), 1, 5));
        out.set("practice", practice);
        return out;
    }

    /** 图上结论：只保留 text + source，source 非法就降级为 type，避免前端要处理杂值 */
    private ArrayNode chartNotes(JsonNode node) {
        ArrayNode arr = M.createArrayNode();
        if (!node.isArray()) {
            return arr;
        }
        for (JsonNode item : node) {
            if (arr.size() >= 3) {
                break;
            }
            String text = cut(item.path("text").asText(""), 120);
            if (text.isBlank()) {
                continue;
            }
            String source = item.path("source").asText("type").trim().toLowerCase();
            if (!source.equals("radar") && !source.equals("trend") && !source.equals("type")) {
                source = "type";
            }
            ObjectNode o = arr.addObject();
            o.put("text", text);
            o.put("source", source);
        }
        return arr;
    }

    private ArrayNode array(JsonNode node, String[] fields, int max) {
        ArrayNode arr = M.createArrayNode();
        if (!node.isArray()) {
            return arr;
        }
        for (JsonNode item : node) {
            if (arr.size() >= max) {
                break;
            }
            ObjectNode o = M.createObjectNode();
            for (String f : fields) {
                o.put(f, cut(item.path(f).asText(""), 160));
            }
            if (!o.path(fields[0]).asText().isBlank()) {
                arr.add(o);
            }
        }
        return arr;
    }

    private String toMarkdown(ObjectNode n) {
        StringBuilder sb = new StringBuilder();
        sb.append("## 现状\n\n").append(n.path("summary").asText()).append("\n\n");
        if (!n.path("chartNotes").isEmpty()) {
            sb.append("## 图上读到的\n\n");
            for (JsonNode c : n.path("chartNotes")) {
                String tag = switch (c.path("source").asText("")) {
                    case "radar" -> "雷达";
                    case "trend" -> "趋势";
                    default -> "题型";
                };
                sb.append("- 【").append(tag).append("】")
                        .append(c.path("text").asText()).append('\n');
            }
            sb.append('\n');
        }
        sb.append("## 优点\n\n");
        for (JsonNode s : n.path("strengths")) {
            sb.append("- **").append(s.path("name").asText()).append("**：")
                    .append(s.path("evidence").asText()).append('\n');
        }
        if (n.path("strengths").isEmpty()) {
            sb.append("- 暂无稳定掌握的知识点\n");
        }
        sb.append("\n## 需要补的\n\n");
        for (JsonNode w : n.path("weaknesses")) {
            sb.append("- **").append(w.path("name").asText()).append("**：")
                    .append(w.path("evidence").asText()).append('\n')
                    .append("  - 怎么补：").append(w.path("advice").asText()).append('\n');
        }
        if (n.path("weaknesses").isEmpty()) {
            sb.append("- 暂无明显薄弱项\n");
        }
        sb.append("\n## 下一步\n\n");
        int i = 1;
        for (JsonNode s : n.path("suggestions")) {
            sb.append(i++).append(". ").append(s.path("action").asText());
            if (s.path("count").asInt(0) > 0) {
                sb.append("（约 ").append(s.path("count").asInt()).append(" 题");
                if (s.path("minutes").asInt(0) > 0) {
                    sb.append(" / ").append(s.path("minutes").asInt()).append(" 分钟");
                }
                sb.append("）");
            }
            sb.append('\n');
        }
        return sb.toString();
    }

    private Map<String, Object> view(AiGeneratedDoc doc) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", doc.getId());
        m.put("title", doc.getTitle());
        m.put("createdAt", doc.getCreatedAt());
        m.put("tokens", doc.getTokens());
        m.put("markdown", doc.getContent());
        try {
            m.put("data", M.readTree(doc.getSourceJson()));
        } catch (Exception e) {
            m.put("data", null);
        }
        return m;
    }

    private Object firstBankId(Map<String, Object> today) {
        Object pains = today.get("painPoints");
        if (pains instanceof List<?> list && !list.isEmpty()) {
            Object first = list.get(0);
            if (first instanceof Map<?, ?> m) {
                return m.get("bankId");
            }
        }
        return null;
    }

    private int todayCount(Long userId, String mode) {
        // 用数据库时钟判断"今天"，避免 JVM 时区与 MySQL 不一致
        Long c = docMapper.selectCount(Wrappers.<AiGeneratedDoc>lambdaQuery()
                .eq(AiGeneratedDoc::getUserId, userId)
                .eq(AiGeneratedDoc::getMode, mode)
                .eq(AiGeneratedDoc::getDocType, "REPORT")
                .apply("created_at >= CURDATE()"));
        return c == null ? 0 : c.intValue();
    }

    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    private static String cut(String s, int max) {
        if (s == null) {
            return "";
        }
        String t = s.replace("\n", " ").trim();
        return t.length() <= max ? t : t.substring(0, max) + "…";
    }

    private static long num(Object block, String key) {
        if (!(block instanceof Map<?, ?> map)) {
            return 0;
        }
        Object v = map.get(key);
        if (v instanceof Number n) {
            return n.longValue();
        }
        return 0;
    }
}
