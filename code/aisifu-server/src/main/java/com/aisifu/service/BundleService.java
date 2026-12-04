package com.aisifu.service;

import com.aisifu.common.BizException;
import com.aisifu.entity.*;
import com.aisifu.mapper.*;
import com.aisifu.service.imports.QuestionRules;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * 学习包（仅题库）导出 / 导入。
 *
 * 设计要点：
 *   1. manifest.json 必须是 zip 的第一个条目，校验时只读它（不解压任何内容）；
 *   2. 五级校验：文件头 → 入口 → 格式 → 版本 → 校验和，错误分级提示；
 *   3. 导入是"接管"：生成新 ID，原 ID 只作为包内引用（ref），不落库；
 *   4. 包内不含任何账号信息（无邮箱、无密码、无 Key）。
 */
@Slf4j
@Service
public class BundleService {

    public static final String FORMAT = "aisifu-bundle";
    public static final String KIND = "BANK";
    public static final int SCHEMA_VERSION = 1;

    private static final long MAX_FILE_BYTES = 200L * 1024 * 1024;
    private static final int MAX_ENTRIES = 2000;
    private static final long MAX_MANIFEST_BYTES = 64 * 1024;
    private static final long MAX_ENTRY_BYTES = 20L * 1024 * 1024;
    private static final ObjectMapper M = new ObjectMapper();

    @Value("${app.bundle.dir:D:/AISIFU/.data/bundles}")
    private String baseDir;

    @Autowired
    private BankService bankService;
    @Autowired
    private BankMapper bankMapper;
    @Autowired
    private KnowledgePointMapper kpMapper;
    @Autowired
    private QuestionMapper questionMapper;
    @Autowired
    private QuestionGroupMapper groupMapper;
    @Autowired
    private BundleExportMapper exportMapper;
    @Autowired
    private BundleImportMapper importMapper;
    @Autowired
    private UserMapper userMapperForNickname;

