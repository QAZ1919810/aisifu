package com.aisifu.service;

import com.aisifu.common.BizException;
import com.aisifu.entity.*;
import com.aisifu.mapper.*;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;

/**
 * 题库与题目的写操作。读走 BankService。
 * 所有写操作先校验归属，避免越权改别人的题库。
 */
@Service
public class ContentService {

    private static final ObjectMapper M = new ObjectMapper();

    @Autowired
    private BankMapper bankMapper;
    @Autowired
    private QuestionMapper questionMapper;
    @Autowired
    private KnowledgePointMapper kpMapper;
    @Autowired
    private BankLoadMapper loadMapper;
    @Autowired
    private BankService bankService;

    // ---------------- 题库 ----------------

    @Transactional
    public Long createBank(Long userId, String name, String subject, String description) {
        return createBank(userId, name, subject, description, null);
    }

    /**
     * 建库后直接加载到刷题区：新建的库就是拿来刷的，省掉"建完再去加载"这一步。
     */
    public Long createBank(Long userId, String name, String subject, String description, String mode) {
        if (name == null || name.isBlank()) {
            throw new BizException("题库名称不能为空");
        }
        Long dup = bankMapper.selectCount(Wrappers.<Bank>lambdaQuery()
                .eq(Bank::getOwnerId, userId).eq(Bank::getName, name.trim()));
        if (dup != null && dup > 0) {
            throw new BizException("你已经有同名题库了");
        }
        Bank b = new Bank();
        b.setOwnerId(userId);
        b.setName(name.trim());
        b.setSubject(subject == null ? "" : subject.trim());
        b.setDescription(description == null ? "" : description.trim());
        b.setIsTemplate(0);
        b.setQuestionCount(0);
        b.setGroupCount(0);
        b.setStatus("PUBLISHED");
        b.setCreatedAt(LocalDateTime.now());
        b.setDeleted(0);
        bankMapper.insert(b);
        if (mode != null) {
            bankService.loadBank(userId, mode, b.getId());
        }
        return b.getId();
    }

    @Transactional
    public void updateBank(Long userId, Long bankId, String name, String subject, String description) {
        Bank bank = bankService.requireManageBank(userId, bankId);
        Bank patch = new Bank();
        patch.setId(bank.getId());
        if (name != null && !name.isBlank()) {
            patch.setName(name.trim());
        }
        patch.setSubject(subject == null ? bank.getSubject() : subject.trim());
        patch.setDescription(description == null ? bank.getDescription() : description.trim());
        bankMapper.updateById(patch);
    }

    @Transactional
    public void deleteBank(Long userId, Long bankId) {
        Bank bank = bankService.requireManageBank(userId, bankId);
        bankMapper.deleteById(bank.getId());
        loadMapper.delete(Wrappers.<BankLoad>lambdaQuery().eq(BankLoad::getBankId, bankId));
        // 题目随题库逻辑删除，保留数据以便追溯
        List<Question> qs = questionMapper.selectList(Wrappers.<Question>lambdaQuery()
                .eq(Question::getBankId, bankId));
        for (Question q : qs) {
            questionMapper.deleteById(q.getId());
        }
    }

    // ---------------- 题目 ----------------

    @Transactional
    public Long createQuestion(Long userId, Long bankId, Map<String, Object> body) {
        bankService.requireManageBank(userId, bankId);
        Question q = new Question();
        applyQuestionBody(q, body);
        q.setBankId(bankId);
        q.setVersion(1);
        q.setStatus("PUBLISHED");
        q.setAnswerCount(0);
        q.setCorrectCount(0);
        q.setOrigin("MANUAL");
        q.setStemHash(com.aisifu.service.imports.QuestionRules.stemHash(q.getStem()));
        q.setCreatedAt(LocalDateTime.now());
        q.setDeleted(0);
        questionMapper.insert(q);
        relinkKps(q.getId(), body.get("kpIds"));
        refreshCount(bankId);
        return q.getId();
    }

    @Transactional
    public void updateQuestion(Long userId, Long questionId, Map<String, Object> body) {
        Question old = questionMapper.selectById(questionId);
        if (old == null) {
            throw new BizException(404, "题目不存在");
        }
        bankService.requireManageBank(userId, old.getBankId());
        Question q = new Question();
        q.setId(questionId);
        applyQuestionBody(q, body);
        q.setStemHash(com.aisifu.service.imports.QuestionRules.stemHash(q.getStem()));
        q.setVersion((old.getVersion() == null ? 1 : old.getVersion()) + 1);
        questionMapper.updateById(q);
        if (body.containsKey("kpIds")) {
            relinkKps(questionId, body.get("kpIds"));
        }
    }

    @Transactional
    public void deleteQuestion(Long userId, Long questionId) {
        Question q = questionMapper.selectById(questionId);
        if (q == null) {
            throw new BizException(404, "题目不存在");
        }
        bankService.requireManageBank(userId, q.getBankId());
        questionMapper.deleteById(questionId);
        refreshCount(q.getBankId());
    }

    /** 读单题（编辑用，含答案） */
    public Map<String, Object> getQuestion(Long userId, Long questionId) {
        Question q = questionMapper.selectById(questionId);
        if (q == null) {
            throw new BizException(404, "题目不存在");
        }
        bankService.requireManageBank(userId, q.getBankId());
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", q.getId());
        m.put("bankId", q.getBankId());
        m.put("type", q.getType());
        m.put("stem", q.getStem());
        m.put("analysis", q.getAnalysis());
        m.put("difficulty", q.getDifficulty());
        m.put("score", q.getScore());
        m.put("kpIds", questionMapper.findKpIds(q.getId()));
        m.put("options", parseJson(q.getOptionsJson()));
        m.put("answer", parseJson(q.getAnswerJson()));
        m.put("status", q.getStatus());
        return m;
    }

