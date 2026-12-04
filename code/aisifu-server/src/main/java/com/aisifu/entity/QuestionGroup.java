package com.aisifu.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("qb_question_group")
public class QuestionGroup {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long bankId;
    private Long kpId;
    private String title;
    private String material;
    private String materialType;
    private Integer subCount;
    private LocalDateTime createdAt;
    private Integer deleted;
}