    // ===============================================================
    // 导出
    // ===============================================================
    public Map<String, Object> exportBank(Long userId, Long bankId) {
        Bank bank = bankService.requireOwnedBank(userId, bankId);
        cleanupExpired();
        try {
            List<KnowledgePoint> kps = kpMapper.selectList(Wrappers.<KnowledgePoint>lambdaQuery()
                    .eq(KnowledgePoint::getBankId, bankId)
                    .orderByAsc(KnowledgePoint::getLevel).orderByAsc(KnowledgePoint::getId));
            List<QuestionGroup> groups = groupMapper.selectList(Wrappers.<QuestionGroup>lambdaQuery()
                    .eq(QuestionGroup::getBankId, bankId).orderByAsc(QuestionGroup::getId));
            List<Question> questions = questionMapper.selectList(Wrappers.<Question>lambdaQuery()
                    .eq(Question::getBankId, bankId).eq(Question::getStatus, "PUBLISHED")
                    .orderByAsc(Question::getId));

            // 包内引用：k0/g0/q0…，不暴露数据库主键
            Map<Long, String> kpRef = new LinkedHashMap<>();
            int ki = 0;
            for (KnowledgePoint kp : kps) {
                kpRef.put(kp.getId(), "k" + (ki++));
            }
            Map<Long, String> groupRef = new LinkedHashMap<>();
            int gi = 0;
            for (QuestionGroup g : groups) {
                groupRef.put(g.getId(), "g" + (gi++));
            }

            ObjectNode bankNode = M.createObjectNode();
            bankNode.put("name", bank.getName());
            bankNode.put("subject", bank.getSubject());
            bankNode.put("description", bank.getDescription());

            ArrayNode knowledge = M.createArrayNode();
            for (KnowledgePoint kp : kps) {
                ObjectNode n = knowledge.addObject();
                n.put("ref", kpRef.get(kp.getId()));
                n.put("parentRef", kp.getParentId() == null || kp.getParentId() == 0
                        ? null : kpRef.get(kp.getParentId()));
                n.put("name", kp.getName());
                n.put("level", kp.getLevel() == null ? 1 : kp.getLevel());
                n.put("sortNo", kp.getSortNo() == null ? 0 : kp.getSortNo());
            }

            ArrayNode groupArr = M.createArrayNode();
            for (QuestionGroup g : groups) {
                ObjectNode n = groupArr.addObject();
                n.put("ref", groupRef.get(g.getId()));
                n.put("title", g.getTitle());
                n.put("material", g.getMaterial());
                n.put("kpRef", g.getKpId() == null ? null : kpRef.get(g.getKpId()));
            }

            ArrayNode questionArr = M.createArrayNode();
            for (Question q : questions) {
                ObjectNode n = questionArr.addObject();
                n.put("ref", "q" + questionArr.size());
                n.put("type", q.getType());
                n.put("stem", q.getStem());
                n.put("difficulty", q.getDifficulty());
                n.put("score", q.getScore());
                n.put("analysis", q.getAnalysis());
                n.put("groupRef", q.getGroupId() == null ? null : groupRef.get(q.getGroupId()));
                n.put("origin", q.getOrigin());
                n.put("source", q.getSource());
                n.set("options", readJson(q.getOptionsJson()));
                n.set("answer", readJson(q.getAnswerJson()));
                ArrayNode kpRefs = n.putArray("kpRefs");
                for (Long id : questionMapper.findKpIds(q.getId())) {
                    String r = kpRef.get(id);
                    if (r != null) {
                        kpRefs.add(r);
                    }
                }
            }

            Map<String, String> files = new LinkedHashMap<>();
            files.put("bank/bank.json", pretty(bankNode));
            files.put("bank/knowledge.json", pretty(knowledge));
            files.put("bank/groups.json", pretty(groupArr));
            files.put("bank/questions.json", pretty(questionArr));

            Map<String, String> checksums = new LinkedHashMap<>();
            for (Map.Entry<String, String> e : files.entrySet()) {
                checksums.put(e.getKey(), sha256(e.getValue().getBytes(StandardCharsets.UTF_8)));
            }

            String bundleId = UUID.randomUUID().toString();
            String nickname = nicknameOf(userId);
            String createdAt = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss"));

            ObjectNode manifest = M.createObjectNode();
            manifest.put("format", FORMAT);
            manifest.put("kind", KIND);
            manifest.put("schemaVersion", SCHEMA_VERSION);
            manifest.put("bundleId", bundleId);
            manifest.put("createdAt", createdAt);
            manifest.put("exportedBy", nickname);
            manifest.put("app", "aisifu");
            ObjectNode counts = manifest.putObject("counts");
            counts.put("banks", 1);
            counts.put("questions", questions.size());
            counts.put("groups", groups.size());
            counts.put("kps", kps.size());
            ObjectNode sum = manifest.putObject("checksum");
            checksums.forEach(sum::put);

            Path dir = Paths.get(baseDir, "exports");
            Files.createDirectories(dir);
            String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmm"));
            String fileName = "埃思辅题库包_" + stamp + ".zip";
            Path zipPath = dir.resolve(UUID.randomUUID().toString().replace("-", "") + ".zip");

            try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(zipPath),
                    StandardCharsets.UTF_8)) {
                // manifest 必须是第一个条目
                putEntry(zos, "manifest.json", pretty(manifest));
                for (Map.Entry<String, String> e : files.entrySet()) {
                    putEntry(zos, e.getKey(), e.getValue());
                }
                putEntry(zos, "README.md", readme(bank));
            }

            long size = Files.size(zipPath);
            BundleExport rec = new BundleExport();
            rec.setUserId(userId);
            rec.setBundleId(bundleId);
            rec.setScope("BANK");
            rec.setCountsJson(counts.toString());
            rec.setFilePath(zipPath.toString());
            rec.setFileName(fileName);
            rec.setFileSize(size);
            rec.setStatus("READY");
            rec.setExpireAt(LocalDateTime.now().plusHours(24));
            rec.setCreatedAt(LocalDateTime.now());
            exportMapper.insert(rec);

