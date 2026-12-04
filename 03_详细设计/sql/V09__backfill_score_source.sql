-- =============================================================
-- V09：回填历史作答的评分来源
-- V05 引入 score_source 之前，客观题的作答记录都是 NULL，
-- 语义上是"已规则判分"，不是"待评分"。不回填会污染题型分布的正确率分母。
-- =============================================================

USE `aisifu`;

UPDATE `ls_answer` a
  JOIN `qb_question` q ON q.id = a.`question_id`
   SET a.`score_source` = 'AUTO'
 WHERE a.`score_source` IS NULL
   AND q.`type` <> 'ESSAY';
