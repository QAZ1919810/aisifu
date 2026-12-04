package com.aisifu.service;

import com.aisifu.common.BizException;
import com.aisifu.dto.MasterySampleRow;
import com.aisifu.entity.KpMastery;
import com.aisifu.mapper.KpMasteryMapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;import java.util.stream.Collectors;

/**
 * 掌握度唯一写入口。其他模块只读 ls_kp_mastery，不得自行计算（BR-26）。
 */
@Slf4j
@Service
public class MasteryService {

    @Autowired
    private KpMasteryMapper masteryMapper;

    /** 交卷后调用：重算本次会话涉及的知识点 */
    @Transactional
    public void recalc(Long userId, String mode, Collection<Long> kpIds) {
        if (kpIds == null || kpIds.isEmpty()) {
            return;
        }
        for (Long kpId : kpIds) {
            try {
                recalcOne(userId, mode, kpId);
            } catch (Exception e) {
                // 单个知识点失败不影响交卷主流程
                log.warn("掌握度重算失败 userId={} kpId={} : {}", userId, kpId, e.getMessage());
            }
        }
    }

    public void recalcOne(Long userId, String mode, Long kpId) {
        List<MasterySampleRow> rows = masteryMapper.selectSamples(userId, mode, kpId);
        LocalDateTime now = LocalDateTime.now();

        List<MasteryCalculator.Sample> samples = new ArrayList<>();
        int correct = 0;
        Long bankId = null;
        LocalDateTime last = null;
        for (MasterySampleRow r : rows) {
            if (r.getAnsweredAt() == null) {
                continue;
            }
            BigDecimal max = r.getMaxScore() == null || r.getMaxScore().compareTo(BigDecimal.ZERO) <= 0
                    ? BigDecimal.ONE : r.getMaxScore();
            BigDecimal got = r.getScore() == null ? BigDecimal.ZERO : r.getScore();
            samples.add(new MasteryCalculator.Sample(got.divide(max, 4, java.math.RoundingMode.HALF_UP).doubleValue(),
                    r.getAnsweredAt()));
            if (Boolean.TRUE.equals(r.getIsCorrect())) {
                correct++;
            }
            if (bankId == null) {
                bankId = r.getBankId();
            }
            if (last == null || r.getAnsweredAt().isAfter(last)) {
                last = r.getAnsweredAt();
            }
        }

        MasteryCalculator.Result result = MasteryCalculator.compute(samples, now);

        KpMastery existing = masteryMapper.selectOne(Wrappers.<KpMastery>lambdaQuery()
                .eq(KpMastery::getUserId, userId)
                .eq(KpMastery::getMode, mode)
                .eq(KpMastery::getKpId, kpId));

        int trend = 0;
        if (result.p() != null && existing != null && existing.getScoreRate() != null) {
            double delta = result.p() * 100 - existing.getScoreRate().doubleValue();
            trend = Math.abs(delta) < 2 ? 0 : (delta > 0 ? 1 : -1);
        }

        KpMastery data = existing == null ? new KpMastery() : existing;
        data.setUserId(userId);
        data.setMode(mode);
        data.setKpId(kpId);
        data.setBankId(bankId);
        data.setAnswered(samples.size());
        data.setCorrect(correct);
        data.setScoreRate(result.p() == null ? null
                : BigDecimal.valueOf(result.p() * 100).setScale(1, java.math.RoundingMode.HALF_UP));
        data.setState(result.state());
        data.setWeightSum(BigDecimal.valueOf(result.weight()).setScale(4, java.math.RoundingMode.HALF_UP));
        data.setWeightedSum(BigDecimal.valueOf(result.weightedSum()).setScale(4, java.math.RoundingMode.HALF_UP));
        data.setLastAnswerAt(last);
        data.setTrend(trend);

        if (existing == null) {
            masteryMapper.insert(data);
        } else {
            masteryMapper.updateById(data);
        }
    }

    /** 读取（供统计页 / 报告 / 组卷使用，只读） */
    public List<KpMastery> listByUser(Long userId, String mode, Long bankId) {
        return masteryMapper.selectList(Wrappers.<KpMastery>lambdaQuery()
                .eq(KpMastery::getUserId, userId)
                .eq(KpMastery::getMode, mode)
                .eq(bankId != null, KpMastery::getBankId, bankId)
                .orderByAsc(KpMastery::getScoreRate));
    }

    /**
     * 学习状况专用：crossMode=1 时合并两种模式的掌握度。
     * 同一知识点在两处都有记录时，保留样本量更大的一条（更可信）。
     */
    public List<KpMastery> listForStatus(Long userId, String mode, Long bankId, int crossMode) {
        List<KpMastery> rows = masteryMapper.selectList(Wrappers.<KpMastery>lambdaQuery()
                .eq(KpMastery::getUserId, userId)
                .eq(crossMode == 0, KpMastery::getMode, mode)
                .eq(bankId != null, KpMastery::getBankId, bankId)
                .orderByAsc(KpMastery::getScoreRate));
        if (crossMode == 0) {
            return rows;
        }
        Map<Long, KpMastery> merged = new LinkedHashMap<>();
        for (KpMastery m : rows) {
            KpMastery old = merged.get(m.getKpId());
            if (old == null || nz(m.getWeightSum()).compareTo(nz(old.getWeightSum())) > 0) {
                merged.put(m.getKpId(), m);
            }
        }
        return new ArrayList<>(merged.values());
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    public Map<Long, KpMastery> mapByKp(Long userId, String mode, Long bankId) {
        return listByUser(userId, mode, bankId).stream()
                .collect(Collectors.toMap(KpMastery::getKpId, m -> m, (a, b) -> a));
    }

    /** 掌握度 0~1；未测返回 null（不允许用 0 冒充） */
    public Double pOf(KpMastery m) {
        if (m == null || m.getScoreRate() == null) {
            return null;
        }
        return m.getScoreRate().doubleValue() / 100.0;
    }

    public void requireTested(KpMastery m) {
        if (m == null || "UNTESTED".equals(m.getState())) {
            throw new BizException("该知识点样本不足，暂时无法判断掌握度");
        }
    }
}