            Map<String, Object> data = new LinkedHashMap<>();
            data.put("exportId", rec.getId());
            data.put("bundleId", bundleId);
            data.put("fileName", fileName);
            data.put("fileSize", size);
            data.put("questions", questions.size());
            data.put("groups", groups.size());
            data.put("kps", kps.size());
            return data;
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            log.error("导出学习包失败", e);
            throw new BizException("导出失败：" + e.getMessage());
        }
    }

    public BundleExport requireExport(Long userId, Long exportId) {
        BundleExport rec = exportMapper.selectById(exportId);
        if (rec == null) {
            throw new BizException(404, "导出记录不存在");
        }
        if (!Objects.equals(rec.getUserId(), userId)) {
            throw new BizException(403, "无权下载该学习包");
        }
        return rec;
    }

    // ===============================================================
    // 上传校验（只读 manifest，不解压）
    // ===============================================================
    @Transactional
    public Map<String, Object> inspect(Long userId, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BizException("请选择学习包文件（.zip）");
        }
        if (file.getSize() > MAX_FILE_BYTES) {
            throw new BizException("学习包不能超过 200MB");
        }
        String name = Optional.ofNullable(file.getOriginalFilename()).orElse("");
        if (name.toLowerCase().endsWith(".aisifu")) {
            // 旧扩展名也接受，但提示改用 zip
            log.info("收到 .aisifu 文件，按 zip 处理");
        }

        cleanupStaging();
        Path staged = stagingPath(UUID.randomUUID().toString().replace("-", ""));
        try {
            Files.createDirectories(staged.getParent());
            file.transferTo(staged.toFile());
        } catch (IOException e) {
            throw new BizException("保存上传文件失败");
        }

        try {
            // 1) 文件头：PK\x03\x04
            checkMagic(staged);
            JsonNode manifest;
            Map<String, Object> counts;
            try (ZipFile zf = new ZipFile(staged.toFile(), StandardCharsets.UTF_8)) {
                checkEntries(zf);
                Enumeration<? extends ZipEntry> en = zf.entries();
                if (!en.hasMoreElements() || !"manifest.json".equals(en.nextElement().getName())) {
                    throw new BizException(4201, "这个压缩包里没有学习包标识（manifest.json 不在根目录第一条）");
                }
                ZipEntry me = zf.getEntry("manifest.json");
                if (me == null || me.getSize() > MAX_MANIFEST_BYTES) {
                    throw new BizException(4201, "学习包标识文件异常");
                }
                manifest = M.readTree(readEntry(zf, me));
                checkManifest(manifest);
                verifyChecksum(zf, manifest);
                counts = M.convertValue(manifest.path("counts"), Map.class);
            }

            String bundleId = manifest.path("bundleId").asText();
            String nickname = manifest.path("exportedBy").asText("");

            // ar_import 对 (user, bundle) 唯一：同一个包复用一条记录，重复上传即覆盖
            BundleImport rec = importMapper.selectOne(Wrappers.<BundleImport>lambdaQuery()
                    .eq(BundleImport::getUserId, userId)
                    .eq(BundleImport::getBundleId, bundleId));
            boolean duplicate = rec != null
                    && ("IMPORTED".equals(rec.getStatus())
                        || (rec.getImportCount() != null && rec.getImportCount() > 0));
            if (rec == null) {
                rec = new BundleImport();
                rec.setUserId(userId);
                rec.setBundleId(bundleId);
                rec.setImportCount(0);
                rec.setCreatedAt(LocalDateTime.now());
            } else {
                safeDelete(Paths.get(rec.getFilePath() == null ? "" : rec.getFilePath()));
            }
            rec.setSchemaVersion(manifest.path("schemaVersion").asInt(SCHEMA_VERSION));
            rec.setSourceNickname(nickname);
            rec.setManifestJson(manifest.toString());
            rec.setFilePath(staged.toString());
            rec.setBankId(null);
            rec.setQuestionCount(0);
            rec.setStatus("STAGED");
            rec.setProgress(0);
            rec.setMappingJson("{}");
            rec.setErrorMsg("");
            rec.setFinishedAt(null);
            if (rec.getId() == null) {
                importMapper.insert(rec);
            } else {
                importMapper.updateById(rec);
            }

            Map<String, Object> data = new LinkedHashMap<>();
            data.put("importId", rec.getId());
            data.put("bundleId", bundleId);
            data.put("exportedBy", nickname);
            data.put("createdAt", manifest.path("createdAt").asText(""));
            data.put("schemaVersion", rec.getSchemaVersion());
            data.put("counts", counts);
            data.put("duplicate", duplicate);
            data.put("fileName", name);
            return data;
        } catch (BizException e) {
            safeDelete(staged);
            throw e;
        } catch (Exception e) {
            safeDelete(staged);
            log.warn("校验学习包失败", e);
            throw new BizException(4209, "学习包已损坏，请重新导出");
        }
    }

    // ===============================================================
    // 导入
    // ===============================================================
    @Transactional
    public Map<String, Object> doImport(Long userId, Long importId, boolean allowDuplicate) {
        BundleImport rec = importMapper.selectById(importId);
        if (rec == null) {
            throw new BizException(404, "导入记录不存在");
        }
        if (!Objects.equals(rec.getUserId(), userId)) {
            throw new BizException(403, "无权操作该导入记录");
        }
        if (!"STAGED".equals(rec.getStatus())) {
            throw new BizException("该学习包已导入过");
        }
        if (!allowDuplicate && rec.getImportCount() != null && rec.getImportCount() > 0) {
            throw new BizException(4202, "你之前导入过这个学习包，确认要再导入一份吗？");
        }

        Path zipPath = Paths.get(rec.getFilePath());
        if (!Files.exists(zipPath)) {
            throw new BizException("暂存文件已失效，请重新上传");
        }

        try (ZipFile zf = new ZipFile(zipPath.toFile(), StandardCharsets.UTF_8)) {
            JsonNode manifest = M.readTree(readEntry(zf, zf.getEntry("manifest.json")));
            checkManifest(manifest);
            verifyChecksum(zf, manifest);

            ObjectNode bankNode = (ObjectNode) readJsonEntry(zf, "bank/bank.json");
            ArrayNode knowledge = (ArrayNode) readJsonEntry(zf, "bank/knowledge.json");
            ArrayNode groups = (ArrayNode) readJsonEntry(zf, "bank/groups.json");
            ArrayNode questions = (ArrayNode) readJsonEntry(zf, "bank/questions.json");

            // 1) 建题库（同名自动加后缀）
            String baseName = bankNode.path("name").asText("导入的题库");
            Bank bank = new Bank();
            bank.setOwnerId(userId);
            bank.setName(availableName(userId, baseName));
            bank.setSubject(bankNode.path("subject").asText(""));
            bank.setDescription(bankNode.path("description").asText(""));
            bank.setCover("");
            bank.setIsTemplate(0);
            bank.setQuestionCount(0);
            bank.setGroupCount(0);
            bank.setStatus("PUBLISHED");
            bank.setCreatedAt(LocalDateTime.now());
            bank.setUpdatedAt(LocalDateTime.now());
            bank.setDeleted(0);
            bankMapper.insert(bank);
            Long bankId = bank.getId();

            // 2) 知识点：按 level 升序，父节点先建
            Map<String, Long> kpMap = new HashMap<>();
            List<JsonNode> kpNodes = new ArrayList<>();
            knowledge.forEach(kpNodes::add);
            kpNodes.sort(Comparator.comparingInt(n -> n.path("level").asInt(1)));
            for (JsonNode n : kpNodes) {
                KnowledgePoint kp = new KnowledgePoint();
                kp.setBankId(bankId);
                String parentRef = n.path("parentRef").isNull() ? null : n.path("parentRef").asText(null);
                kp.setParentId(parentRef == null ? 0L : kpMap.getOrDefault(parentRef, 0L));
                kp.setName(n.path("name").asText("未命名"));
                kp.setLevel(Math.min(4, Math.max(1, n.path("level").asInt(1))));
                kp.setSortNo(n.path("sortNo").asInt(0));
                kp.setQuestionCount(0);
                kp.setCreatedAt(LocalDateTime.now());
                kp.setDeleted(0);
                kpMapper.insert(kp);
                kpMap.put(n.path("ref").asText(), kp.getId());
            }

            // 3) 题组
            Map<String, Long> groupMap = new HashMap<>();
            for (JsonNode n : groups) {
                QuestionGroup g = new QuestionGroup();
                g.setBankId(bankId);
                String kpRef = n.path("kpRef").isNull() ? null : n.path("kpRef").asText(null);
                g.setKpId(kpRef == null ? null : kpMap.get(kpRef));
                g.setTitle(n.path("title").asText(""));
                g.setMaterial(n.path("material").asText(""));
                g.setMaterialType("TEXT");
                g.setSubCount(0);
                g.setCreatedAt(LocalDateTime.now());
                g.setDeleted(0);
                groupMapper.insert(g);
                groupMap.put(n.path("ref").asText(), g.getId());
            }

            // 4) 题目
            Set<String> existingHashes = new HashSet<>();
            for (Question q : questionMapper.selectList(Wrappers.<Question>lambdaQuery()
                    .eq(Question::getBankId, bankId).select(Question::getStemHash))) {
                if (q.getStemHash() != null) {
                    existingHashes.add(q.getStemHash());
                }
            }
            int created = 0;
            int skipped = 0;
            Map<Long, Integer> groupCount = new HashMap<>();
            for (JsonNode n : questions) {
                String stem = n.path("stem").asText("");
                if (stem.isBlank()) {
                    skipped++;
                    continue;
                }
                String hash = QuestionRules.stemHash(stem);
                if (!existingHashes.add(hash)) {
                    skipped++;
                    continue;
                }
                Question q = new Question();
                q.setBankId(bankId);
                q.setType(n.path("type").asText("SINGLE"));
                q.setStem(stem);
                q.setOptionsJson(n.path("options").isNull() || n.path("options").isEmpty()
                        ? null : n.path("options").toString());
                q.setAnswerJson(n.path("answer").isNull() || n.path("answer").isEmpty()
                        ? null : n.path("answer").toString());
                q.setAnalysis(n.path("analysis").isNull() ? null : n.path("analysis").asText());
                q.setDifficulty(Math.min(5, Math.max(1, n.path("difficulty").asInt(3))));
                q.setScore(n.path("score").isNumber()
                        ? n.path("score").decimalValue() : java.math.BigDecimal.valueOf(2));
                String groupRef = n.path("groupRef").isNull() ? null : n.path("groupRef").asText(null);
                q.setGroupId(groupRef == null ? null : groupMap.get(groupRef));
                q.setOrigin("IMPORT");
                q.setSource("学习包");
                q.setStemHash(hash);
                q.setVersion(1);
                q.setStatus("PUBLISHED");
                q.setAnswerCount(0);
                q.setCorrectCount(0);
                q.setCreatedAt(LocalDateTime.now());
                q.setUpdatedAt(LocalDateTime.now());
                q.setDeleted(0);
                questionMapper.insert(q);
                created++;
                if (q.getGroupId() != null) {
                    groupCount.merge(q.getGroupId(), 1, Integer::sum);
                }
                for (JsonNode r : n.path("kpRefs")) {
                    Long kpId = kpMap.get(r.asText());
                    if (kpId != null) {
                        questionMapper.linkKp(q.getId(), kpId);
                    }
                }
            }

            for (Map.Entry<Long, Integer> e : groupCount.entrySet()) {
                QuestionGroup g = new QuestionGroup();
                g.setId(e.getKey());
                g.setSubCount(e.getValue());
                groupMapper.updateById(g);
            }

            // 5) 回填计数
            Long total = questionMapper.selectCount(Wrappers.<Question>lambdaQuery()
                    .eq(Question::getBankId, bankId));
            Bank patch = new Bank();
            patch.setId(bankId);
            patch.setQuestionCount(total == null ? 0 : total.intValue());
            patch.setGroupCount(groupCount.size());
            bankMapper.updateById(patch);
            questionMapper.recountKp(bankId);

            rec.setStatus("IMPORTED");
            rec.setBankId(bankId);
            rec.setQuestionCount(created);
            rec.setImportCount((rec.getImportCount() == null ? 0 : rec.getImportCount()) + 1);
            rec.setProgress(100);
            rec.setFinishedAt(LocalDateTime.now());
            importMapper.updateById(rec);
            safeDelete(zipPath);

            Map<String, Object> data = new LinkedHashMap<>();
            data.put("bankId", bankId);
            data.put("bankName", bank.getName());
            data.put("questions", created);
            data.put("skipped", skipped);
            data.put("groups", groupCount.size());
            data.put("kps", kpMap.size());
            return data;
        } catch (BizException e) {
            rec.setStatus("FAILED");
            rec.setErrorMsg(e.getMessage());
            importMapper.updateById(rec);
            throw e;
        } catch (Exception e) {
            log.error("导入学习包失败", e);
            rec.setStatus("FAILED");
            rec.setErrorMsg(String.valueOf(e.getMessage()));
            importMapper.updateById(rec);
            throw new BizException(4209, "导入失败：" + e.getMessage());
        }
    }

    // ===============================================================
    // 校验细节
    // ===============================================================
    private void checkMagic(Path file) throws IOException {
        byte[] head = new byte[4];
        try (InputStream in = Files.newInputStream(file)) {
            int read = in.read(head);
            if (read < 4 || head[0] != 'P' || head[1] != 'K' || head[2] != 3 || head[3] != 4) {
                throw new BizException(4200, "这不是一个 zip 文件");
            }
        }
    }

    private void checkEntries(ZipFile zf) {
        int count = 0;
        long total = 0;
        Enumeration<? extends ZipEntry> en = zf.entries();
        while (en.hasMoreElements()) {
            ZipEntry e = en.nextElement();
            if (++count > MAX_ENTRIES) {
                throw new BizException(4203, "学习包内文件过多（> " + MAX_ENTRIES + "）");
            }
            if (e.isDirectory()) {
                continue;
            }
            long size = e.getSize();
            long compressed = e.getCompressedSize();
            if (size > MAX_ENTRY_BYTES) {
                throw new BizException(4203, "学习包内单个文件过大");
            }
            if (compressed > 0 && size > 10L * 1024 * 1024 && size / compressed > 100) {
                throw new BizException(4203, "学习包压缩比异常，已拒绝");
            }
            if (size > 0) {
                total += size;
            }
        }
        if (total > MAX_FILE_BYTES) {
            throw new BizException(4203, "学习包解压后超过 200MB");
        }
    }

    private void checkManifest(JsonNode m) {
        if (!FORMAT.equals(m.path("format").asText())) {
            throw new BizException(4201, "不是埃思辅学习包");
        }
        if (!KIND.equals(m.path("kind").asText())) {
            throw new BizException(4201, "这个学习包的类型暂不支持");
        }
        int v = m.path("schemaVersion").asInt(0);
        if (v <= 0 || v > SCHEMA_VERSION) {
            throw new BizException(4204, "该学习包由更新版本的埃思辅导出，请升级后再导入");
        }
        if (m.path("bundleId").asText("").isBlank()) {
            throw new BizException(4201, "学习包缺少唯一标识");
        }
    }

    private void verifyChecksum(ZipFile zf, JsonNode manifest) throws IOException {
        JsonNode sum = manifest.path("checksum");
        if (!sum.isObject() || sum.isEmpty()) {
            return;
        }
        Iterator<Map.Entry<String, JsonNode>> it = sum.fields();
        while (it.hasNext()) {
            Map.Entry<String, JsonNode> e = it.next();
            ZipEntry entry = zf.getEntry(e.getKey());
            if (entry == null) {
                throw new BizException(4205, "学习包缺少文件：" + e.getKey());
            }
            String actual = sha256(readEntryBytes(zf, entry));
            if (!actual.equalsIgnoreCase(e.getValue().asText())) {
                throw new BizException(4205, "学习包已损坏（" + e.getKey() + " 校验不一致），请重新导出");
            }
        }
    }

    private JsonNode readJsonEntry(ZipFile zf, String name) throws IOException {
        ZipEntry e = zf.getEntry(name);
        if (e == null) {
            throw new BizException(4205, "学习包缺少文件：" + name);
        }
        return M.readTree(readEntry(zf, e));
    }

    private String readEntry(ZipFile zf, ZipEntry e) throws IOException {
        return new String(readEntryBytes(zf, e), StandardCharsets.UTF_8);
    }

    private byte[] readEntryBytes(ZipFile zf, ZipEntry e) throws IOException {
        try (InputStream in = zf.getInputStream(e)) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            long total = 0;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > MAX_ENTRY_BYTES) {
                    throw new BizException(4203, "文件解压后过大");
                }
                bos.write(buf, 0, n);
            }
            return bos.toByteArray();
        }
    }

    // ===============================================================
    // 杂项
    // ===============================================================
    private String availableName(Long userId, String base) {
        String name = base == null || base.isBlank() ? "导入的题库" : base.trim();
        Long exists = bankMapper.selectCount(Wrappers.<Bank>lambdaQuery()
                .eq(Bank::getOwnerId, userId).eq(Bank::getName, name));
        if (exists == null || exists == 0) {
            return name;
        }
        for (int i = 2; i < 100; i++) {
            String candidate = name + " (" + i + ")";
            Long c = bankMapper.selectCount(Wrappers.<Bank>lambdaQuery()
                    .eq(Bank::getOwnerId, userId).eq(Bank::getName, candidate));
            if (c == null || c == 0) {
                return candidate;
            }
        }
        return name + " (" + System.currentTimeMillis() % 1000 + ")";
    }

    private String nicknameOf(Long userId) {
        User u = userMapperForNickname.selectById(userId);
        return u == null || u.getNickname() == null ? "匿名用户" : u.getNickname();
    }

    private void cleanupExpired() {
        List<BundleExport> expired = exportMapper.selectList(Wrappers.<BundleExport>lambdaQuery()
                .lt(BundleExport::getExpireAt, LocalDateTime.now()).last("LIMIT 50"));
        for (BundleExport e : expired) {
            safeDelete(Paths.get(e.getFilePath()));
            exportMapper.deleteById(e.getId());
        }
        cleanupStaging();
    }

    /** 暂存目录里超过 2 小时没被导入的文件：删掉，否则只上传不导入会一直堆着 */
    private void cleanupStaging() {
        Path dir = Paths.get(baseDir, "staging");
        if (!Files.isDirectory(dir)) {
            return;
        }
        long deadline = System.currentTimeMillis() - 2L * 60 * 60 * 1000;
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir, "*.zip")) {
            for (Path p : ds) {
                try {
                    if (Files.getLastModifiedTime(p).toMillis() < deadline) {
                        Files.deleteIfExists(p);
                    }
                } catch (IOException ignored) {
                }
            }
        } catch (IOException e) {
            log.warn("清理暂存目录失败", e);
        }
    }

    private Path stagingPath(String token) {
        return Paths.get(baseDir, "staging", token + ".zip");
    }

    private void safeDelete(Path p) {
        try {
            Files.deleteIfExists(p);
        } catch (IOException ignored) {
        }
    }

    private void putEntry(ZipOutputStream zos, String name, String content) throws IOException {
        ZipEntry e = new ZipEntry(name);
        e.setTime(System.currentTimeMillis());
        zos.putNextEntry(e);
        zos.write(content.getBytes(StandardCharsets.UTF_8));
        zos.closeEntry();
    }

    private String pretty(JsonNode node) throws IOException {
        return M.writerWithDefaultPrettyPrinter().writeValueAsString(node);
    }

    private JsonNode readJson(String raw) {
        if (raw == null || raw.isBlank()) {
            return M.nullNode();
        }
        try {
            return M.readTree(raw);
        } catch (Exception e) {
            return M.nullNode();
        }
    }

    private static String sha256(byte[] data) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(data);
            StringBuilder sb = new StringBuilder();
            for (byte b : d) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            throw new BizException("计算校验和失败");
        }
    }

    private String readme(Bank bank) {
        return """
                # 埃思辅题库包

                这是从「埃思辅」导出的题库包，包含题库《%s》。

                ## 怎么用

                1. 打开埃思辅，进入「学习包」页面；
                2. 选择「导入」，上传这个 zip 文件；
                3. 校验通过后点「确认导入」，会生成一套属于你的题库副本。

                ## 包含什么

                - `manifest.json`：包的标识与校验和（不要修改）
                - `bank/bank.json`：题库信息
                - `bank/knowledge.json`：知识点树
                - `bank/groups.json`：材料题组
                - `bank/questions.json`：题目（含选项、答案、解析）

                ## 说明

                - 包内**不包含**任何账号信息（无邮箱、无密码、无 API Key）。
                - 导入后可以在自己的题库里自由修改，不影响导出方。
                """.formatted(bank.getName());
    }
}
