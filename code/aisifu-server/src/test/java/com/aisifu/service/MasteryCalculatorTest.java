package com.aisifu.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 掌握度算法单测。用例与 03_详细设计/02_掌握度与自适应出题.md 第八节一一对应。
 */
class MasteryCalculatorTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 2, 12, 0);

    private List<MasteryCalculator.Sample> samples(int count, double rate, LocalDateTime at) {
        List<MasteryCalculator.Sample> list = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            list.add(new MasteryCalculator.Sample(rate, at));
        }
        return list;
    }

    @Test
    @DisplayName("无作答：未测，且不返回百分比")
    void noSample() {
        MasteryCalculator.Result r = MasteryCalculator.compute(Collections.emptyList(), NOW);
        assertNull(r.p(), "无样本时不得返回分数");
        assertEquals("UNTESTED", r.state());
    }

    @Test
    @DisplayName("1 题做对：后验约 0.60，但有效样本不足，对外不返回分数")
    void oneCorrect() {
        MasteryCalculator.Result r = MasteryCalculator.compute(samples(1, 1.0, NOW), NOW);
        assertNull(r.p(), "有效样本 <2 题不得给出百分比");
        assertEquals("UNTESTED", r.state());
        assertTrue(r.weight() < MasteryCalculator.MIN_WEIGHT);
    }

    @Test
    @DisplayName("2 题做对：复习中")
    void twoCorrect() {
        MasteryCalculator.Result r = MasteryCalculator.compute(samples(2, 1.0, NOW), NOW);
        assertEquals(0.6667, r.p(), 0.001);
        assertEquals("LEARNING", r.state());
    }

    @Test
    @DisplayName("10 题全对：复习中（有效样本未达 12）")
    void tenCorrect() {
        MasteryCalculator.Result r = MasteryCalculator.compute(samples(10, 1.0, NOW), NOW);
        assertEquals(0.8571, r.p(), 0.001);
        assertEquals("LEARNING", r.state());
    }

    @Test
    @DisplayName("20 题全对：已掌握")
    void twentyCorrect() {
        MasteryCalculator.Result r = MasteryCalculator.compute(samples(20, 1.0, NOW), NOW);
        assertEquals(0.9167, r.p(), 0.001);
        assertEquals("MASTERED", r.state());
    }

    @Test
    @DisplayName("10 题全错：薄弱")
    void allWrong() {
        MasteryCalculator.Result r = MasteryCalculator.compute(samples(10, 0.0, NOW), NOW);
        assertEquals(0.1429, r.p(), 0.001);
        assertEquals("WEAK", r.state());
    }

    @Test
    @DisplayName("时间衰减：30 天前全对 + 今天连错 2 题 → 掉到薄弱")
    void decayOverTime() {
        List<MasteryCalculator.Sample> list = new ArrayList<>(samples(10, 1.0, NOW.minusDays(30)));
        list.addAll(samples(2, 0.0, NOW));
        MasteryCalculator.Result r = MasteryCalculator.compute(list, NOW);
        assertEquals(0.3858, r.p(), 0.005);
        assertEquals("WEAK", r.state());

        // 同一批题如果都发生在今天，结论应明显更好，证明时间衰减生效
        List<MasteryCalculator.Sample> fresh = new ArrayList<>(samples(10, 1.0, NOW));
        fresh.addAll(samples(2, 0.0, NOW));
        MasteryCalculator.Result r2 = MasteryCalculator.compute(fresh, NOW);
        assertTrue(r2.p() > r.p() + 0.3, "近期作答应显著提升掌握度");
    }

    @Test
    @DisplayName("样本量随衰减下降：20 题全对过 30 天后不再是已掌握")
    void weightDecays() {
        MasteryCalculator.Result fresh = MasteryCalculator.compute(samples(20, 1.0, NOW), NOW);
        MasteryCalculator.Result stale = MasteryCalculator.compute(samples(20, 1.0, NOW.minusDays(30)), NOW);
        assertEquals("MASTERED", fresh.state());
        assertNotEquals("MASTERED", stale.state(), "沉睡 30 天后应退出已掌握");
    }
}
