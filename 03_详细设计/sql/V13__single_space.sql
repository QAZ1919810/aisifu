-- =============================================================
-- V13：取消双模式，收敛为单一学习空间
--
-- 背景：v1.0 验证后发现"经典 / AI 双模式"带来的是数据被切两半、
-- 用户要理解模式概念，而 AI 只是增强能力，不需要独立数据空间。
--
-- 策略（未上架，允许丢弃一套学习痕迹）：
--   1. 保留原 AI 模式的学习数据（含报告、AI 评分），丢弃经典模式的会话/错题等痕迹；
--   2. 所有 mode 统一写为 DEFAULT；
--   3. 题库、题目、知识点、导入记录全部保留，不受影响。
-- =============================================================

USE `aisifu`;

-- 1) 丢弃经典模式的学习痕迹
DELETE FROM `ls_answer` WHERE `mode` = 'CLASSIC';

DELETE sq FROM `ls_session_question` sq
  JOIN `ls_session` s ON s.id = sq.session_id
 WHERE s.`mode` = 'CLASSIC';

DELETE FROM `ls_session`     WHERE `mode` = 'CLASSIC';
DELETE FROM `ls_wrong_book`  WHERE `mode` = 'CLASSIC';
DELETE FROM `ls_favorite`    WHERE `mode` = 'CLASSIC';
DELETE FROM `ls_kp_mastery`  WHERE `mode` = 'CLASSIC';
DELETE FROM `qb_bank_load`   WHERE `mode` = 'CLASSIC';

-- 2) 剩余数据统一为单一空间
UPDATE `ls_session`         SET `mode` = 'DEFAULT' WHERE `mode` = 'AI';
UPDATE `ls_answer`          SET `mode` = 'DEFAULT' WHERE `mode` = 'AI';
UPDATE `ls_wrong_book`      SET `mode` = 'DEFAULT' WHERE `mode` = 'AI';
UPDATE `ls_favorite`        SET `mode` = 'DEFAULT' WHERE `mode` = 'AI';
UPDATE `ls_kp_mastery`      SET `mode` = 'DEFAULT' WHERE `mode` = 'AI';
UPDATE `qb_bank_load`       SET `mode` = 'DEFAULT' WHERE `mode` = 'AI';
UPDATE `ai_generated_doc`   SET `mode` = 'DEFAULT' WHERE `mode` = 'AI';
UPDATE `fb_question_report` SET `mode` = 'DEFAULT' WHERE `mode` = 'AI';
UPDATE `fb_grade_appeal`    SET `mode` = 'DEFAULT' WHERE `mode` = 'AI';

-- 3) 用户不再有"当前模式"
UPDATE `sys_user` SET `current_mode` = 'DEFAULT';
ALTER TABLE `sys_user`
  MODIFY COLUMN `current_mode` VARCHAR(10) NOT NULL DEFAULT 'DEFAULT'
  COMMENT '保留兼容：单空间后固定 DEFAULT';