    // ---------------- 知识点 ----------------

    @Transactional
    public Long createKp(Long userId, Long bankId, String name, Long parentId) {
        bankService.requireManageBank(userId, bankId);
        if (name == null || name.isBlank()) {
            throw new BizException("知识点名称不能为空");
        }
        int level = 1;
        if (parentId != null && parentId > 0) {
            KnowledgePoint parent = kpMapper.selectById(parentId);
            if (parent == null || !Objects.equals(parent.getBankId(), bankId)) {
                throw new BizException("父知识点不存在");
            }
            level = (parent.getLevel() == null ? 1 : parent.getLevel()) + 1;
            if (level > 4) {
                throw new BizException("知识点最多 4 层");
            }
        }
        KnowledgePoint kp = new KnowledgePoint();
        kp.setBankId(bankId);
        kp.setParentId(parentId == null ? 0L : parentId);
        kp.setName(name.trim());
        kp.setLevel(level);
        kp.setSortNo(0);
        kp.setQuestionCount(0);
        kp.setCreatedAt(LocalDateTime.now());
        kp.setDeleted(0);
        kpMapper.insert(kp);
        return kp.getId();
    }

    // ---------------- 内部 ----------------

    private void applyQuestionBody(Question q, Map<String, Object> body) {
        String type = str(body.get("type"));
        if (type == null || type.isBlank()) {
            throw new BizException("请选择题型");
        }
        String stem = str(body.get("stem"));
        if (stem == null || stem.isBlank()) {
            throw new BizException("题干不能为空");
        }
        q.setType(type);
        q.setStem(stem.trim());
        q.setAnalysis(str(body.get("analysis")));
        q.setDifficulty(intOf(body.get("difficulty"), 3, 1, 5));
        BigDecimal score = decOf(body.get("score"), BigDecimal.valueOf(2));
        q.setScore(score);

        Object options = body.get("options");
        Object answer = body.get("answer");

        if ("JUDGE".equals(type)) {
            q.setOptionsJson("""
                    [{"key":"T","content":"正确","correct":true},{"key":"F","content":"错误","correct":false}]""");
            String k = answer instanceof Map<?, ?> am ? String.valueOf(am.get("keys")) : "";
            boolean isTrue = k.contains("T");
            q.setAnswerJson("{\"keys\":[\"" + (isTrue ? "T" : "F") + "\"]}");
            return;
        }
        if ("BLANK".equals(type) || "ESSAY".equals(type)) {
            q.setOptionsJson(null);
            q.setAnswerJson(toJson(answer));
            if ("ESSAY".equals(type) && q.getScore() == null) {
                q.setScore(BigDecimal.valueOf(8));
            }
            return;
        }
        // 选择题
        if (!(options instanceof List<?> list) || list.size() < 2) {
            throw new BizException("选择题至少需要 2 个选项");
        }
        long correct = list.stream()
                .filter(o -> o instanceof Map<?, ?> m && Boolean.parseBoolean(String.valueOf(m.get("correct"))))
                .count();
        if ("SINGLE".equals(type) && correct != 1) {
            throw new BizException("单选题必须且只能有 1 个正确答案");
        }
        if ("MULTI".equals(type) && correct < 2) {
            throw new BizException("多选题至少要有 2 个正确答案");
        }
        q.setOptionsJson(toJson(options));
        if (answer == null) {
            List<String> keys = new ArrayList<>();
            for (Object o : list) {
                if (o instanceof Map<?, ?> m && Boolean.parseBoolean(String.valueOf(m.get("correct")))) {
                    keys.add(String.valueOf(m.get("key")));
                }
            }
            q.setAnswerJson("{\"keys\":" + toJson(keys) + "}");
        } else {
            q.setAnswerJson(toJson(answer));
        }
    }

    private void relinkKps(Long questionId, Object kpIds) {
        questionMapper.unlinkAllKp(questionId);
        if (kpIds instanceof List<?> list) {
            for (Object o : list) {
                try {
                    questionMapper.linkKp(questionId, Long.parseLong(String.valueOf(o)));
                } catch (NumberFormatException ignored) {
                }
            }
        }
    }

    private void refreshCount(Long bankId) {
        List<Question> list = questionMapper.selectList(Wrappers.<Question>lambdaQuery()
                .eq(Question::getBankId, bankId));
        Bank patch = new Bank();
        patch.setId(bankId);
        patch.setQuestionCount(list.size());
        bankMapper.updateById(patch);
        questionMapper.recountKp(bankId);
    }

    private Object parseJson(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return M.readTree(json);
        } catch (Exception e) {
            return null;
        }
    }

    private String toJson(Object o) {
        try {
            return o == null ? null : M.writeValueAsString(o);
        } catch (Exception e) {
            throw new BizException("题目内容格式不正确");
        }
    }

    private static String md5(String s) {
        try {
            byte[] d = java.security.MessageDigest.getInstance("MD5")
                    .digest(s.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    private static String str(Object o) {
        return o == null ? null : String.valueOf(o);
    }

    private static int intOf(Object o, int def, int min, int max) {
        try {
            int v = o == null ? def : Integer.parseInt(String.valueOf(o));
            return Math.max(min, Math.min(max, v));
        } catch (Exception e) {
            return def;
        }
    }

    private static BigDecimal decOf(Object o, BigDecimal def) {
        try {
            BigDecimal v = o == null ? def : new BigDecimal(String.valueOf(o));
            return v.compareTo(BigDecimal.ZERO) <= 0 ? def : v;
        } catch (Exception e) {
            return def;
        }
    }
}
