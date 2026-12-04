package com.aisifu.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 学习包导出记录 */
@Data
@TableName("ar_export")
public class BundleExport {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private String bundleId;
    private String scope;
    private String countsJson;
    private String filePath;
    private String fileName;
    private Long fileSize;
    private String status;
    private LocalDateTime expireAt;
    private LocalDateTime createdAt;
}
