package com.aisifu.service.llm;

import com.aisifu.common.BizException;
import com.aisifu.entity.Bank;
import com.aisifu.entity.Question;
import com.aisifu.mapper.BankMapper;
import com.aisifu.mapper.QuestionMapper;
import com.aisifu.service.ContentService;
import com.aisifu.service.LearningStatusService;
import com.aisifu.service.imports.QuestionRules;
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
import java.util.*;

/**
 * 针对性出题（AI 生成）。
 *
 * 关键不是"让模型写题"，而是**把不合格的题挡在题库外**：
 *   结构校验（选项数、正确项数量、答案与选项一致）→ 去重（库内 + 本批）→ 才入库。
 * 生成的题统一进「AI 生成题库」，并标注 origin=AI，与用户自建题区分。
 */
@Slf4j
@Service
public class AiQuestionService {

    private static final ObjectMapper M = new ObjectMapper();
    /** AI 生成题统一落在这个题库里，便于用户隔离管理 */
    public static final String AI_BANK_NAME = "AI 生成题库";
    private static final int MAX_COUNT = 10;
    private static final int MAX_AVOID_STEMS = 20;

    @Autowired
    private LlmClient llmClient;
    @Autowired
    private AiKeyService aiKeyService;
    @Autowired
    private ContentService contentService;
    @Autowired
    private BankMapper bankMapper;
    @Autowired
    private QuestionMapper questionMapper;
    @Autowired
    private LearningStatusService learningStatusService;

    @Transactional
    public Map<String, Object> generate(Long userId, String mode, Map<String, Object> req) {
        String type = req.get("type") == null ? "MULTI" : String.valueOf(req.get("type")).toUpperCase();
        if (!List.of("MULTI", "SINGLE", "JUDGE").contains(type)) {
            throw new BizException("暂只支持生成单选 / 多选 / 判断题");
        }
        int count = clamp(intOf(req.get("count"), 6), 1, MAX_COUNT);
        int difficulty = clamp(intOf(req.get("difficulty"), 3), 1, 5);

        List<String> kps = new ArrayList<>();
        Object rawKps = req.get("kpNames");
        if (rawKps instanceof List<?> l) {
            for (Object o : l) {
                String s = String.valueOf(o).trim();
                if (!s.isEmpty() && kps.size() < 5) {
                    kps.add(s);
                }
            }
        }
        // 没指定知识点：用当前最薄弱的知识点，避免"凭空出题"
        if (kps.isEmpty()) {
            Map<String, Object> status = learningStatusService.status(userId, mode, "ALL", null);
            Object pains = status.get("painPoints");
            if (pains instanceof List<?> l) {
                for (Object o : l) {
                    if (o instanceof Map<?, ?> m && m.get("name") != null) {
                        kps.add(String.valueOf(m.get("name")));
                    }
                    if (kps.size() >= 3) {
                        break;
                    }
                }
            }
        }
        if (kps.isEmpty()) {
            throw new BizException(4020, "还没有可出题的知识点，先刷几题或指定知识点");
        }

        Long bankId = resolveAiBank(userId);
        String avoid = existingStems(bankId);

        LlmClient.Credentials cred = aiKeyService.credentialsFor(userId);
        LlmClient.Reply reply = llmClient.chat(cred, PromptTemplates.questionSystem(),
                PromptTemplates.questionUser(typeCn(type), count, difficulty,
                        String.join("、", kps), avoid, strOf(req.get("extra"))));

        JsonNode root = parseJson(reply.content());
        List<ObjectNode> accepted = normalize(root, type, count, difficulty, kps, bankId);

        int created = 0;
        List<Map<String, Object>> items = new ArrayList<>();
        for (ObjectNode q : accepted) {
            try {
                Map<String, Object> body = new LinkedHashMap<>();
                body.put("type", type);
                body.put("stem", q.path("stem").asText());
                body.put("options", M.convertValue(q.path("options"), List.class));
                body.put("answer", Map.of("keys", M.convertValue(q.path("keys"), List.class)));
                body.put("analysis", q.path("analysis").asText(""));
                body.put("difficulty", q.path("difficulty").asInt(difficulty));
                body.put("score", q.path("score").decimalValue());
                body.put("kpIds", List.of());
                Long qid = contentService.createQuestion(userId, bankId, body);

                // 打标记：来源 AI，并记录基于哪个知识点
                Question patch = new Question();
                patch.setId(qid);
                patch.setOrigin("AI");
                patch.setSource("AI 生成·" + q.path("kpName").asText(""));
                questionMapper.updateById(patch);

                created++;
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("questionId", qid);
                item.put("stem", q.path("stem").asText());
                item.put("kpName", q.path("kpName").asText(""));
                items.add(item);
            } catch (Exception e) {
                log.warn("AI 题目入库失败：{}", e.getMessage());
            }
        }

        if (created == 0) {
            throw new BizException(4021, "这轮没有生成可用的题目，请重试一次");
        }

        Bank bank = bankMapper.selectById(bankId);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("bankId", bankId);
        data.put("bankName", bank == null ? AI_BANK_NAME : bank.getName());
        data.put("type", type);
        data.put("created", created);
        data.put("requested", count);
        data.put("questions", items);
        data.put("tokens", reply.tokensIn() + reply.tokensOut());
        data.put("latencyMs", reply.latencyMs());
        return data;
    }

