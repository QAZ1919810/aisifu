package com.aisifu.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("ai_user_key")
public class AiUserKey {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private String provider;
    private String baseUrl;
    private String model;
    private String keyCipher;
    private String keyMask;
    private Integer status;
    private LocalDateTime lastTestAt;
    private Integer lastTestOk;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
