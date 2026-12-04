-- =============================================================
-- V08：学习包导入次数
-- ar_import 对 (user_id, bundle_id) 唯一：同一个包只保留一条记录，
-- 重复导入时覆盖该记录并累加 import_count，用于"是否导入过"的判断。
-- =============================================================

USE `aisifu`;

ALTER TABLE `ar_import`
  ADD COLUMN `import_count` INT NOT NULL DEFAULT 0 AFTER `question_count`;