    // ---------------------------------------------------------------
    // 校验：把不合格的题挡在题库外
    // ---------------------------------------------------------------
    private List<ObjectNode> normalize(JsonNode root, String type, int count, int difficulty,
                                       List<String> kps, Long bankId) {
        ArrayNode src = (ArrayNode) root.path("questions");
        if (!src.isArray()) {
            throw new BizException(4022, "模型返回的题目格式不正确，请重试");
        }
        Set<String> seen = new HashSet<>();
        for (Question q : questionMapper.selectList(Wrappers.<Question>lambdaQuery()
                .eq(Question::getBankId, bankId).select(Question::getStemHash))) {
            if (q.getStemHash() != null) {
                seen.add(q.getStemHash());
            }
        }

        List<ObjectNode> out = new ArrayList<>();
        int dropped = 0;
        for (JsonNode item : src) {
            if (out.size() >= count) {
                break;
            }
            String stem = item.path("stem").asText("").trim();
            if (stem.length() < 6 || stem.length() > 400) {
                dropped++;
                continue;
            }
            String hash = QuestionRules.stemHash(stem);
            if (!seen.add(hash)) {
                dropped++;
                continue;
            }

            ObjectNode q = M.createObjectNode();
            q.put("stem", stem);
            q.put("analysis", cut(item.path("analysis").asText(""), 300));
            q.put("difficulty", clamp(item.path("difficulty").asInt(difficulty), 1, 5));
            q.put("score", BigDecimal.valueOf(clamp(item.path("score").asInt(3), 2, 5)));

            String kpName = item.path("kpName").asText("");
            final String candidate = kpName;
            if (kps.stream().noneMatch(k -> k.equals(candidate))) {
                kpName = kps.get(0);
            }
            q.put("kpName", kpName);

            if ("JUDGE".equals(type)) {
                q.set("options", M.createArrayNode());
                q.set("keys", M.createArrayNode().add("T"));
                out.add(q);
                continue;
            }
            // 选择类：选项 + 正确项
            ArrayNode opts = M.createArrayNode();
            ArrayNode keys = M.createArrayNode();
            Set<String> usedKeys = new HashSet<>();
            for (JsonNode o : item.path("options")) {
                String key = o.path("key").asText("").trim().toUpperCase();
                String content = o.path("content").asText("").trim();
                if (key.isEmpty() || content.isEmpty() || !usedKeys.add(key) || opts.size() >= 4) {
                    continue;
                }
                boolean correct = o.path("correct").asBoolean(false);
                ObjectNode opt = opts.addObject();
                opt.put("key", key);
                opt.put("content", cut(content, 200));
                opt.put("correct", correct);
                if (correct) {
                    keys.add(key);
                }
            }
            if (opts.size() < 3) {
                dropped++;
                continue;
            }
            int correctCount = keys.size();
            boolean ok = "MULTI".equals(type) ? (correctCount >= 2 && correctCount <= 3) : correctCount == 1;
            if (!ok) {
                dropped++;
                continue;
            }
            q.set("options", opts);
            q.set("keys", keys);
            out.add(q);
        }

        if (out.isEmpty()) {
            throw new BizException(4021, "模型出的题都没有通过校验，请重试一次");
        }
        log.info("AI 出题：请求 {} 题，通过 {} 题，丢弃 {} 题", count, out.size(), dropped);
        return out;
    }

    private Long resolveAiBank(Long userId) {
        Bank bank = bankMapper.selectOne(Wrappers.<Bank>lambdaQuery()
                .eq(Bank::getOwnerId, userId)
                .eq(Bank::getName, AI_BANK_NAME)
                .eq(Bank::getDeleted, 0)
                .last("LIMIT 1"));
        if (bank != null) {
            return bank.getId();
        }
        return contentService.createBank(userId, AI_BANK_NAME, "AI 生成",
                "由 AI 根据你的薄弱点生成的题目，答案未经人工核验，请谨慎使用。");
    }

    /** 已有题干（取最近的若干条）用于避免重复出题 */
    private String existingStems(Long bankId) {
        List<Question> list = questionMapper.selectList(Wrappers.<Question>lambdaQuery()
                .eq(Question::getBankId, bankId)
                .orderByDesc(Question::getId)
                .last("LIMIT " + MAX_AVOID_STEMS));
        StringBuilder sb = new StringBuilder();
        for (Question q : list) {
            sb.append("- ").append(cut(q.getStem(), 80)).append('\n');
        }
        return sb.toString();
    }

    private JsonNode parseJson(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new BizException(4022, "模型没有返回内容，请重试");
        }
        String text = raw.trim();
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
            throw new BizException(4022, "模型返回的不是有效 JSON，请重试");
        }
        try {
            return M.readTree(text.substring(s, e + 1));
        } catch (Exception ex) {
            throw new BizException(4022, "模型返回的不是有效 JSON，请重试");
        }
    }

    private static String typeCn(String type) {
        return switch (type) {
            case "MULTI" -> "多选";
            case "JUDGE" -> "判断";
            default -> "单选";
        };
    }

    private static int intOf(Object o, int def) {
        if (o instanceof Number n) {
            return n.intValue();
        }
        try {
            return o == null ? def : Integer.parseInt(String.valueOf(o));
        } catch (Exception e) {
            return def;
        }
    }

    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    private static String cut(String s, int max) {
        if (s == null) {
            return "";
        }
        String t = s.replace("\n", " ").trim();
        return t.length() <= max ? t : t.substring(0, max);
    }

    private static String strOf(Object o) {
        return o == null ? null : String.valueOf(o);
    }
}
