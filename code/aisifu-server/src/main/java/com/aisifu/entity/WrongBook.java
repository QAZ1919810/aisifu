package com.aisifu.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("ls_wrong_book")
public class WrongBook {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private String mode;
    private Long bankId;
    private Long questionId;
    private Integer wrongCount;
    private LocalDateTime lastWrongAt;
    private String mastery;
    private Integer reviewStage;
    private LocalDateTime nextReviewAt;
    private LocalDateTime lastReviewAt;
    private String reason;
    private String note;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
