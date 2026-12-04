package com.aisifu.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("ls_answer")
public class Answer {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long sessionId;
    private Long questionId;
    private Long userId;
    private String mode;
    private String answerJson;
    private Boolean isCorrect;
    private BigDecimal score;
    /** NULL=待评分；AUTO=规则判分；SELF=自评；AI=AI 评分；ADMIN=管理员复核 */
    private String scoreSource;
    private Integer timeSpentSec;
    private Integer pauseSec;
    private Integer wallSec;
    private Boolean isIdle;
    private LocalDateTime answeredAt;
    private LocalDateTime createdAt;
}
