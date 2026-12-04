-- =============================================================
-- V11：主观题评分申诉
-- 用户对自评 / AI 评分有异议时提交申诉，管理员复核后可维持、改分或驳回。
-- 改分不新建作答记录，而是回写 ls_answer（score_source=ADMIN），
-- 再走 PracticeService.applyEssayScore 重算成绩、错题与掌握度。
-- =============================================================

USE `aisifu`;

CREATE TABLE IF NOT EXISTS `fb_grade_appeal` (
  `id`           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `user_id`      BIGINT UNSIGNED NOT NULL,
  `mode`         VARCHAR(10)     NOT NULL,
  `session_id`   BIGINT UNSIGNED NOT NULL,
  `question_id`  BIGINT UNSIGNED NOT NULL,
  `answer_id`    BIGINT UNSIGNED NOT NULL,
  `score_before` DECIMAL(5,1)    NOT NULL DEFAULT 0.0 COMMENT '申诉时的分数',
  `score_max`    DECIMAL(5,1)    NOT NULL DEFAULT 0.0 COMMENT '本题满分',
  `score_after`  DECIMAL(5,1)    NULL COMMENT '复核后分数；未改分时等于 before',
  `reason`       VARCHAR(500)    NOT NULL DEFAULT '' COMMENT '用户诉求',
  `status`       VARCHAR(20)     NOT NULL DEFAULT 'OPEN' COMMENT 'OPEN/UPHELD/ADJUSTED/REJECTED',
  `admin_note`   VARCHAR(500)    NOT NULL DEFAULT '',
  `handled_by`   BIGINT UNSIGNED NULL,
  `handled_at`   DATETIME(3)     NULL,
  `created_at`   DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `updated_at`   DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  KEY `idx_user_time` (`user_id`, `created_at`),
  KEY `idx_status_time` (`status`, `created_at`),
  KEY `idx_answer` (`answer_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='主观题评分申诉';

ALTER TABLE `ls_answer`
  MODIFY COLUMN `score_source` VARCHAR(10) NULL
  COMMENT 'NULL=待评分；AUTO=规则判分；SELF=自评；AI=AI 评分；ADMIN=管理员复核';
