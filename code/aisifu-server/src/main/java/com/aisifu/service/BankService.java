package com.aisifu.service;

import com.aisifu.common.BizException;
import com.aisifu.entity.*;
import com.aisifu.mapper.*;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class BankService {

    @Autowired
    private BankMapper bankMapper;
    @Autowired
    private KnowledgePointMapper kpMapper;
    @Autowired
    private QuestionMapper questionMapper;
    @Autowired
    private QuestionGroupMapper groupMapper;
    @Autowired
    private BankLoadMapper loadMapper;
    @Autowired
    private UserMapper userMapper;

    /** 题库列表：模板库 + 我的题库，带当前模式是否已加载 */
    public Map<String, Object> listBanks(Long userId, String mode) {
        List<Bank> templates = bankMapper.selectList(Wrappers.<Bank>lambdaQuery()
                .eq(Bank::getIsTemplate, 1).eq(Bank::getStatus, "PUBLISHED")
                .orderByAsc(Bank::getId));
        List<Bank> mine = bankMapper.selectList(Wrappers.<Bank>lambdaQuery()
                .eq(Bank::getOwnerId, userId).orderByDesc(Bank::getCreatedAt));

        Set<Long> loaded = loadMapper.selectList(Wrappers.<BankLoad>lambdaQuery()
                        .eq(BankLoad::getUserId, userId).eq(BankLoad::getMode, mode))
                .stream().map(BankLoad::getBankId).collect(Collectors.toSet());

        Map<String, Object> data = new HashMap<>();
        data.put("templates", templates.stream().map(b -> brief(b, loaded)).toList());
        data.put("mine", mine.stream().map(b -> brief(b, loaded)).toList());
        return data;
    }

    private Map<String, Object> brief(Bank b, Set<Long> loaded) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", b.getId());
        m.put("name", b.getName());
        m.put("subject", b.getSubject());
        m.put("description", b.getDescription());
        m.put("isTemplate", b.getIsTemplate());
        m.put("questionCount", b.getQuestionCount());
        m.put("groupCount", b.getGroupCount());
        m.put("loaded", loaded.contains(b.getId()));
        return m;
    }

    public boolean isAdmin(Long userId) {
        if (userId == null) {
            return false;
        }
        User u = userMapper.selectById(userId);
        return u != null && com.aisifu.security.Roles.isAdmin(u.getRole());
    }

    /**
     * 管理权限：自己的题库，或管理员维护的系统模板题库。
     * 只用于"看内容 / 改题目"，下载、加载到刷题区仍然只能用 requireOwnedBank。
     */
    public Bank requireManageBank(Long userId, Long bankId) {
        Bank bank = bankMapper.selectById(bankId);
        if (bank == null) {
            throw new BizException(404, "题库不存在");
        }
        if (bank.getIsTemplate() != null && bank.getIsTemplate() == 1 && isAdmin(userId)) {
            return bank;
        }
        return requireOwnedBank(userId, bankId);
    }

    public Bank requireOwnedBank(Long userId, Long bankId) {
        Bank bank = bankMapper.selectById(bankId);
        if (bank == null) {
            throw new BizException(404, "题库不存在");
        }
        if (bank.getIsTemplate() != null && bank.getIsTemplate() == 1) {
            throw new BizException("这是系统模板题库，请先下载到我的题库");
        }
        if (!Objects.equals(bank.getOwnerId(), userId)) {
            throw new BizException(403, "无权访问该题库");
        }
        return bank;
    }

    /** 从模板深拷贝一份题库（含知识点、题组、题目、题目-知识点） */
    @Transactional
    public Long downloadTemplate(Long userId, Long templateId) {
        Bank tpl = bankMapper.selectById(templateId);
        if (tpl == null || tpl.getIsTemplate() == null || tpl.getIsTemplate() != 1) {
            throw new BizException("模板题库不存在");
        }
        Long same = bankMapper.selectCount(Wrappers.<Bank>lambdaQuery()
                .eq(Bank::getOwnerId, userId).eq(Bank::getName, tpl.getName()));
        if (same != null && same > 0) {
            throw new BizException(409, "你已经有同名题库了，请先删除或重命名后再下载");
        }

        Bank copy = new Bank();
        copy.setOwnerId(userId);
        copy.setName(tpl.getName());
        copy.setSubject(tpl.getSubject());
        copy.setDescription(tpl.getDescription());
        copy.setIsTemplate(0);
        copy.setTemplateId(tpl.getId());
        copy.setQuestionCount(tpl.getQuestionCount());
        copy.setGroupCount(tpl.getGroupCount());
        copy.setStatus("PUBLISHED");
        copy.setDeleted(0);
        bankMapper.insert(copy);

        // 知识点：先建全部再修父子，避免父 ID 尚未映射
        List<KnowledgePoint> kps = kpMapper.selectList(Wrappers.<KnowledgePoint>lambdaQuery()
                .eq(KnowledgePoint::getBankId, tpl.getId())
                .orderByAsc(KnowledgePoint::getLevel).orderByAsc(KnowledgePoint::getSortNo));
        Map<Long, Long> kpMap = new HashMap<>();
        for (KnowledgePoint kp : kps) {
            KnowledgePoint n = new KnowledgePoint();
            n.setBankId(copy.getId());
            n.setParentId(0L);
            n.setName(kp.getName());
            n.setCode(kp.getCode());
            n.setLevel(kp.getLevel());
            n.setSortNo(kp.getSortNo());
            n.setQuestionCount(kp.getQuestionCount());
            n.setDeleted(0);
            kpMapper.insert(n);
            kpMap.put(kp.getId(), n.getId());
        }
        for (KnowledgePoint kp : kps) {
            if (kp.getParentId() != null && kp.getParentId() != 0) {
                KnowledgePoint patch = new KnowledgePoint();
                patch.setId(kpMap.get(kp.getId()));
                patch.setParentId(kpMap.get(kp.getParentId()));
                kpMapper.updateById(patch);
            }
        }

        // 题组
        List<QuestionGroup> groups = groupMapper.selectList(Wrappers.<QuestionGroup>lambdaQuery()
                .eq(QuestionGroup::getBankId, tpl.getId()));
        Map<Long, Long> groupMap = new HashMap<>();
        for (QuestionGroup g : groups) {
            QuestionGroup n = new QuestionGroup();
            n.setBankId(copy.getId());
            n.setKpId(g.getKpId() == null ? null : kpMap.get(g.getKpId()));
            n.setTitle(g.getTitle());
            n.setMaterial(g.getMaterial());
            n.setMaterialType(g.getMaterialType());
            n.setSubCount(g.getSubCount());
            n.setDeleted(0);
            groupMapper.insert(n);
            groupMap.put(g.getId(), n.getId());
        }

        // 题目
        List<Question> questions = questionMapper.selectList(Wrappers.<Question>lambdaQuery()
                .eq(Question::getBankId, tpl.getId()).orderByAsc(Question::getId));
        Map<Long, Long> questionMap = new HashMap<>();
        for (Question q : questions) {
            Question n = new Question();
            n.setBankId(copy.getId());
            n.setGroupId(q.getGroupId() == null ? null : groupMap.get(q.getGroupId()));
            n.setType(q.getType());
            n.setStem(q.getStem());
            n.setOptionsJson(q.getOptionsJson());
            n.setAnswerJson(q.getAnswerJson());
            n.setAnalysis(q.getAnalysis());
            n.setDifficulty(q.getDifficulty());
            n.setScore(q.getScore() == null ? BigDecimal.ONE : q.getScore());
            n.setSource(q.getSource());
            n.setOrigin(q.getOrigin());
            n.setStemHash(q.getStemHash());
            n.setVersion(1);
            n.setStatus("PUBLISHED");
            n.setAnswerCount(0);
            n.setCorrectCount(0);
            n.setDeleted(0);
            questionMapper.insert(n);
            questionMap.put(q.getId(), n.getId());
            for (Long oldKp : questionMapper.findKpIds(q.getId())) {
                Long newKp = kpMap.get(oldKp);
                if (newKp != null) {
                    questionMapper.linkKp(n.getId(), newKp);
                }
            }
        }

        Bank patch = new Bank();
        patch.setId(copy.getId());
        patch.setQuestionCount(questions.size());
        patch.setGroupCount(groups.size());
        bankMapper.updateById(patch);
        return copy.getId();
    }

    /** 题库详情：基本信息 + 知识点树 + 题型分布 */
    public Map<String, Object> detail(Long userId, Long bankId, String mode) {
        Bank bank = requireManageBank(userId, bankId);
        Long loadedCount = loadMapper.selectCount(Wrappers.<BankLoad>lambdaQuery()
                .eq(BankLoad::getUserId, userId).eq(BankLoad::getMode, mode)
                .eq(BankLoad::getBankId, bankId));
        Set<Long> loaded = (loadedCount != null && loadedCount > 0) ? Set.of(bankId) : Collections.emptySet();
        List<KnowledgePoint> kps = kpMapper.selectList(Wrappers.<KnowledgePoint>lambdaQuery()
                .eq(KnowledgePoint::getBankId, bankId)
                .orderByAsc(KnowledgePoint::getSortNo));
        List<Question> questions = questionMapper.selectList(Wrappers.<Question>lambdaQuery()
                .eq(Question::getBankId, bankId).eq(Question::getStatus, "PUBLISHED"));

        Map<String, Long> typeCount = questions.stream()
                .collect(Collectors.groupingBy(Question::getType, LinkedHashMap::new, Collectors.counting()));

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("bank", brief(bank, loaded));
        data.put("kpTree", buildTree(kps, 0L));
        data.put("typeCount", typeCount);
        data.put("questionCount", questions.size());
        return data;
    }

    private List<Map<String, Object>> buildTree(List<KnowledgePoint> all, Long parentId) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (KnowledgePoint kp : all) {
            if (Objects.equals(kp.getParentId(), parentId)) {
                Map<String, Object> node = new LinkedHashMap<>();
                node.put("id", kp.getId());
                node.put("name", kp.getName());
                node.put("code", kp.getCode());
                node.put("questionCount", kp.getQuestionCount());
                node.put("children", buildTree(all, kp.getId()));
                out.add(node);
            }
        }
        return out;
    }

    /** 题库内题目分页（不含答案，作答前不泄露） */
    public Map<String, Object> pageQuestions(Long userId, Long bankId, Long kpId, long page, long size) {
        requireManageBank(userId, bankId);
        List<Question> all = questionMapper.selectList(Wrappers.<Question>lambdaQuery()
                .eq(Question::getBankId, bankId).eq(Question::getStatus, "PUBLISHED")
                .orderByAsc(Question::getId));
        if (kpId != null) {
            Set<Long> kpIds = new HashSet<>();
            kpIds.add(kpId);
            List<KnowledgePoint> kps = kpMapper.selectList(Wrappers.<KnowledgePoint>lambdaQuery()
                    .eq(KnowledgePoint::getBankId, bankId));
            boolean added = true;
            while (added) {
                added = false;
                for (KnowledgePoint kp : kps) {
                    if (kpIds.contains(kp.getParentId()) && kpIds.add(kp.getId())) {
                        added = true;
                    }
                }
            }
            Set<Long> allowed = all.stream().filter(q -> {
                        List<Long> qk = questionMapper.findKpIds(q.getId());
                        return qk.stream().anyMatch(kpIds::contains);
                    })
                    .map(Question::getId).collect(Collectors.toSet());
            all = all.stream().filter(q -> allowed.contains(q.getId())).toList();
        }

        int from = (int) Math.min((page - 1) * size, all.size());
        int to = (int) Math.min(from + size, all.size());
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Question q : all.subList(from, to)) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", q.getId());
            m.put("type", q.getType());
            m.put("stem", q.getStem());
            m.put("difficulty", q.getDifficulty());
            m.put("score", q.getScore());
            m.put("groupId", q.getGroupId());
            m.put("analysis", q.getAnalysis());
            rows.add(m);
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("rows", rows);
        data.put("total", all.size());
        return data;
    }

    /** 加载到刷题区 */
    public void loadBank(Long userId, String mode, Long bankId) {
        requireOwnedBank(userId, bankId);
        Long exists = loadMapper.selectCount(Wrappers.<BankLoad>lambdaQuery()
                .eq(BankLoad::getUserId, userId).eq(BankLoad::getMode, mode)
                .eq(BankLoad::getBankId, bankId));
        if (exists != null && exists > 0) {
            return;
        }
        BankLoad load = new BankLoad();
        load.setUserId(userId);
        load.setMode(mode);
        load.setBankId(bankId);
        load.setSortNo(0);
        loadMapper.insert(load);
    }

    public void unloadBank(Long userId, String mode, Long bankId) {
        loadMapper.delete(Wrappers.<BankLoad>lambdaQuery()
                .eq(BankLoad::getUserId, userId).eq(BankLoad::getMode, mode)
                .eq(BankLoad::getBankId, bankId));
    }

    /** 刷题区：已加载的题库 */
    public List<Map<String, Object>> loadedBanks(Long userId, String mode) {
        List<BankLoad> loads = loadMapper.selectList(Wrappers.<BankLoad>lambdaQuery()
                .eq(BankLoad::getUserId, userId).eq(BankLoad::getMode, mode));
        List<Map<String, Object>> out = new ArrayList<>();
        for (BankLoad l : loads) {
            Bank b = bankMapper.selectById(l.getBankId());
            if (b != null) {
                out.add(brief(b, Set.of(b.getId())));
            }
        }
        return out;
    }
}
