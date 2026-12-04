package com.aisifu.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 掌握度重算所需的原始样本行 */
@Data
public class MasterySampleRow {
    private Long kpId;
    private Long bankId;
    private BigDecimal score;
    private BigDecimal maxScore;
    private Boolean isCorrect;
    private Boolean isIdle;
    private LocalDateTime answeredAt;
}
