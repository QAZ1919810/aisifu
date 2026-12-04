package com.aisifu.service;

import com.aisifu.common.BizException;
import com.aisifu.entity.*;
import com.aisifu.mapper.*;
import com.aisifu.service.imports.*;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.*;

/**
 * 导入流水线：上传 → 解析 → 去重标记 → 校对（前端）→ 入库。
 * 解析结果先落 im_task.structured_json，用户确认前不碰题库。
 */
@Slf4j
@Service
public class ImportService {

    private static final ObjectMapper M = new ObjectMapper();
    private static final int MAX_ROWS = 500;
    private static final Set<String> EXCEL_EXT = Set.of("xlsx", "xls");
    private static final Set<String> TEXT_EXT = Set.of("txt", "md", "markdown", "text");
    private static final Set<String> WORD_EXT = Set.of("docx");

    @Value("${app.import.dir:D:/AISIFU/.data/imports}")
    private String importDir;

    @Autowired
    private ImTaskMapper taskMapper;
    @Autowired
    private QuestionMapper questionMapper;
    @Autowired
    private KnowledgePointMapper kpMapper;
    @Autowired
    private QuestionGroupMapper groupMapper;
    @Autowired
    private BankMapper bankMapper;
    @Autowired
    private ContentService contentService;
    @Autowired
    private BankService bankService;

    // ---------------------------------------------------------------
    // 上传 + 解析
    // ---------------------------------------------------------------
    @Transactional
    public Map<String, Object> parse(Long userId, Long bankId, MultipartFile file) {
        bankService.requireOwnedBank(userId, bankId);
        if (file == null || file.isEmpty()) {
            throw new BizException("请选择要上传的文件");
        }
        String name = Optional.ofNullable(file.getOriginalFilename()).orElse("upload");
        String ext = extOf(name);
        if (!EXCEL_EXT.contains(ext) && !TEXT_EXT.contains(ext)
                && !WORD_EXT.contains(ext) && !"csv".equals(ext)) {
            if ("doc".equals(ext)) {
                throw new BizException("暂不支持旧版 .doc，请在 Word 里另存为 .docx 后再导入");
            }
            throw new BizException("暂只支持 Excel（xlsx/xls）、Word（docx）、CSV、纯文本（txt/md）");
        }
        if (file.getSize() > 10L * 1024 * 1024) {
            throw new BizException("文件不能超过 10MB");
        }

        List<ParsedQuestion> rows;
        String sourceType;
        try {
            if (EXCEL_EXT.contains(ext)) {
                sourceType = "EXCEL";
                rows = ExcelImportParser.parse(file);
            } else if (WORD_EXT.contains(ext)) {
                sourceType = "WORD";
                rows = DocxImportParser.parse(file);
            } else if ("csv".equals(ext)) {
                sourceType = "CSV";
                rows = parseCsv(decode(file.getBytes()));
            } else {
                sourceType = "TEXT";
                rows = TextImportParser.parse(decode(file.getBytes()));
            }
        } catch (IllegalArgumentException e) {
            throw new BizException(e.getMessage());
        } catch (IOException e) {
            throw new BizException("读取文件失败：" + e.getMessage());
        }

        if (rows.isEmpty()) {
            throw new BizException("没有解析出任何题目。纯文本需要每道题以「1.」「2、」开头；Word 请确认正文里有题号或使用了自动编号");
        }
        if (rows.size() > MAX_ROWS) {
            throw new BizException("单次最多导入 " + MAX_ROWS + " 题，请拆分文件后分批导入");
        }

        markDuplicate(bankId, rows);

        ImTask task = new ImTask();
        task.setUserId(userId);
        task.setBankId(bankId);
        task.setFileName(name);
        task.setFilePath(saveFile(file, ext));
        task.setFileHash(sha256(file));
        task.setFileSize(file.getSize());
        task.setSourceType(sourceType);
        task.setStatus("PARSED");
        task.setProgress(100);
        task.setStructuredJson(toJson(rows.stream().map(ParsedQuestion::toMap).toList()));
        task.setBlockCount(rows.size());
        task.setNeedReviewCount((int) rows.stream().filter(r -> !"OK".equals(r.status)).count());
        task.setTokens(0);
        task.setErrorMsg("");
        task.setCreatedAt(LocalDateTime.now());
        task.setFinishedAt(LocalDateTime.now());
        taskMapper.insert(task);

        Map<String, Object> data = summaryOf(task, rows);
        data.put("rows", rows.stream().map(ParsedQuestion::toMap).map(this::withAnswerText).toList());
        return data;
    }

