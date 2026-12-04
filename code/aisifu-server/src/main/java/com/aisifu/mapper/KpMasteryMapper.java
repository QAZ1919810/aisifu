package com.aisifu.mapper;

import com.aisifu.dto.MasterySampleRow;
import com.aisifu.entity.KpMastery;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface KpMasteryMapper extends BaseMapper<KpMastery> {

    /**
     * 取某知识点下该用户的全部有效作答样本。
     * 过滤 is_idle=1（挂机）样本，避免污染掌握度。
     */
    @Select("""
            SELECT kp.kp_id       AS kpId,
                   q.bank_id      AS bankId,
                   a.score        AS score,
                   sq.score       AS maxScore,
                   a.is_correct   AS isCorrect,
                   a.is_idle      AS isIdle,
                   a.answered_at  AS answeredAt
              FROM ls_answer a
              JOIN ls_session_question sq ON sq.session_id = a.session_id AND sq.question_id = a.question_id
              JOIN qb_question_kp kp     ON kp.question_id = a.question_id
              JOIN qb_question q         ON q.id = a.question_id
             WHERE a.user_id = #{userId}
               AND a.mode = #{mode}
               AND kp.kp_id = #{kpId}
               AND (a.is_idle IS NULL OR a.is_idle = 0)
            """)
    List<MasterySampleRow> selectSamples(@Param("userId") Long userId,
                                         @Param("mode") String mode,
                                         @Param("kpId") Long kpId);
}
