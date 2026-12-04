package com.aisifu.service;

import com.aisifu.entity.Bank;
import com.aisifu.entity.KnowledgePoint;
import com.aisifu.entity.KpMastery;
import com.aisifu.mapper.BankMapper;
import com.aisifu.mapper.KnowledgePointMapper;
import com.aisifu.mapper.LearningMapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

/**
 * 学习状况：三个时间切片共用一套计算。
 * 顶部数字随切片变化；掌握度与痛点按"当前快照"展示（掌握度本身已含时间衰减）。
 */
@Service
public class LearningStatusService {

    /** 雷达轴数上限：再多就看不清了 */
    private static final int RADAR_MAX_AXES = 8;

    @Autowired
    private LearningMapper learningMapper;
    @Autowired
    private MasteryService masteryService;
    @Autowired
    private KnowledgePointMapper kpMapper;
    @Autowired
    private BankMapper bankMapper;
    @Autowired
    private UserSettingService userSettingService;

    public Map<String, Object> status(Long userId, String mode, String range, Long bankId) {
        int days = switch (range == null ? "TODAY" : range) {
            case "WEEK" -> 7;
            case "ALL" -> 36500;
            default -> 0;
        };

        // 单空间后不再区分模式，统计口径始终覆盖全部记录
        int crossMode = 1;
        Map<String, Object> summaryRow = learningMapper.summary(userId, mode, days, crossMode, bankId);
        long questions = num(summaryRow.get("q"));
        long correct = num(summaryRow.get("c"));
        long seconds = num(summaryRow.get("sec"));
        Integer kpCovered = learningMapper.kpCovered(userId, mode, days, crossMode, bankId);

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("questions", questions);
        summary.put("correct", correct);
        summary.put("accuracy", questions == 0 ? null
                : BigDecimal.valueOf(correct * 100.0 / questions).setScale(1, RoundingMode.HALF_UP));
        summary.put("durationSec", seconds);
        summary.put("kpCovered", kpCovered == null ? 0 : kpCovered);

        // 掌握度分布：以"题库里存在的知识点"为分母，没碰过的算未测（否则看不出覆盖缺口）
        List<Long> bankIds;
        if (bankId != null) {
            bankIds = List.of(bankId);
        } else {
            bankIds = bankMapper.selectList(Wrappers.<Bank>lambdaQuery()
                            .eq(Bank::getOwnerId, userId)).stream()
                    .map(Bank::getId).toList();
        }
        List<KnowledgePoint> allKps = bankIds.isEmpty() ? List.of()
                : kpMapper.selectList(Wrappers.<KnowledgePoint>lambdaQuery()
                .in(KnowledgePoint::getBankId, bankIds));

        List<KpMastery> masteries = masteryService.listForStatus(userId, mode, bankId, crossMode);
        Map<Long, KpMastery> masteryMap = new HashMap<>();
        for (KpMastery m : masteries) {
            masteryMap.put(m.getKpId(), m);
        }

        Map<Long, String> kpNames = new HashMap<>();
        for (KnowledgePoint kp : allKps) {
            kpNames.put(kp.getId(), kp.getName());
        }
        if (!kpNames.keySet().containsAll(masteryMap.keySet())) {
            for (KnowledgePoint kp : kpMapper.selectBatchIds(masteryMap.keySet())) {
                kpNames.putIfAbsent(kp.getId(), kp.getName());
            }
        }

        // ---- 统一聚合：知识点按"名称"合并成一行（不同题库里的同名知识点算同一个）----
        // 之前痛点、优势、雷达各自取值，导致同名知识点在页面上出现两遍。
        Map<String, List<KpMastery>> byName = new LinkedHashMap<>();
        for (KnowledgePoint kp : allKps) {
            byName.computeIfAbsent(kp.getName(), k -> new ArrayList<>());
        }
        for (KpMastery m : masteries) {
            String n = kpNames.getOrDefault(m.getKpId(), "知识点" + m.getKpId());
            byName.computeIfAbsent(n, k -> new ArrayList<>()).add(m);
        }
        List<Map<String, Object>> kpViews = new ArrayList<>();
        for (Map.Entry<String, List<KpMastery>> e : byName.entrySet()) {
            kpViews.add(mergeOne(e.getKey(), e.getValue()));
        }
        kpViews.sort(Comparator.comparing(m -> String.valueOf(m.get("name"))));

        // 分布按"名称"统计，与雷达、痛点保持同一口径
        Map<String, Integer> dist = new LinkedHashMap<>();
        dist.put("MASTERED", 0);
        dist.put("LEARNING", 0);
        dist.put("WEAK", 0);
        dist.put("UNTESTED", 0);
        for (Map<String, Object> v : kpViews) {
            dist.merge(String.valueOf(v.get("state")), 1, Integer::sum);
        }
        Map<String, Object> masteryBlock = new LinkedHashMap<>();
        masteryBlock.put("total", kpViews.size());
        masteryBlock.putAll(dist);

        // 痛点：薄弱优先，其次复习中；未测不参与（没有数据就不下结论）
        List<Map<String, Object>> pain = kpViews.stream()
                .filter(m -> "WEAK".equals(m.get("state")) || "LEARNING".equals(m.get("state")))
                .sorted((a, b) -> Double.compare(numOf(b.get("p"), 101), numOf(a.get("p"), 101)))
                .limit(5)
                .toList();

        // 优势：已掌握，按掌握度倒序
        List<Map<String, Object>> strengths = kpViews.stream()
                .filter(m -> "MASTERED".equals(m.get("state")))
                .sorted((a, b) -> Double.compare(numOf(b.get("p"), -1), numOf(a.get("p"), -1)))
                .limit(3)
                .toList();

        // 未测清单：题库里有、但几乎没做过的知识点
        List<Map<String, Object>> untested = kpViews.stream()
                .filter(m -> m.get("p") == null)
                .limit(5)
                .toList();

        // 雷达图：只画"有数据"的知识点（p 非空），未测的不画成 0 分，
        // 否则视觉上等于"这个知识点全错"，与事实相反。
        List<Map<String, Object>> measured = kpViews.stream()
                .filter(m -> m.get("p") != null)
                .sorted(Comparator.comparing(m -> Long.parseLong(String.valueOf(m.get("kpId")))))
                .collect(java.util.stream.Collectors.toCollection(ArrayList::new));
        int radarTotal = measured.size();
        List<Map<String, Object>> radar = measured;
        if (measured.size() > RADAR_MAX_AXES) {
            // 超过 8 个轴就看不清了：取最薄弱的 8 个，并告诉用户还有多少个没画
            radar = measured.stream()
                    .sorted(Comparator.comparingDouble(m -> numOf(m.get("p"), 0)))
                    .limit(RADAR_MAX_AXES)
                    .sorted(Comparator.comparing(m -> Long.parseLong(String.valueOf(m.get("kpId")))))
                    .collect(java.util.stream.Collectors.toCollection(ArrayList::new));
        }

        List<Map<String, Object>> daily = new ArrayList<>();
        for (Map<String, Object> row : learningMapper.daily(userId, mode, days, crossMode, bankId)) {
            long q = num(row.get("q"));
            long c = num(row.get("c"));
            Map<String, Object> d = new LinkedHashMap<>();
            d.put("date", String.valueOf(row.get("d")));
            d.put("questions", q);
            d.put("accuracy", q == 0 ? null
                    : BigDecimal.valueOf(c * 100.0 / q).setScale(1, RoundingMode.HALF_UP));
            daily.add(d);
        }

        // ---- 趋势：固定近 14 天（趋势本身是时间序列，不该跟着"今日/本周"变）----
        Map<String, Map<String, Object>> byDate = new HashMap<>();
        for (Map<String, Object> row : learningMapper.dailyFull(userId, mode, 14, crossMode, bankId)) {
            byDate.put(String.valueOf(row.get("d")), row);
        }
        java.time.LocalDate today;
        try {
            today = java.time.LocalDate.parse(learningMapper.today());
        } catch (Exception e) {
            today = java.time.LocalDate.now();
        }
        List<Map<String, Object>> trend = new ArrayList<>();
        for (int i = 13; i >= 0; i--) {
            String day = today.minusDays(i).toString();
            Map<String, Object> row = byDate.get(day);
            long q = row == null ? 0 : num(row.get("q"));
            long c = row == null ? 0 : num(row.get("c"));
            Map<String, Object> d = new LinkedHashMap<>();
            d.put("date", day);
            d.put("label", day.substring(5));
            d.put("questions", q);
            d.put("accuracy", q == 0 ? null
                    : BigDecimal.valueOf(c * 100.0 / q).setScale(1, RoundingMode.HALF_UP));
            trend.add(d);
        }

        // ---- 题型分布：正确率的分母是"已评分"条数，简答题没评分不算错 ----
        List<Map<String, Object>> typeDist = new ArrayList<>();
        for (Map<String, Object> row : learningMapper.typeDist(userId, mode, days, crossMode, bankId)) {
            long total = num(row.get("total"));
            long graded = num(row.get("graded"));
            long hit = num(row.get("correct"));
            Map<String, Object> t = new LinkedHashMap<>();
            t.put("type", String.valueOf(row.get("type")));
            t.put("total", total);
            t.put("graded", graded);
            t.put("correct", hit);
            t.put("accuracy", graded == 0 ? null
                    : BigDecimal.valueOf(hit * 100.0 / graded).setScale(1, RoundingMode.HALF_UP));
            typeDist.add(t);
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("bankId", bankId);
        if (bankId != null) {
            Bank bank = bankMapper.selectById(bankId);
            if (bank == null || !userId.equals(bank.getOwnerId())) {
                throw new com.aisifu.common.BizException(404, "题库不存在");
            }
            data.put("bankName", bank.getName());
        } else {
            data.put("bankName", null);
        }
        data.put("range", range == null ? "TODAY" : range);
        data.put("since", days == 0 ? "今天" : days == 7 ? "近 7 天" : "全部");
        data.put("summary", summary);
        data.put("mastery", masteryBlock);
        data.put("painPoints", pain);
        data.put("strengths", strengths);
        data.put("untested", untested);
        data.put("radar", radar);
        data.put("radarTotal", radarTotal);
        data.put("radarHidden", radarTotal - radar.size());
        data.put("daily", daily);
        data.put("trend", trend);
        data.put("typeDist", typeDist);
        data.put("banks", learningMapper.byBank(userId, mode, days, crossMode, bankId));
        data.put("crossMode", true);
        return data;
    }

    /** 把同名知识点的多条掌握度记录合并成一行：按权重加权，样本相加 */
    private Map<String, Object> mergeOne(String name, List<KpMastery> group) {
        Map<String, Object> v = new LinkedHashMap<>();
        if (group.isEmpty()) {
            v.put("kpId", null);
            v.put("bankId", null);
            v.put("name", name);
            v.put("p", null);
            v.put("answered", 0);
            v.put("correct", 0);
            v.put("state", "UNTESTED");
            v.put("trend", 0);
            return v;
        }
        KpMastery dominant = group.get(0);
        double wsum = 0;
        double psum = 0;
        int answered = 0;
        int correct = 0;
        for (KpMastery m : group) {
            double w = m.getWeightSum() == null ? 0 : m.getWeightSum().doubleValue();
            wsum += w;
            psum += (m.getScoreRate() == null ? 0 : m.getScoreRate().doubleValue()) * w;
            answered += m.getAnswered() == null ? 0 : m.getAnswered();
            correct += m.getCorrect() == null ? 0 : m.getCorrect();
            if (m.getWeightSum() != null && dominant.getWeightSum() != null
                    && m.getWeightSum().compareTo(dominant.getWeightSum()) > 0) {
                dominant = m;
            }
        }
        boolean measured = group.stream().anyMatch(m -> m.getScoreRate() != null);
        double p = wsum > 0 ? psum / wsum
                : group.stream().filter(m -> m.getScoreRate() != null)
                .mapToDouble(m -> m.getScoreRate().doubleValue()).average().orElse(0);
        v.put("kpId", dominant.getKpId());
        v.put("bankId", dominant.getBankId());
        v.put("name", name);
        v.put("p", measured ? BigDecimal.valueOf(p).setScale(1, RoundingMode.HALF_UP).doubleValue() : null);
        v.put("answered", answered);
        v.put("correct", correct);
        v.put("state", measured ? dominant.getState() : "UNTESTED");
        v.put("trend", dominant.getTrend() == null ? 0 : dominant.getTrend());
        return v;
    }

    private static double numOf(Object o, double def) {
        if (o instanceof Number n) {
            return n.doubleValue();
        }
        return def;
    }

    private Map<String, Object> view(KpMastery m, Map<Long, String> names) {
        Map<String, Object> v = new LinkedHashMap<>();
        v.put("kpId", m.getKpId());
        v.put("bankId", m.getBankId());
        v.put("name", names.getOrDefault(m.getKpId(), "知识点" + m.getKpId()));
        v.put("p", m.getScoreRate() == null ? null : m.getScoreRate().doubleValue());
        v.put("answered", m.getAnswered());
        v.put("correct", m.getCorrect());
        v.put("state", m.getState());
        v.put("trend", m.getTrend());
        return v;
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    private static long num(Object o) {
        if (o == null) {
            return 0;
        }
        if (o instanceof Number n) {
            return n.longValue();
        }
        return Long.parseLong(o.toString());
    }
}
