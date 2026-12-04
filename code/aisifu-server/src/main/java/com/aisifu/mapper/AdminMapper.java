package com.aisifu.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

/** 管理后台用的聚合查询（只读） */
@Mapper
public interface AdminMapper {

    @Select("""
            SELECT
              (SELECT COUNT(*) FROM sys_user WHERE deleted = 0) AS users,
              (SELECT COUNT(*) FROM sys_user WHERE deleted = 0 AND status = 1) AS activeUsers,
              (SELECT COUNT(*) FROM sys_user WHERE deleted = 0 AND role IN ('ADMIN','SUPER_ADMIN')) AS admins,
              (SELECT COUNT(*) FROM qb_bank WHERE deleted = 0 AND is_template = 1) AS templateBanks,
              (SELECT COUNT(*) FROM qb_bank WHERE deleted = 0 AND is_template = 0) AS userBanks,
              (SELECT COUNT(*) FROM qb_question WHERE deleted = 0) AS questions,
              (SELECT COUNT(*) FROM ls_session) AS sessions,
              (SELECT COUNT(*) FROM ls_answer WHERE answered_at >= CURDATE()) AS todayAnswers,
              (SELECT COUNT(DISTINCT user_id) FROM ls_answer WHERE answered_at >= CURDATE()) AS todayUsers,
              (SELECT COUNT(*) FROM fb_question_report WHERE status = 'OPEN') AS openReports,
              (SELECT COUNT(*) FROM fb_grade_appeal WHERE status = 'OPEN') AS openAppeals,
              (SELECT COUNT(*) FROM ai_generated_doc) AS reports
            """)
    Map<String, Object> overview();

    @Select("""
            SELECT s.id, s.user_id AS userId, u.nickname, u.username,
                   s.bank_id AS bankId, b.name AS bankName,
                   s.mode, s.practice_type AS practiceType, s.status,
                   s.actual_count AS actualCount, s.score_got AS scoreGot, s.score_total AS scoreTotal,
                   s.correct_count AS correctCount, s.duration_sec AS durationSec,
                   s.started_at AS startedAt, s.submitted_at AS submittedAt
              FROM ls_session s
              LEFT JOIN sys_user u ON u.id = s.user_id
              LEFT JOIN qb_bank b ON b.id = s.bank_id
             ORDER BY s.id DESC
             LIMIT #{offset}, #{size}
            """)
    List<Map<String, Object>> sessions(@Param("offset") int offset, @Param("size") int size);

    @Select("SELECT COUNT(*) FROM ls_session")
    long sessionCount();
}
