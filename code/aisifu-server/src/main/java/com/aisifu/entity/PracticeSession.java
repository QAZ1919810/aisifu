package com.aisifu.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("ls_session")
public class PracticeSession {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private String mode;
    private Long bankId;
    private String practiceType;
    private String scopeType;
    private String scopeJson;
    private String targetUnit;
    private Integer targetCount;
    private Integer actualCount;
    private Integer groupCount;
    private Integer timeLimitSec;
    private Integer durationSec;
    private Integer pausedSec;
    private Integer pauseCount;
    private String status;
    private BigDecimal scoreTotal;
    private BigDecimal scoreGot;
    private Integer correctCount;
    private LocalDateTime startedAt;
    private LocalDateTime submittedAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Integer deleted;
}
