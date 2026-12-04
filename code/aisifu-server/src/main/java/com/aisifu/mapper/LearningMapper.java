package com.aisifu.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

/**
 * 时间边界交给数据库算（CURDATE / NOW），避免 JVM 与 MySQL 时区不一致。
 * days: 0=今天，7=近7天，36500=全部
 * crossMode: 1 表示允许跨模式读（AI 模式 + 用户授权时，可读经典模式记录）
 */
@Mapper
public interface LearningMapper {

    String SCOPE = """
               AND (#{crossMode} = 1 OR a.mode = #{mode})
               AND (#{bankId} IS NULL OR EXISTS (
                     SELECT 1 FROM ls_session s
                      WHERE s.id = a.session_id AND s.bank_id = #{bankId}))
               AND a.answered_at >= (CASE WHEN #{days} = 0 THEN CURDATE()
                                          ELSE DATE_SUB(NOW(), INTERVAL #{days} DAY) END)
            """;

    @Select("""
            SELECT COUNT(*) AS q,
                   COALESCE(SUM(CASE WHEN a.is_correct = 1 THEN 1 ELSE 0 END), 0) AS c,
                   COALESCE(SUM(a.time_spent_sec), 0) AS sec
              FROM ls_answer a
             WHERE a.user_id = #{userId}
            """ + SCOPE)
    Map<String, Object> summary(@Param("userId") Long userId,
                                @Param("mode") String mode,
                                @Param("days") int days,
                                @Param("crossMode") int crossMode,
                                @Param("bankId") Long bankId);

    @Select("""
            SELECT COUNT(DISTINCT kp.kp_id) AS kp
              FROM ls_answer a
              JOIN qb_question_kp kp ON kp.question_id = a.question_id
             WHERE a.user_id = #{userId}
            """ + SCOPE)
    Integer kpCovered(@Param("userId") Long userId,
                      @Param("mode") String mode,
                      @Param("days") int days,
                      @Param("crossMode") int crossMode,
                      @Param("bankId") Long bankId);

    @Select("""
            SELECT DATE_FORMAT(a.answered_at, '%m-%d') AS d,
                   COUNT(*) AS q,
                   COALESCE(SUM(CASE WHEN a.is_correct = 1 THEN 1 ELSE 0 END), 0) AS c
              FROM ls_answer a
             WHERE a.user_id = #{userId}
            """ + SCOPE + """
             GROUP BY DATE_FORMAT(a.answered_at, '%m-%d')
             ORDER BY MIN(a.answered_at)
            """)
    List<Map<String, Object>> daily(@Param("userId") Long userId,
                                    @Param("mode") String mode,
                                    @Param("days") int days,
                                    @Param("crossMode") int crossMode,
                                    @Param("bankId") Long bankId);

    @Select("""
            SELECT b.id AS bankId, b.name AS name, COUNT(*) AS q
              FROM ls_answer a
              JOIN qb_question q ON q.id = a.question_id
              JOIN qb_bank b ON b.id = q.bank_id
             WHERE a.user_id = #{userId}
            """ + SCOPE + """
             GROUP BY b.id, b.name
             ORDER BY q DESC
            """)
    List<Map<String, Object>> byBank(@Param("userId") Long userId,
                                     @Param("mode") String mode,
                                     @Param("days") int days,
                                     @Param("crossMode") int crossMode,
                                     @Param("bankId") Long bankId);

    /** 数据库的"今天"，用于补齐趋势图的日期轴（不用 JVM 的日期，避免时区偏差） */
    @Select("SELECT DATE_FORMAT(CURDATE(), '%Y-%m-%d')")
    String today();

    @Select("""
            SELECT DATE_FORMAT(a.answered_at, '%Y-%m-%d') AS d,
                   COUNT(*) AS q,
                   COALESCE(SUM(CASE WHEN a.is_correct = 1 THEN 1 ELSE 0 END), 0) AS c
              FROM ls_answer a
             WHERE a.user_id = #{userId}
            """ + SCOPE + """
             GROUP BY DATE_FORMAT(a.answered_at, '%Y-%m-%d')
             ORDER BY MIN(a.answered_at)
            """)
    List<Map<String, Object>> dailyFull(@Param("userId") Long userId,
                                        @Param("mode") String mode,
                                        @Param("days") int days,
                                        @Param("crossMode") int crossMode,
                                        @Param("bankId") Long bankId);

    /**
     * 题型分布：已评分的作答才计入正确率（简答题未评分不算错）。
     * graded = 已评分条数，accuracy 的分母用它。
     */
    @Select("""
            SELECT q.type AS type,
                   COUNT(*) AS total,
                   COALESCE(SUM(CASE WHEN a.score_source IS NOT NULL AND a.is_correct = 1
                                     THEN 1 ELSE 0 END), 0) AS correct,
                   COALESCE(SUM(CASE WHEN a.score_source IS NOT NULL THEN 1 ELSE 0 END), 0) AS graded
              FROM ls_answer a
              JOIN qb_question q ON q.id = a.question_id
             WHERE a.user_id = #{userId}
            """ + SCOPE + """
             GROUP BY q.type
             ORDER BY total DESC
            """)
    List<Map<String, Object>> typeDist(@Param("userId") Long userId,
                                       @Param("mode") String mode,
                                       @Param("days") int days,
                                       @Param("crossMode") int crossMode,
                                       @Param("bankId") Long bankId);
}
