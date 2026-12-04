package com.aisifu.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("sys_user_setting")
public class UserSetting {
    @TableId(value = "user_id", type = IdType.INPUT)
    private Long userId;
    private Integer defaultCount;
    private String defaultUnit;
    private Integer autoAnalysis;
    private String theme;
    private Integer aiReadClassic;
    private LocalDateTime updatedAt;
}
