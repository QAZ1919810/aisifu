package com.aisifu.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * 掌握度计算：指数衰减加权 + Beta 平滑。
 * 规则见 03_详细设计/02_掌握度与自适应出题.md，改动请同步文档。
 */
public final class MasteryCalculator {

    /** 时间半衰期：7 天前作答权重减半 */
    public static final double HALF_LIFE_DAYS = 7.0;
    /** Beta 先验：等价于"做过 4 题、2 对 2 错" */
    public static final double ALPHA = 2.0;
    public static final double BETA = 2.0;
    /** 有效样本量下限，低于此值一律"未测" */
    public static final double MIN_WEIGHT = 2.0;
    /** 判定已掌握：p 与有效样本量双门槛 */
    public static final double MASTER_P = 0.85;
    public static final double MASTER_WEIGHT = 12.0;
    public static final double LEARNING_P = 0.60;

    public record Sample(double scoreRate, LocalDateTime answeredAt) {
    }

    public record Result(Double p, double weight, double weightedSum, int answered, String state) {
    }

    private MasteryCalculator() {
    }

    public static Result compute(List<Sample> samples, LocalDateTime now) {
        double weightedSum = 0;
        double weightSum = 0;
        int correct = 0;
        for (Sample s : samples) {
            double days = Math.max(0, ChronoUnit.SECONDS.between(s.answeredAt(), now) / 86400.0);
            double w = Math.pow(0.5, days / HALF_LIFE_DAYS);
            double rate = clamp01(s.scoreRate());
            weightedSum += w * rate;
            weightSum += w;
            if (rate >= 0.999) {
                correct++;
            }
        }
        double p = (weightedSum + ALPHA) / (weightSum + ALPHA + BETA);
        String state = stateOf(p, weightSum);
        Double stored = weightSum < MIN_WEIGHT ? null : round(p, 4);
        return new Result(stored, weightSum, weightedSum, samples.size(), state);
    }

    public static String stateOf(double p, double weight) {
        if (weight < MIN_WEIGHT) {
            return "UNTESTED";
        }
        if (p >= MASTER_P && weight >= MASTER_WEIGHT) {
            return "MASTERED";
        }
        if (p >= LEARNING_P) {
            return "LEARNING";
        }
        return "WEAK";
    }

    public static double round(double v, int scale) {
        return BigDecimal.valueOf(v).setScale(scale, RoundingMode.HALF_UP).doubleValue();
    }

    private static double clamp01(double v) {
        if (Double.isNaN(v)) {
            return 0;
        }
        return Math.min(1, Math.max(0, v));
    }
}
