-- =============================================================
-- 埃思辅（AI师父）数据库初始化脚本
-- 版本：V01   MySQL 8.0+
-- 说明：
--   1. 不使用物理外键，靠应用层 + 索引保证引用完整性（理由见设计文档）
--   2. 统一 utf8mb4 / utf8mb4_0900_ai_ci
--   3. 业务表均带 created_at / updated_at / deleted（逻辑删除）
--   4. 表前缀区分限界上下文：sys_ 支撑 / qb_ 内容 / ls_ 学习 / ai_ AI / im_ 导入 / ar_ 档案 / fb_ 反馈
-- =============================================================

CREATE DATABASE IF NOT EXISTS `aisifu`
  DEFAULT CHARACTER SET utf8mb4
  COLLATE utf8mb4_0900_ai_ci;

USE `aisifu`;

SET NAMES utf8mb4;

-- -------------------------------------------------------------
-- 支撑上下文
-- -------------------------------------------------------------

DROP TABLE IF EXISTS `sys_user`;
CREATE TABLE `sys_user` (
  `id`            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  `username`      VARCHAR(50)     NOT NULL                COMMENT '登录名',
  `email`         VARCHAR(120)    NULL                    COMMENT '邮箱，可为空',
  `password_hash` VARCHAR(100)    NOT NULL                COMMENT 'BCrypt 哈希',
  `nickname`      VARCHAR(50)     NOT NULL DEFAULT ''     COMMENT '昵称',
  `avatar`        VARCHAR(255)    NOT NULL DEFAULT ''     COMMENT '头像地址',
  `role`          VARCHAR(20)     NOT NULL DEFAULT 'STUDENT' COMMENT 'STUDENT/CONTENT_ADMIN/SUPER_ADMIN',
  `current_mode`  VARCHAR(10)     NOT NULL DEFAULT 'CLASSIC' COMMENT 'CLASSIC/AI，同一时间只有一种',
  `status`        TINYINT         NOT NULL DEFAULT 1      COMMENT '1 正常 0 禁用',
  `last_login_at` DATETIME(3)     NULL                    COMMENT '最近登录',
  `created_at`    DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `updated_at`    DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  `deleted`       TINYINT         NOT NULL DEFAULT 0      COMMENT '逻辑删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_username` (`username`),
  UNIQUE KEY `uk_email` (`email`),
  KEY `idx_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户';

DROP TABLE IF EXISTS `sys_user_setting`;
CREATE TABLE `sys_user_setting` (
  `user_id`          BIGINT UNSIGNED NOT NULL COMMENT '用户 ID，主键即外键',
  `default_count`    SMALLINT        NOT NULL DEFAULT 20 COMMENT '默认题量',
  `default_unit`     VARCHAR(10)     NOT NULL DEFAULT 'QUESTION' COMMENT 'QUESTION/GROUP',
  `auto_analysis`    TINYINT         NOT NULL DEFAULT 1  COMMENT '答题后自动展示解析',
  `theme`            VARCHAR(10)     NOT NULL DEFAULT 'light',
  `updated_at`       DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户偏好';

DROP TABLE IF EXISTS `sys_audit_log`;
CREATE TABLE `sys_audit_log` (
  `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `admin_id`    BIGINT UNSIGNED NOT NULL COMMENT '操作的管理员',
  `action`      VARCHAR(50)     NOT NULL COMMENT 'CREATE/UPDATE/DELETE/DISABLE/REVIEW...',
  `target_type` VARCHAR(50)     NOT NULL COMMENT '目标对象类型',
  `target_id`   BIGINT UNSIGNED NULL,
  `before_json` JSON            NULL,
  `after_json`  JSON            NULL,
  `ip`          VARCHAR(45)     NOT NULL DEFAULT '',
  `created_at`  DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  KEY `idx_admin_time` (`admin_id`, `created_at`),
  KEY `idx_target` (`target_type`, `target_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='后台操作审计';

DROP TABLE IF EXISTS `sys_notification`;
CREATE TABLE `sys_notification` (
  `id`         BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `user_id`    BIGINT UNSIGNED NOT NULL,
  `type`       VARCHAR(30)     NOT NULL COMMENT 'IMPORT_DONE/GRADE_DONE/APPEAL_RESULT/PLAN_REMIND',
  `title`      VARCHAR(120)    NOT NULL,
  `content`    VARCHAR(500)    NOT NULL DEFAULT '',
  `read_at`    DATETIME(3)     NULL,
  `created_at` DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  KEY `idx_user_read` (`user_id`, `read_at`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='站内通知';

-- -------------------------------------------------------------
-- AI 上下文
-- -------------------------------------------------------------

DROP TABLE IF EXISTS `ai_user_key`;
CREATE TABLE `ai_user_key` (
  `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `user_id`     BIGINT UNSIGNED NOT NULL,
  `provider`    VARCHAR(30)     NOT NULL COMMENT 'deepseek/qwen/zhipu/openai/ollama',
  `base_url`    VARCHAR(255)    NOT NULL DEFAULT '' COMMENT 'OpenAI 兼容地址',
  `model`       VARCHAR(80)     NOT NULL COMMENT '模型名',
  `key_cipher`  VARCHAR(1024)   NOT NULL COMMENT 'AES-GCM 密文，禁止返回前端',
  `key_mask`    VARCHAR(40)     NOT NULL COMMENT 'sk-****abcd，仅用于展示',
  `status`      TINYINT         NOT NULL DEFAULT 1 COMMENT '1 启用 0 停用',
  `last_test_at` DATETIME(3)    NULL COMMENT '最近连通性测试',
  `last_test_ok` TINYINT        NOT NULL DEFAULT 0,
  `created_at`  DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `updated_at`  DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  KEY `idx_user` (`user_id`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户自带模型密钥';

DROP TABLE IF EXISTS `ai_call_log`;
CREATE TABLE `ai_call_log` (
  `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `user_id`     BIGINT UNSIGNED NOT NULL,
  `scene`       VARCHAR(30)     NOT NULL COMMENT 'GRADE/GEN_QUESTION/GUIDE/DOC/CHAT/EXTRACT',
  `provider`    VARCHAR(30)     NOT NULL DEFAULT '',
  `model`       VARCHAR(80)     NOT NULL DEFAULT '',
  `tokens_in`   INT             NOT NULL DEFAULT 0,
  `tokens_out`  INT             NOT NULL DEFAULT 0,
  `latency_ms`  INT             NOT NULL DEFAULT 0,
  `status`      VARCHAR(20)     NOT NULL COMMENT 'SUCCESS/FAILED/TIMEOUT',
  `error_code`  VARCHAR(50)     NOT NULL DEFAULT '',
  `error_msg`   VARCHAR(500)    NOT NULL DEFAULT '',
  `trace_id`    VARCHAR(64)     NOT NULL DEFAULT '',
  `created_at`  DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  KEY `idx_user_time` (`user_id`, `created_at`),
  KEY `idx_scene_status` (`scene`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='模型调用日志（计量与排障）';

DROP TABLE IF EXISTS `ai_generated_doc`;
CREATE TABLE `ai_generated_doc` (
  `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `user_id`     BIGINT UNSIGNED NOT NULL,
  `mode`        VARCHAR(10)     NOT NULL DEFAULT 'AI',
  `doc_type`    VARCHAR(30)     NOT NULL COMMENT 'LECTURE/KNOWLEDGE_LIST/PLAN/REVIEW',
  `title`       VARCHAR(200)    NOT NULL,
  `content`     MEDIUMTEXT      NULL COMMENT 'Markdown 正文',
  `source_json` JSON            NULL COMMENT '引用的知识点、错题、会话 ID',
  `status`      VARCHAR(20)     NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT/PUBLISHED',
  `tokens`      INT             NOT NULL DEFAULT 0,
  `created_at`  DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `updated_at`  DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  `deleted`     TINYINT         NOT NULL DEFAULT 0,
  PRIMARY KEY (`id`),
  KEY `idx_user_type` (`user_id`, `doc_type`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='AI 生成的学习文档';

-- -------------------------------------------------------------
-- 内容上下文
-- -------------------------------------------------------------

DROP TABLE IF EXISTS `qb_bank`;
CREATE TABLE `qb_bank` (
  `id`             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `owner_id`       BIGINT UNSIGNED NOT NULL COMMENT '所有者；模板库为 0',
  `name`           VARCHAR(120)    NOT NULL,
  `subject`        VARCHAR(60)     NOT NULL DEFAULT '',
  `description`    VARCHAR(500)    NOT NULL DEFAULT '',
  `cover`          VARCHAR(255)    NOT NULL DEFAULT '',
  `is_template`    TINYINT         NOT NULL DEFAULT 0 COMMENT '1 系统模板（只读）',
  `template_id`    BIGINT UNSIGNED NULL COMMENT '从哪个模板下载而来',
  `question_count` INT             NOT NULL DEFAULT 0 COMMENT '冗余计数',
  `group_count`    INT             NOT NULL DEFAULT 0,
  `status`         VARCHAR(20)     NOT NULL DEFAULT 'PUBLISHED' COMMENT 'DRAFT/PUBLISHED/ARCHIVED/OFFLINE',
  `created_at`     DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `updated_at`     DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  `deleted`        TINYINT         NOT NULL DEFAULT 0,
  PRIMARY KEY (`id`),
  KEY `idx_owner` (`owner_id`, `deleted`),
  KEY `idx_template` (`is_template`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='题库';

DROP TABLE IF EXISTS `qb_knowledge_point`;
CREATE TABLE `qb_knowledge_point` (
  `id`             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `bank_id`        BIGINT UNSIGNED NOT NULL,
  `parent_id`      BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '0 表示根节点',
  `name`           VARCHAR(120)    NOT NULL,
  `code`           VARCHAR(40)     NOT NULL DEFAULT '' COMMENT '如 3.2.1，便于排序与引用',
  `level`          TINYINT         NOT NULL DEFAULT 1 COMMENT '1~4',
  `sort_no`        INT             NOT NULL DEFAULT 0,
  `question_count` INT             NOT NULL DEFAULT 0,
  `created_at`     DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `deleted`        TINYINT         NOT NULL DEFAULT 0,
  PRIMARY KEY (`id`),
  KEY `idx_bank_parent` (`bank_id`, `parent_id`, `sort_no`),
  KEY `idx_bank_code` (`bank_id`, `code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='知识点树';

DROP TABLE IF EXISTS `qb_question_group`;
CREATE TABLE `qb_question_group` (
  `id`            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `bank_id`       BIGINT UNSIGNED NOT NULL,
  `kp_id`         BIGINT UNSIGNED NULL COMMENT '主知识点，用于命中判断',
  `title`         VARCHAR(200)    NOT NULL DEFAULT '' COMMENT '如 Passage 1',
  `material`      MEDIUMTEXT      NULL COMMENT '共用材料正文（富文本）',
  `material_type` VARCHAR(20)     NOT NULL DEFAULT 'TEXT' COMMENT 'TEXT/IMAGE/TABLE/MIXED',
  `sub_count`     INT             NOT NULL DEFAULT 0 COMMENT '子题数，抽题时按此累加',
  `created_at`    DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `deleted`       TINYINT         NOT NULL DEFAULT 0,
  PRIMARY KEY (`id`),
  KEY `idx_bank` (`bank_id`, `deleted`),
  KEY `idx_kp` (`kp_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='题组（材料组）';

DROP TABLE IF EXISTS `qb_question`;
CREATE TABLE `qb_question` (
  `id`            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `bank_id`       BIGINT UNSIGNED NOT NULL,
  `group_id`      BIGINT UNSIGNED NULL COMMENT 'NULL 表示独立单题',
  `type`          VARCHAR(20)     NOT NULL COMMENT 'SINGLE/MULTI/JUDGE/BLANK/ESSAY',
  `stem`          MEDIUMTEXT      NOT NULL COMMENT '题干（富文本）',
  `options_json`  JSON            NULL COMMENT '[{"key":"A","content":"...","correct":true}]',
  `answer_json`   JSON            NULL COMMENT '{"keys":["A"]} / {"blanks":[["foo","bar"]]}',
  `analysis`      MEDIUMTEXT      NULL COMMENT '解析',
  `difficulty`    TINYINT         NOT NULL DEFAULT 3 COMMENT '1~5',
  `score`         DECIMAL(5,1)    NOT NULL DEFAULT 1.0,
  `source`        VARCHAR(255)    NOT NULL DEFAULT '' COMMENT '来源/出处/版权说明',
  `origin`        VARCHAR(20)     NOT NULL DEFAULT 'MANUAL' COMMENT 'MANUAL/IMPORT/AI',
  `stem_hash`     CHAR(32)        NOT NULL DEFAULT '' COMMENT '题干归一化 MD5，用于查重',
  `version`       INT             NOT NULL DEFAULT 1,
  `status`        VARCHAR(20)     NOT NULL DEFAULT 'PUBLISHED' COMMENT 'DRAFT/PENDING/PUBLISHED/OFFLINE',
  `answer_count`  INT             NOT NULL DEFAULT 0 COMMENT '冗余统计：作答次数',
  `correct_count` INT             NOT NULL DEFAULT 0 COMMENT '冗余统计：答对次数',
  `created_at`    DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `updated_at`    DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  `deleted`       TINYINT         NOT NULL DEFAULT 0,
  PRIMARY KEY (`id`),
  KEY `idx_bank_status` (`bank_id`, `status`, `deleted`),
  KEY `idx_bank_group` (`bank_id`, `group_id`),
  KEY `idx_stem_hash` (`bank_id`, `stem_hash`),
  KEY `idx_difficulty` (`bank_id`, `difficulty`),
  KEY `idx_origin` (`bank_id`, `origin`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='题目';

DROP TABLE IF EXISTS `qb_question_kp`;
CREATE TABLE `qb_question_kp` (
  `question_id` BIGINT UNSIGNED NOT NULL,
  `kp_id`       BIGINT UNSIGNED NOT NULL,
  PRIMARY KEY (`question_id`, `kp_id`),
  KEY `idx_kp_question` (`kp_id`, `question_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='题目-知识点';

DROP TABLE IF EXISTS `qb_grading_rubric`;
CREATE TABLE `qb_grading_rubric` (
  `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `question_id` BIGINT UNSIGNED NOT NULL,
  `items_json`  JSON            NOT NULL COMMENT '[{"point":"根节点为黑","score":2}]',
  `total_score` DECIMAL(5,1)    NOT NULL DEFAULT 0.0,
  `reference`   MEDIUMTEXT      NULL COMMENT '参考答案要点',
  `created_at`  DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_question` (`question_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='主观题评分细则';

DROP TABLE IF EXISTS `qb_bank_load`;
CREATE TABLE `qb_bank_load` (
  `id`         BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `user_id`    BIGINT UNSIGNED NOT NULL,
  `mode`       VARCHAR(10)     NOT NULL COMMENT 'CLASSIC/AI，两模式可各加载一次',
  `bank_id`    BIGINT UNSIGNED NOT NULL,
  `sort_no`    INT             NOT NULL DEFAULT 0,
  `created_at` DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_mode_bank` (`user_id`, `mode`, `bank_id`),
  KEY `idx_bank` (`bank_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='题库加载关系（刷题区）';

-- -------------------------------------------------------------
-- 学习上下文
-- -------------------------------------------------------------

DROP TABLE IF EXISTS `ls_session`;
CREATE TABLE `ls_session` (
  `id`             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `user_id`        BIGINT UNSIGNED NOT NULL,
  `mode`           VARCHAR(10)     NOT NULL COMMENT 'CLASSIC/AI',
  `bank_id`        BIGINT UNSIGNED NOT NULL,
  `practice_type`  VARCHAR(20)     NOT NULL DEFAULT 'PRACTICE' COMMENT 'PRACTICE/EXAM',
  `scope_type`     VARCHAR(20)     NOT NULL COMMENT 'ALL/KP/FAVORITE/WRONG',
  `scope_json`     JSON            NULL COMMENT '{"kpIds":[],"questionTypes":[],"difficulty":[1,5]}',
  `target_unit`    VARCHAR(10)     NOT NULL DEFAULT 'QUESTION' COMMENT 'QUESTION/GROUP',
  `target_count`   INT             NOT NULL COMMENT '目标题量',
  `actual_count`   INT             NOT NULL DEFAULT 0 COMMENT '实际题量（可能大于目标）',
  `group_count`    INT             NOT NULL DEFAULT 0,
  `time_limit_sec` INT             NULL COMMENT '考试模式限时，NULL 不限',
  `duration_sec`   INT             NOT NULL DEFAULT 0 COMMENT '累计作答秒数（不含暂停）',
  `paused_sec`     INT             NOT NULL DEFAULT 0 COMMENT '累计暂停秒数',
  `pause_count`    INT             NOT NULL DEFAULT 0,
  `status`         VARCHAR(20)     NOT NULL DEFAULT 'CREATED' COMMENT 'CREATED/ONGOING/SUBMITTED/GRADING/GRADED/EXPIRED/ABANDONED',
  `score_total`    DECIMAL(7,1)    NOT NULL DEFAULT 0.0,
  `score_got`      DECIMAL(7,1)    NOT NULL DEFAULT 0.0,
  `correct_count`  INT             NOT NULL DEFAULT 0,
  `started_at`     DATETIME(3)     NULL,
  `submitted_at`   DATETIME(3)     NULL,
  `created_at`     DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `updated_at`     DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  `deleted`        TINYINT         NOT NULL DEFAULT 0,
  PRIMARY KEY (`id`),
  KEY `idx_user_time` (`user_id`, `mode`, `created_at`),
  KEY `idx_status` (`status`),
  KEY `idx_bank` (`bank_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='刷题会话';

DROP TABLE IF EXISTS `ls_session_question`;
CREATE TABLE `ls_session_question` (
  `id`               BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `session_id`       BIGINT UNSIGNED NOT NULL,
  `question_id`      BIGINT UNSIGNED NOT NULL,
  `group_id`         BIGINT UNSIGNED NULL COMMENT '快照：所属题组',
  `question_version` INT             NOT NULL DEFAULT 1 COMMENT '快照：题目版本',
  `sort_no`          INT             NOT NULL COMMENT '组内子题连续排序',
  `score`            DECIMAL(5,1)    NOT NULL DEFAULT 1.0 COMMENT '快照：分值',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_session_sort` (`session_id`, `sort_no`),
  KEY `idx_session_group` (`session_id`, `group_id`),
  KEY `idx_question` (`question_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='会话题目快照';

DROP TABLE IF EXISTS `ls_answer`;
CREATE TABLE `ls_answer` (
  `id`             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `session_id`     BIGINT UNSIGNED NOT NULL,
  `question_id`    BIGINT UNSIGNED NOT NULL,
  `user_id`        BIGINT UNSIGNED NOT NULL,
  `mode`           VARCHAR(10)     NOT NULL,
  `answer_json`    JSON            NULL COMMENT '用户作答结构',
  `is_correct`     TINYINT         NULL COMMENT 'NULL 表示待评（主观题）',
  `score`          DECIMAL(5,1)    NOT NULL DEFAULT 0.0,
  `time_spent_sec` INT             NOT NULL DEFAULT 0 COMMENT '有效作答秒数（不含暂停）',
  `pause_sec`      INT             NOT NULL DEFAULT 0,
  `wall_sec`       INT             NOT NULL DEFAULT 0 COMMENT '墙钟耗时，用于异常校验',
  `is_idle`        TINYINT         NOT NULL DEFAULT 0 COMMENT '1 表示挂机，不计入平均用时',
  `answered_at`    DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `created_at`     DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_session_question` (`session_id`, `question_id`),
  KEY `idx_user_question` (`user_id`, `question_id`),
  KEY `idx_user_mode_time` (`user_id`, `mode`, `answered_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='逐题作答记录';

DROP TABLE IF EXISTS `ls_ai_grade`;
CREATE TABLE `ls_ai_grade` (
  `id`               BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `answer_id`        BIGINT UNSIGNED NOT NULL,
  `score`            DECIMAL(5,1)    NOT NULL,
  `score_min`        DECIMAL(5,1)    NULL,
  `score_max`        DECIMAL(5,1)    NULL,
  `level`            VARCHAR(20)     NOT NULL DEFAULT '' COMMENT 'EXCELLENT/GOOD/PASS/WEAK/OFF_TOPIC',
  `hit_points`       JSON            NULL COMMENT '命中采分点',
  `miss_points`      JSON            NULL COMMENT '遗漏采分点',
  `wrong_points`     JSON            NULL COMMENT '表述错误点',
  `comment`          VARCHAR(1000)   NOT NULL DEFAULT '' COMMENT '总评',
  `suggestions`      JSON            NULL COMMENT '改进建议数组',
  `reference_answer` MEDIUMTEXT      NULL COMMENT '参考要点',
  `confidence`       VARCHAR(10)     NOT NULL DEFAULT 'MEDIUM' COMMENT 'HIGH/MEDIUM/LOW',
  `rubric_source`    VARCHAR(10)     NOT NULL DEFAULT 'RUBRIC' COMMENT 'RUBRIC/INFERRED',
  `model`            VARCHAR(80)     NOT NULL DEFAULT '',
  `prompt_version`   VARCHAR(20)     NOT NULL DEFAULT 'v1',
  `tokens_in`        INT             NOT NULL DEFAULT 0,
  `tokens_out`       INT             NOT NULL DEFAULT 0,
  `latency_ms`       INT             NOT NULL DEFAULT 0,
  `status`           VARCHAR(20)     NOT NULL DEFAULT 'DONE' COMMENT 'DONE/FALLBACK_SELF_EVAL/FAILED',
  `raw_response`     MEDIUMTEXT      NULL COMMENT '原始返回，排障用',
  `created_at`       DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_answer` (`answer_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='主观题 AI 评分结果';

DROP TABLE IF EXISTS `ls_wrong_book`;
CREATE TABLE `ls_wrong_book` (
  `id`             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `user_id`        BIGINT UNSIGNED NOT NULL,
  `mode`           VARCHAR(10)     NOT NULL,
  `bank_id`        BIGINT UNSIGNED NOT NULL,
  `question_id`    BIGINT UNSIGNED NOT NULL,
  `wrong_count`    INT             NOT NULL DEFAULT 1,
  `last_wrong_at`  DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `mastery`        VARCHAR(20)     NOT NULL DEFAULT 'UNMASTERED' COMMENT 'UNMASTERED/REVIEWING/MASTERED',
  `review_stage`   TINYINT         NOT NULL DEFAULT 0 COMMENT '0~3 对应 1/3/7/15 天',
  `next_review_at` DATETIME(3)     NULL,
  `reason`         VARCHAR(30)     NOT NULL DEFAULT '' COMMENT 'CONCEPT/METHOD/CALC/READING/MEMORY/TIME',
  `note`           VARCHAR(1000)   NOT NULL DEFAULT '' COMMENT '订正笔记',
  `created_at`     DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `updated_at`     DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_mode_question` (`user_id`, `mode`, `question_id`),
  KEY `idx_user_bank` (`user_id`, `mode`, `bank_id`),
  KEY `idx_review` (`user_id`, `mode`, `next_review_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='错题本';

DROP TABLE IF EXISTS `ls_favorite`;
CREATE TABLE `ls_favorite` (
  `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `user_id`     BIGINT UNSIGNED NOT NULL,
  `mode`        VARCHAR(10)     NOT NULL,
  `bank_id`     BIGINT UNSIGNED NOT NULL,
  `question_id` BIGINT UNSIGNED NOT NULL,
  `folder`      VARCHAR(60)     NOT NULL DEFAULT '默认',
  `note`        VARCHAR(500)    NOT NULL DEFAULT '',
  `created_at`  DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_mode_question` (`user_id`, `mode`, `question_id`),
  KEY `idx_user_bank` (`user_id`, `mode`, `bank_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='收藏';

DROP TABLE IF EXISTS `ls_kp_mastery`;
CREATE TABLE `ls_kp_mastery` (
  `id`         BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `user_id`    BIGINT UNSIGNED NOT NULL,
  `mode`       VARCHAR(10)     NOT NULL,
  `bank_id`    BIGINT UNSIGNED NOT NULL,
  `kp_id`      BIGINT UNSIGNED NOT NULL,
  `answered`   INT             NOT NULL DEFAULT 0 COMMENT '作答次数',
  `correct`    INT             NOT NULL DEFAULT 0 COMMENT '答对次数',
  `score_rate` DECIMAL(5,2)    NULL COMMENT '得分率，样本不足时为 NULL',
  `state`      VARCHAR(20)     NOT NULL DEFAULT 'UNTESTED' COMMENT 'MASTERED/LEARNING/WEAK/UNTESTED',
  `updated_at` DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_mode_kp` (`user_id`, `mode`, `kp_id`),
  KEY `idx_user_bank` (`user_id`, `mode`, `bank_id`, `state`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='知识点掌握度（汇总缓存，可重算）';

-- -------------------------------------------------------------
-- 导入上下文
-- -------------------------------------------------------------

DROP TABLE IF EXISTS `im_task`;
CREATE TABLE `im_task` (
  `id`                BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `user_id`           BIGINT UNSIGNED NOT NULL,
  `bank_id`           BIGINT UNSIGNED NULL COMMENT '目标题库，可新建后回填',
  `file_name`         VARCHAR(255)    NOT NULL,
  `file_path`         VARCHAR(500)    NOT NULL COMMENT '原文件存储路径',
  `file_hash`         CHAR(64)        NOT NULL COMMENT 'SHA-256，用于判重',
  `file_size`         BIGINT          NOT NULL DEFAULT 0,
  `source_type`       VARCHAR(20)     NOT NULL COMMENT 'EXCEL/WORD/PDF/TXT/IMAGE',
  `status`            VARCHAR(20)     NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/PARSING/STRUCTURING/REVIEW/PUBLISHED/FAILED',
  `progress`          TINYINT         NOT NULL DEFAULT 0 COMMENT '0~100',
  `parsed_text`       MEDIUMTEXT      NULL COMMENT '解析出的纯文本，校对台左侧预览用',
  `blocks_json`       JSON            NULL COMMENT '切块与初判结果（含 isGroup/confidence）',
  `structured_json`   JSON            NULL COMMENT 'AI 结构化结果',
  `block_count`       INT             NOT NULL DEFAULT 0,
  `need_review_count` INT             NOT NULL DEFAULT 0 COMMENT '低置信度块数',
  `tokens`            INT             NOT NULL DEFAULT 0,
  `error_msg`         VARCHAR(500)    NOT NULL DEFAULT '',
  `created_at`        DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `finished_at`       DATETIME(3)     NULL,
  PRIMARY KEY (`id`),
  KEY `idx_user_status` (`user_id`, `status`, `created_at`),
  KEY `idx_file_hash` (`file_hash`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='题库导入任务';

-- -------------------------------------------------------------
-- 档案上下文
-- -------------------------------------------------------------

DROP TABLE IF EXISTS `ar_export`;
CREATE TABLE `ar_export` (
  `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `user_id`     BIGINT UNSIGNED NOT NULL,
  `bundle_id`   CHAR(36)        NOT NULL COMMENT 'UUID，写进 manifest',
  `scope`       VARCHAR(20)     NOT NULL COMMENT 'BANK/BANK_LEARNING/FULL',
  `counts_json` JSON            NULL COMMENT '题库数/题目数/记录数摘要',
  `file_path`   VARCHAR(500)    NOT NULL DEFAULT '',
  `file_size`   BIGINT          NOT NULL DEFAULT 0,
  `status`      VARCHAR(20)     NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/PACKING/DONE/FAILED',
  `expire_at`   DATETIME(3)     NULL COMMENT '临时文件过期时间',
  `created_at`  DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  KEY `idx_user_time` (`user_id`, `created_at`),
  KEY `idx_bundle` (`bundle_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='学习包导出任务';

DROP TABLE IF EXISTS `ar_import`;
CREATE TABLE `ar_import` (
  `id`              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `user_id`         BIGINT UNSIGNED NOT NULL,
  `bundle_id`       CHAR(36)        NOT NULL,
  `schema_version`  INT             NOT NULL DEFAULT 1,
  `source_nickname` VARCHAR(50)     NOT NULL DEFAULT '' COMMENT '打包者昵称（已脱敏）',
  `manifest_json`   JSON            NULL,
  `status`          VARCHAR(20)     NOT NULL DEFAULT 'UPLOADED' COMMENT 'UPLOADED/VERIFIED/MAPPING/DONE/FAILED/ROLLED_BACK',
  `progress`        TINYINT         NOT NULL DEFAULT 0,
  `mapping_json`    JSON            NULL COMMENT 'localId -> newId 映射与统计',
  `error_msg`       VARCHAR(500)    NOT NULL DEFAULT '',
  `created_at`      DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `finished_at`     DATETIME(3)     NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_bundle` (`user_id`, `bundle_id`),
  KEY `idx_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='学习包导入任务';

-- -------------------------------------------------------------
-- 反馈 / 申诉
-- -------------------------------------------------------------

DROP TABLE IF EXISTS `fb_feedback`;
CREATE TABLE `fb_feedback` (
  `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `user_id`     BIGINT UNSIGNED NOT NULL,
  `type`        VARCHAR(30)     NOT NULL COMMENT 'QUESTION_ERROR/GRADE_APPEAL/SUGGESTION',
  `target_type` VARCHAR(30)     NOT NULL DEFAULT '',
  `target_id`   BIGINT UNSIGNED NULL,
  `content`     VARCHAR(1000)   NOT NULL,
  `status`      VARCHAR(20)     NOT NULL DEFAULT 'OPEN' COMMENT 'OPEN/HANDLING/CLOSED',
  `handled_by`  BIGINT UNSIGNED NULL,
  `reply`       VARCHAR(1000)   NOT NULL DEFAULT '',
  `created_at`  DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `handled_at`  DATETIME(3)     NULL,
  PRIMARY KEY (`id`),
  KEY `idx_status_time` (`status`, `created_at`),
  KEY `idx_user` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='题目纠错 / 评分申诉 / 建议';

SET FOREIGN_KEY_CHECKS = 1;
