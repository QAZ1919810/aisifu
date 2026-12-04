package com.aisifu.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface FavoriteMapper {

    @Select("SELECT question_id FROM ls_favorite WHERE user_id = #{userId} AND mode = #{mode} AND bank_id = #{bankId}")
    List<Long> findQuestionIds(@Param("userId") Long userId, @Param("mode") String mode,
                               @Param("bankId") Long bankId);

    @Select("SELECT COUNT(*) FROM ls_favorite WHERE user_id = #{userId} AND mode = #{mode} AND bank_id = #{bankId}")
    long count(@Param("userId") Long userId, @Param("mode") String mode, @Param("bankId") Long bankId);
}
