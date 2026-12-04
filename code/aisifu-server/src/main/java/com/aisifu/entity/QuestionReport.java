package com.aisifu.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 用户对题目的报错反馈（fb_question_report） */
@Data
@TableName("fb_question_report")
public class QuestionReport {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private Long bankId;
    private Long questionId;
    private Long sessionId;
    private String mode;
    private String category;
    private String detail;
    private String status;
    private String adminNote;
    private Long handledBy;
    private LocalDateTime handledAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
