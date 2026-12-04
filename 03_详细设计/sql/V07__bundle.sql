-- =============================================================
-- V07：学习包导出/导入
-- ar_export 补文件名；ar_import 补暂存文件路径与落地题库
-- =============================================================

USE `aisifu`;

ALTER TABLE `ar_export`
  ADD COLUMN `file_name` VARCHAR(255) NOT NULL DEFAULT '' AFTER `file_path`;

ALTER TABLE `ar_import`
  ADD COLUMN `file_path` VARCHAR(500) NOT NULL DEFAULT '' AFTER `manifest_json`,
  ADD COLUMN `bank_id` BIGINT UNSIGNED NULL AFTER `file_path`,
  ADD COLUMN `question_count` INT NOT NULL DEFAULT 0 AFTER `bank_id`;
