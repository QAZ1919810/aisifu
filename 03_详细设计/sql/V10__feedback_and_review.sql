-- =============================================================
-- V10：题目报错反馈 + 错题复做时间戳
-- 1) fb_question_report：用户对"这题有问题"的反馈，管理员统一处理；
--    AI 生成题被采纳后可直接下架（质量闸门）。
-- 2) ls_wrong_book.last_review_at：记录最近一次复做时间，用于错题本展示。
-- 复做间隔沿用 design 约定：阶段 0~3 对应 1/3/7/15 天，第 4 次答对即判定已掌握。
-- =============================================================

USE `aisifu`;

ALTER TABLE `ls_wrong_book`
  ADD COLUMN `last_review_at` DATETIME(3) NULL COMMENT '最近一次复做时间' AFTER `next_review_at`;

CREATE TABLE IF NOT EXISTS `fb_question_report` (
  `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `user_id`     BIGINT UNSIGNED NOT NULL,
  `bank_id`     BIGINT UNSIGNED NOT NULL,
  `question_id` BIGINT UNSIGNED NOT NULL,
  `session_id`  BIGINT UNSIGNED NULL COMMENT '从哪场练习发现的，可为空',
  `mode`        VARCHAR(10)     NOT NULL DEFAULT 'CLASSIC',
  `category`    VARCHAR(20)     NOT NULL DEFAULT 'OTHER'
                COMMENT 'WRONG_ANSWER/STEM_ERROR/WRONG_KP/ANALYSIS_BAD/DUPLICATE/OTHER',
  `detail`      VARCHAR(1000)   NOT NULL DEFAULT '',
  `status`      VARCHAR(20)     NOT NULL DEFAULT 'OPEN'
                COMMENT 'OPEN/ACCEPTED/REJECTED/FIXED',
  `admin_note`  VARCHAR(500)    NOT NULL DEFAULT '',
  `handled_by`  BIGINT UNSIGNED NULL,
  `handled_at`  DATETIME(3)     NULL,
  `created_at`  DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `updated_at`  DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  KEY `idx_status_time` (`status`, `created_at`),
  KEY `idx_question` (`question_id`),
  KEY `idx_user_time` (`user_id`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='题目报错反馈';
