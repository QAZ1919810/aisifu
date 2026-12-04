package com.aisifu.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;

@Data
@TableName("ls_session_question")
public class SessionQuestion {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long sessionId;
    private Long questionId;
    private Long groupId;
    private Integer questionVersion;
    private Integer sortNo;
    private BigDecimal score;
    /** 1=标记待回看（属于本场，不影响题目本身） */
    private Integer marked;
}
