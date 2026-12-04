package com.aisifu.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("ai_generated_doc")
public class AiGeneratedDoc {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private String mode;
    private String docType;
    private String title;
    private String content;
    private String sourceJson;
    private String status;
    private Integer tokens;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Integer deleted;
}
