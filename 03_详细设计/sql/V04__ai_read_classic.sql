-- =============================================================
-- V04：AI 只读授权（D-18 / FR-AI-12）
-- 允许 AI 模式读取经典模式的学习记录，用于生成报告
-- =============================================================

USE `aisifu`;

ALTER TABLE `sys_user_setting`
  ADD COLUMN `ai_read_classic` TINYINT NOT NULL DEFAULT 0
  COMMENT '1 表示允许 AI 只读分析经典模式记录';
