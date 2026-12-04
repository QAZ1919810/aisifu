package com.aisifu.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("ls_kp_mastery")
public class KpMastery {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private String mode;
    private Long bankId;
    private Long kpId;
    private Integer answered;
    private Integer correct;
    private BigDecimal scoreRate;
    private String state;
    private BigDecimal weightSum;
    private BigDecimal weightedSum;
    private LocalDateTime lastAnswerAt;
    private Integer trend;
    private LocalDateTime updatedAt;
}
