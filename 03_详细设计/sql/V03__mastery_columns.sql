-- =============================================================
-- V03：掌握度算法支撑字段
-- 目的：让 MasteryService 能增量读、展示页只读缓存
-- =============================================================

USE `aisifu`;

ALTER TABLE `ls_kp_mastery`
  ADD COLUMN `weight_sum`     DECIMAL(10,4) NOT NULL DEFAULT 0 COMMENT 'Σw 时间衰减权重和，约等于有效样本量',
  ADD COLUMN `weighted_sum`   DECIMAL(10,4) NOT NULL DEFAULT 0 COMMENT 'Σ(w·s) 加权得分和',
  ADD COLUMN `last_answer_at` DATETIME(3)   NULL COMMENT '最近一次作答时间',
  ADD COLUMN `trend`          TINYINT       NOT NULL DEFAULT 0 COMMENT '1 上升 -1 下降 0 持平';
