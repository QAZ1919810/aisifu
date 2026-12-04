package com.aisifu.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("qb_knowledge_point")
public class KnowledgePoint {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long bankId;
    private Long parentId;
    private String name;
    private String code;
    private Integer level;
    private Integer sortNo;
    private Integer questionCount;
    private LocalDateTime createdAt;
    private Integer deleted;
}
