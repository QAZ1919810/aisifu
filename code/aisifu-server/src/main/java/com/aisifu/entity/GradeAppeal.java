package com.aisifu.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 主观题评分申诉（fb_grade_appeal） */
@Data
@TableName("fb_grade_appeal")
public class GradeAppeal {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private String mode;
    private Long sessionId;
    private Long questionId;
    private Long answerId;
    private BigDecimal scoreBefore;
    private BigDecimal scoreMax;
    private BigDecimal scoreAfter;
    private String reason;
    private String status;
    private String adminNote;
    private Long handledBy;
    private LocalDateTime handledAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
