-- =============================================================
-- V06：统一题干指纹口径
-- 之前建题用「原始题干」算 MD5，导入查重用「去空白+小写」算 MD5，
-- 含空格或英文的题干永远查不出重复。此脚本把历史数据对齐到新口径。
-- 对应实现：QuestionRules.stemHash()
-- =============================================================

USE `aisifu`;

UPDATE `qb_question`
   SET `stem_hash` = MD5(LOWER(
         REPLACE(REPLACE(REPLACE(REPLACE(REPLACE(`stem`, ' ', ''), '\t', ''), '\r', ''), '\n', ''), '　', '')
       ));

-- 清理本次因口径不一致而重复导入的题（同一题库内题干相同者只留最早一条）
DELETE q FROM `qb_question` q
  JOIN `qb_question` k
    ON k.`bank_id` = q.`bank_id`
   AND k.`stem_hash` = q.`stem_hash`
   AND k.`id` < q.`id`
 WHERE q.`deleted` = 0;

UPDATE `qb_bank` b
   SET b.`question_count` = (SELECT COUNT(*) FROM `qb_question` q
                              WHERE q.`bank_id` = b.id AND q.`deleted` = 0);