    public Map<String, Object> preview(Long userId, Long taskId) {
        ImTask task = requireTask(userId, taskId);
        List<Map<String, Object>> rows = readRows(task);
        Map<String, Object> data = summaryOf(task, null);
        data.put("rows", rows);
        return data;
    }

    public List<Map<String, Object>> history(Long userId) {
        List<ImTask> list = taskMapper.selectList(Wrappers.<ImTask>lambdaQuery()
                .eq(ImTask::getUserId, userId).orderByDesc(ImTask::getId).last("LIMIT 20"));
        List<Map<String, Object>> out = new ArrayList<>();
        for (ImTask t : list) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", t.getId());
            m.put("fileName", t.getFileName());
            m.put("sourceType", t.getSourceType());
            m.put("status", t.getStatus());
            m.put("count", t.getBlockCount());
            m.put("needReview", t.getNeedReviewCount());
            m.put("createdAt", t.getCreatedAt());
            Bank b = bankMapper.selectById(t.getBankId());
            m.put("bankName", b == null ? "" : b.getName());
            out.add(m);
        }
        return out;
    }

    // ---------------------------------------------------------------
    // 校对结果保存
    // ---------------------------------------------------------------
    @Transactional
    public Map<String, Object> saveRows(Long userId, Long taskId, List<Map<String, Object>> rows) {
        ImTask task = requireTask(userId, taskId);
        if ("COMMITTED".equals(task.getStatus())) {
            throw new BizException("该任务已入库，不能再修改");
        }
        List<ParsedQuestion> parsed = new ArrayList<>();
        int i = 0;
        for (Map<String, Object> row : rows) {
            ParsedQuestion q = fromMap(row);
            q.index = ++i;
            applyAnswerText(q, row);
            // 用户改过内容后重新校验，但保留人工确认过的状态
            q.status = strOf(row.get("status"), "OK");
            q.issues = new ArrayList<>();
            if (!"ERROR".equals(q.status)) {
                q.status = "OK";
                QuestionRules.validate(q);
            }
            parsed.add(q);
        }
        markDuplicate(task.getBankId(), parsed);
        task.setStructuredJson(toJson(parsed.stream().map(ParsedQuestion::toMap).toList()));
        task.setBlockCount(parsed.size());
        task.setNeedReviewCount((int) parsed.stream().filter(r -> !"OK".equals(r.status)).count());
        taskMapper.updateById(task);

        Map<String, Object> data = summaryOf(task, parsed);
        data.put("rows", parsed.stream().map(ParsedQuestion::toMap).map(this::withAnswerText).toList());
        return data;
    }

    // ---------------------------------------------------------------
    // 入库
    // ---------------------------------------------------------------
    @Transactional
    public Map<String, Object> commit(Long userId, Long taskId, boolean includeDup,
                                      java.util.Collection<Integer> onlyIndexes) {
        ImTask task = requireTask(userId, taskId);
        if ("COMMITTED".equals(task.getStatus())) {
            throw new BizException("这个任务已经导入过了");
        }
        Long bankId = task.getBankId();
        bankService.requireOwnedBank(userId, bankId);

        List<Map<String, Object>> rows = readRows(task);
        int created = 0;
        int skippedDup = 0;
        int failed = 0;
        List<Map<String, Object>> errors = new ArrayList<>();
        Map<String, Long> groupIds = new LinkedHashMap<>();
        Map<Long, Integer> groupCounts = new HashMap<>();
        Set<String> seenHashes = existingHashes(bankId);

        Set<Integer> allow = onlyIndexes == null || onlyIndexes.isEmpty() ? null : new HashSet<>(onlyIndexes);
        for (Map<String, Object> row : rows) {
            ParsedQuestion q = fromMap(row);
            int idx = q.index;
            if (allow != null && !allow.contains(idx)) {
                continue;
            }
            if ("ERROR".equals(q.status)) {
                failed++;
                errors.add(err(idx, String.join("；", q.issues)));
                continue;
            }
            String hash = QuestionRules.stemHash(q.stem);
            if (seenHashes.contains(hash)) {
                if (!includeDup) {
                    skippedDup++;
                    continue;
                }
            }
            try {
                Long kpId = resolveKp(userId, bankId, q.kpName);
                Map<String, Object> body = new LinkedHashMap<>();
                body.put("type", q.type);
                body.put("stem", q.stem);
                body.put("options", q.options);
                body.put("answer", q.answer);
                body.put("analysis", q.analysis);
                body.put("difficulty", q.difficulty);
                body.put("score", q.score == null ? defaultScore(q.type) : q.score);
                body.put("kpIds", kpId == null ? List.of() : List.of(kpId));
                Long qid = contentService.createQuestion(userId, bankId, body);

                // 题组：同一份材料共用一个 group
                if (q.material != null && !q.material.isBlank()) {
                    Long gid = groupIds.get(q.material);
                    if (gid == null) {
                        QuestionGroup g = new QuestionGroup();
                        g.setBankId(bankId);
                        g.setKpId(kpId);
                        g.setTitle(q.groupTitle == null || q.groupTitle.isBlank()
                                ? q.material.substring(0, Math.min(40, q.material.length()))
                                : q.groupTitle);
                        g.setMaterial(q.material);
                        g.setMaterialType("TEXT");
                        g.setSubCount(0);
                        g.setCreatedAt(LocalDateTime.now());
                        g.setDeleted(0);
                        groupMapper.insert(g);
                        gid = g.getId();
                        groupIds.put(q.material, gid);
                    }
                    Question patch = new Question();
                    patch.setId(qid);
                    patch.setGroupId(gid);
                    patch.setOrigin("IMPORT");
                    patch.setSource(task.getFileName());
                    questionMapper.updateById(patch);
                    groupCounts.merge(gid, 1, Integer::sum);
                } else {
                    Question patch = new Question();
                    patch.setId(qid);
                    patch.setOrigin("IMPORT");
                    patch.setSource(task.getFileName());
                    questionMapper.updateById(patch);
                }
                seenHashes.add(hash);
                created++;
            } catch (Exception e) {
                failed++;
                errors.add(err(idx, e.getMessage() == null ? "入库失败" : e.getMessage()));
                log.warn("导入第 {} 题失败：{}", idx, e.getMessage());
            }
        }

        // 回填知识点题数（否则题库详情页的知识点都显示 0）
        questionMapper.recountKp(bankId);

        // 回填题组数（题库列表与详情页头部都用这个字段）
        Long gcount = groupMapper.selectCount(Wrappers.<QuestionGroup>lambdaQuery()
                .eq(QuestionGroup::getBankId, bankId));
        Bank bankPatch = new Bank();
        bankPatch.setId(bankId);
        bankPatch.setGroupCount(gcount == null ? 0 : gcount.intValue());
        bankMapper.updateById(bankPatch);

        // 回填题组子题数
        for (Map.Entry<Long, Integer> e : groupCounts.entrySet()) {
            QuestionGroup g = new QuestionGroup();
            g.setId(e.getKey());
            g.setSubCount(e.getValue());
            groupMapper.updateById(g);
        }

        task.setStatus("COMMITTED");
        task.setFinishedAt(LocalDateTime.now());
        task.setErrorMsg(errors.size() + " 题失败");
        taskMapper.updateById(task);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("taskId", taskId);
        data.put("created", created);
        data.put("skippedDup", skippedDup);
        data.put("failed", failed);
        data.put("groupCreated", groupIds.size());
        data.put("errors", errors);
        return data;
    }

    // ---------------------------------------------------------------
    // 内部
    // ---------------------------------------------------------------
    private Map<String, Object> summaryOf(ImTask task, List<ParsedQuestion> rows) {
        List<ParsedQuestion> list = rows;
        if (list == null) {
            list = readRows(task).stream().map(this::fromMap).toList();
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("taskId", task.getId());
        data.put("fileName", task.getFileName());
        data.put("sourceType", task.getSourceType());
        data.put("status", task.getStatus());
        data.put("bankId", task.getBankId());
        data.put("total", list.size());
        data.put("ok", list.stream().filter(r -> "OK".equals(r.status)).count());
        data.put("needReview", list.stream().filter(r -> "NEED_REVIEW".equals(r.status)).count());
        data.put("dup", list.stream().filter(r -> "DUP".equals(r.status)).count());
        data.put("error", list.stream().filter(r -> "ERROR".equals(r.status)).count());
        data.put("groups", list.stream()
                .filter(r -> r.material != null && !r.material.isBlank())
                .map(r -> r.material).distinct().count());
        return data;
    }

    private ImTask requireTask(Long userId, Long taskId) {
        ImTask t = taskMapper.selectById(taskId);
        if (t == null) {
            throw new BizException(404, "导入任务不存在");
        }
        if (!Objects.equals(t.getUserId(), userId)) {
            throw new BizException(403, "无权访问该导入任务");
        }
        return t;
    }

    private List<Map<String, Object>> readRows(ImTask task) {
        if (task.getStructuredJson() == null || task.getStructuredJson().isBlank()) {
            return new ArrayList<>();
        }
        try {
            return M.readValue(task.getStructuredJson(), new TypeReference<List<Map<String, Object>>>() {
            });
        } catch (Exception e) {
            log.warn("导入任务 {} 的解析结果无法读取", task.getId(), e);
            return new ArrayList<>();
        }
    }

    @SuppressWarnings("unchecked")
    private ParsedQuestion fromMap(Map<String, Object> m) {
        ParsedQuestion q = new ParsedQuestion();
        q.index = intOf(m.get("index"), 0);
        q.type = strOf(m.get("type"), "SINGLE");
        q.stem = strOf(m.get("stem"), "");
        Object opts = m.get("options");
        if (opts instanceof List<?> l) {
            for (Object o : l) {
                if (o instanceof Map<?, ?> mm) {
                    Map<String, Object> opt = new LinkedHashMap<>();
                    opt.put("key", String.valueOf(mm.get("key")));
                    opt.put("content", String.valueOf(mm.get("content")));
                    opt.put("correct", Boolean.parseBoolean(String.valueOf(mm.get("correct"))));
                    q.options.add(opt);
                }
            }
        }
        Object ans = m.get("answer");
        if (ans instanceof Map<?, ?> am) {
            q.answer = new LinkedHashMap<>((Map<String, Object>) am);
        }
        q.analysis = strOf(m.get("analysis"), null);
        q.difficulty = intOf(m.get("difficulty"), 3);
        Object sc = m.get("score");
        if (sc instanceof Number n) {
            q.score = BigDecimal.valueOf(n.doubleValue());
        } else if (sc != null && !String.valueOf(sc).isBlank()) {
            try {
                q.score = new BigDecimal(String.valueOf(sc));
            } catch (Exception ignored) {
            }
        }
        q.kpName = strOf(m.get("kpName"), null);
        q.material = strOf(m.get("material"), null);
        q.groupTitle = strOf(m.get("groupTitle"), null);
        q.status = strOf(m.get("status"), "OK");
        Object issues = m.get("issues");
        if (issues instanceof List<?> l) {
            for (Object o : l) {
                q.issues.add(String.valueOf(o));
            }
        }
        return q;
    }

    /** 与库内已有题目比对题干指纹；同时检查文件内自身重复 */
    private void markDuplicate(Long bankId, List<ParsedQuestion> rows) {
        Map<String, Long> existing = new LinkedHashMap<>();
        for (Question q : questionMapper.selectList(Wrappers.<Question>lambdaQuery()
                .eq(Question::getBankId, bankId).select(Question::getId, Question::getStemHash))) {
            if (q.getStemHash() != null) {
                existing.putIfAbsent(q.getStemHash(), q.getId());
            }
        }
        Map<String, Integer> inFile = new HashMap<>();
        for (ParsedQuestion q : rows) {
            if (q.stem == null || q.stem.isBlank()) {
                continue;
            }
            String hash = QuestionRules.stemHash(q.stem);
            Integer first = inFile.get(hash);
            if (first != null) {
                q.status = "DUP";
                q.issues.add("与文件内第 " + first + " 题重复");
                continue;
            }
            inFile.put(hash, q.index);
            Long dupOf = existing.get(hash);
            if (dupOf != null) {
                q.status = "DUP";
                q.dupOf = dupOf;
                q.issues.add("题库里已有这道题");
            }
        }
    }

    private Set<String> existingHashes(Long bankId) {
        Set<String> set = new HashSet<>();
        for (Question q : questionMapper.selectList(Wrappers.<Question>lambdaQuery()
                .eq(Question::getBankId, bankId).select(Question::getStemHash))) {
            if (q.getStemHash() != null) {
                set.add(q.getStemHash());
            }
        }
        return set;
    }

    private Long resolveKp(Long userId, Long bankId, String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        String target = name.trim();
        List<KnowledgePoint> list = kpMapper.selectList(Wrappers.<KnowledgePoint>lambdaQuery()
                .eq(KnowledgePoint::getBankId, bankId));
        for (KnowledgePoint kp : list) {
            if (target.equalsIgnoreCase(kp.getName())) {
                return kp.getId();
            }
        }
        return contentService.createKp(userId, bankId, target, 0L);
    }

    private BigDecimal defaultScore(String type) {
        return switch (type) {
            case "ESSAY" -> BigDecimal.TEN;
            case "MULTI" -> BigDecimal.valueOf(3);
            default -> BigDecimal.valueOf(2);
        };
    }

    private List<ParsedQuestion> parseCsv(String text) {
        List<List<String>> rows = CsvImportParser.rows(text);
        if (rows.isEmpty()) {
            return List.of();
        }
        Map<Integer, String> cols = new LinkedHashMap<>();
        for (int i = 0; i < rows.get(0).size(); i++) {
            String key = ExcelImportParser.resolveHeader(rows.get(0).get(i));
            if (key != null) {
                cols.put(i, key);
            }
        }
        boolean hasHeader = cols.containsKey(0) || cols.values().contains("stem");
        if (!hasHeader) {
            cols = ExcelImportParser.positionalColumns();
        }
        List<ParsedQuestion> out = new ArrayList<>();
        int idx = 0;
        for (int r = hasHeader ? 1 : 0; r < rows.size(); r++) {
            List<String> cells = rows.get(r);
            Map<String, String> v = new LinkedHashMap<>();
            for (Map.Entry<Integer, String> e : cols.entrySet()) {
                if (e.getKey() < cells.size()) {
                    String val = cells.get(e.getKey());
                    if (val != null && !val.isBlank()) {
                        v.put(e.getValue(), val);
                    }
                }
            }
            if (!v.containsKey("stem")) {
                continue;
            }
            ParsedQuestion q = ExcelImportParser.fromValues(v, ++idx);
            QuestionRules.validate(q);
            out.add(q);
        }
        return out;
    }

    /** 把结构化的 answer 再翻译成人能编辑的文本 */
    private Map<String, Object> withAnswerText(Map<String, Object> row) {
        Map<String, Object> m = new LinkedHashMap<>(row);
        m.put("answerText", answerTextOf(m));
        Object opts = m.get("options");
        m.put("blankCount", m.get("type") != null && "BLANK".equals(m.get("type"))
                ? countBlanks(m) : 0);
        m.put("optionCount", opts instanceof List<?> l ? l.size() : 0);
        return m;
    }

    @SuppressWarnings("unchecked")
    private String answerTextOf(Map<String, Object> row) {
        String type = String.valueOf(row.getOrDefault("type", ""));
        Object ansObj = row.get("answer");
        Map<String, Object> ans = ansObj instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
        Object keys = ans.get("keys");
        if ("SINGLE".equals(type) || "MULTI".equals(type)) {
            if (keys instanceof List<?> l) {
                StringBuilder sb = new StringBuilder();
                for (Object k : l) {
                    sb.append(k);
                }
                return sb.toString();
            }
            return "";
        }
        if ("JUDGE".equals(type)) {
            if (keys instanceof List<?> l && !l.isEmpty()) {
                return "T".equals(String.valueOf(l.get(0))) ? "对" : "错";
            }
            return "";
        }
        if ("BLANK".equals(type)) {
            Object blanks = ans.get("blanks");
            if (blanks instanceof List<?> l) {
                List<String> parts = new ArrayList<>();
                for (Object b : l) {
                    if (b instanceof List<?> aliases) {
                        List<String> a = new ArrayList<>();
                        for (Object x : aliases) {
                            a.add(String.valueOf(x));
                        }
                        parts.add(String.join("|", a));
                    }
                }
                return String.join("；", parts);
            }
            return "";
        }
        Object ref = ans.get("reference");
        return ref == null ? "" : String.valueOf(ref);
    }

    private int countBlanks(Map<String, Object> row) {
        Object ansObj = row.get("answer");
        if (ansObj instanceof Map<?, ?> ans && ans.get("blanks") instanceof List<?> l) {
            return l.size();
        }
        return 0;
    }

    /** 前端用文本编辑答案时，重新解析成结构化答案 */
    @SuppressWarnings("unchecked")
    private void applyAnswerText(ParsedQuestion q, Map<String, Object> row) {
        Object t = row.get("answerText");
        if (t == null) {
            return;
        }
        String text = String.valueOf(t);
        Object points = row.get("pointsText");
        q.answer = QuestionRules.parseAnswer(q.type, text,
                points == null ? null : String.valueOf(points));
        QuestionRules.syncCorrectFlags(q);
    }

    private Map<String, Object> err(int index, String msg) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("index", index);
        m.put("msg", msg);
        return m;
    }

    private static String extOf(String name) {
        int i = name.lastIndexOf('.');
        return i < 0 ? "" : name.substring(i + 1).toLowerCase();
    }

    private String saveFile(MultipartFile file, String ext) {
        try {
            Path dir = Paths.get(importDir);
            Files.createDirectories(dir);
            Path target = dir.resolve(UUID.randomUUID().toString().replace("-", "") + "." + ext);
            file.transferTo(target.toFile());
            return target.toString();
        } catch (IOException e) {
            log.warn("保存上传文件失败", e);
            return "";
        }
    }

    /** UTF-8 优先，遇到非法字节回退 GBK（国内题库文件常见） */
    private String decode(byte[] bytes) {
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes)).toString();
        } catch (Exception e) {
            return new String(bytes, Charset.forName("GBK"));
        }
    }

    private String sha256(MultipartFile file) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(file.getBytes());
            StringBuilder sb = new StringBuilder();
            for (byte b : d) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    private static String strOf(Object o, String def) {
        if (o == null) {
            return def;
        }
        String s = String.valueOf(o);
        return s.isBlank() ? def : s;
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

    private String toJson(Object o) {
        try {
            return M.writeValueAsString(o);
        } catch (Exception e) {
            throw new BizException("解析结果序列化失败");
        }
    }
}
