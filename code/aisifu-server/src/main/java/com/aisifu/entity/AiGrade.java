package com.aisifu.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** AI 辅助评分结果（一条作答可多次评分，取最新一条） */
@Data
@TableName("ls_ai_grade")
public class AiGrade {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long answerId;
    private BigDecimal score;
    private BigDecimal scoreMin;
    private BigDecimal scoreMax;
    private String level;
    private String hitPoints;
    private String missPoints;
    private String wrongPoints;
    private String comment;
    private String suggestions;
    private String referenceAnswer;
    private String confidence;
    private String rubricSource;
    private String model;
    private String promptVersion;
    private Integer tokensIn;
    private Integer tokensOut;
    private Integer latencyMs;
    private String status;
    private String rawResponse;
    private LocalDateTime createdAt;
}
