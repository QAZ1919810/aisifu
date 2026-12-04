package com.aisifu.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("qb_question")
public class Question {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long bankId;
    private Long groupId;
    private String type;
    private String stem;
    private String optionsJson;
    private String answerJson;
    private String analysis;
    private Integer difficulty;
    private BigDecimal score;
    private String source;
    private String origin;
    private String stemHash;
    private Integer version;
    private String status;
    private Integer answerCount;
    private Integer correctCount;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Integer deleted;
}
