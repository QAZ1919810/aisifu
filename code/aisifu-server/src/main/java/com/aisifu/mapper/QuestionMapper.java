package com.aisifu.mapper;

import com.aisifu.entity.Question;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface QuestionMapper extends BaseMapper<Question> {

    @Select("SELECT kp_id FROM qb_question_kp WHERE question_id = #{questionId}")
    List<Long> findKpIds(@Param("questionId") Long questionId);

    @Select("SELECT question_id FROM qb_question_kp WHERE kp_id = #{kpId}")
    List<Long> findQuestionIdsByKp(@Param("kpId") Long kpId);

    @Insert("INSERT IGNORE INTO qb_question_kp(question_id, kp_id) VALUES(#{questionId}, #{kpId})")
    void linkKp(@Param("questionId") Long questionId, @Param("kpId") Long kpId);

    @Delete("DELETE FROM qb_question_kp WHERE question_id = #{questionId}")
    void unlinkAllKp(@Param("questionId") Long questionId);

    /** 重算某题库下每个知识点的题目数（导入后、增删题后调用） */
    @Update("""
            UPDATE qb_knowledge_point kp
               SET kp.question_count = (
                     SELECT COUNT(*) FROM qb_question_kp qk
                       JOIN qb_question q ON q.id = qk.question_id AND q.deleted = 0
                      WHERE qk.kp_id = kp.id)
             WHERE kp.bank_id = #{bankId}
            """)
    void recountKp(@Param("bankId") Long bankId);
}
