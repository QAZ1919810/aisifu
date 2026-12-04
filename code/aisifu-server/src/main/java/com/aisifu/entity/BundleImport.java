package com.aisifu.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 学习包导入记录：先落 STAGED（已校验待确认），再落 IMPORTED */
@Data
@TableName("ar_import")
public class BundleImport {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private String bundleId;
    private Integer schemaVersion;
    private String sourceNickname;
    private String manifestJson;
    private String filePath;
    private Long bankId;
    private Integer questionCount;
    private Integer importCount;
    private String status;
    private Integer progress;
    private String mappingJson;
    private String errorMsg;
    private LocalDateTime createdAt;
    private LocalDateTime finishedAt;
}
