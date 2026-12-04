-- =============================================================
-- V12：作答页"标记待回看"
-- 标记属于某一场练习里的某道题（不是题目本身），
-- 所以放在 ls_session_question 上；交卷后保留，仅作答中可改。
-- =============================================================

USE `aisifu`;

ALTER TABLE `ls_session_question`
  ADD COLUMN `marked` TINYINT NOT NULL DEFAULT 0 COMMENT '1=标记待回看' AFTER `score`;
