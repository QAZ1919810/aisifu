package com.aisifu.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 导入任务：一次上传对应一条，解析结果与校对结果都挂在这里 */
@Data
@TableName("im_task")
public class ImTask {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private Long bankId;
    private String fileName;
    private String filePath;
    private String fileHash;
    private Long fileSize;
    /** EXCEL / TEXT / CSV */
    private String sourceType;
    /** PARSED / COMMITTED / FAILED */
    private String status;
    private Integer progress;
    private String parsedText;
    private String blocksJson;
    private String structuredJson;
    private Integer blockCount;
    private Integer needReviewCount;
    private Integer tokens;
    private String errorMsg;
    private LocalDateTime createdAt;
    private LocalDateTime finishedAt;
}
