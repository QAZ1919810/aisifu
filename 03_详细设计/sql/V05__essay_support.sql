-- =============================================================
-- V05：主观题（简答）支持
-- 1) ls_answer 增加 score_source，区分 自动判分 / 自评 / AI 评分 / 待评分(NULL)
-- 2) 补充 3 道带采分点的简答题（模板库 + 用户副本）
-- =============================================================

USE `aisifu`;

-- ---------------------------------------------------------------
-- 1. 评分来源
--    NULL   = 待评分（简答题提交后、未自评也未 AI 评分）
--    AUTO   = 客观题规则判分
--    SELF   = 经典模式用户自评
--    AI     = AI 辅助评分
-- ---------------------------------------------------------------
ALTER TABLE `ls_answer`
  ADD COLUMN `score_source` VARCHAR(10) NULL COMMENT 'NULL=待评分,AUTO/SELF/AI' AFTER `score`;

-- ---------------------------------------------------------------
-- 2. 简答题（answer_json 结构）
--    {"reference": "参考答案全文",
--     "points": [{"text": "采分点", "score": 3}, ...]}
--    采分点分数之和应等于题目分值
-- ---------------------------------------------------------------

-- 模板库 1：数据结构基础 · 线性结构
INSERT INTO `qb_question`
  (`bank_id`, `type`, `stem`, `options_json`, `answer_json`, `analysis`, `difficulty`, `score`,
   `source`, `origin`, `stem_hash`, `status`)
VALUES
(1, 'ESSAY',
 '简述栈和队列的主要区别，并分别举出一个典型应用场景。',
 NULL,
 '{"reference":"栈只允许在一端（栈顶）进行插入和删除，遵循后进先出（LIFO）；队列在一端插入、另一端删除，遵循先进先出（FIFO）。栈的典型应用包括函数调用栈、表达式求值、括号匹配、撤销操作；队列的典型应用包括任务调度、广度优先搜索、打印缓冲、消息队列。","points":[{"text":"栈是后进先出（LIFO），只在栈顶操作","score":3},{"text":"队列是先进先出（FIFO），队尾入队、队头出队","score":3},{"text":"栈的典型应用（函数调用/表达式求值/括号匹配/撤销，举一例即可）","score":2},{"text":"队列的典型应用（任务调度/广度优先搜索/缓冲队列，举一例即可）","score":2}]}',
 '答题要点：先讲清"操作位置不同"这一根本差异，再各自举一个真实场景。只写"一个先进一个后进"通常只能拿到一半分。',
 2, 10.0, '模板题库', 'MANUAL', MD5('简述栈和队列的主要区别，并分别举出一个典型应用场景。'), 'PUBLISHED'),

-- 模板库 1：数据结构基础 · 排序算法
(1, 'ESSAY',
 '简述快速排序的基本思想，并说明它的平均时间复杂度和最坏情况出现的条件。',
 NULL,
 '{"reference":"快速排序采用分治思想：从待排序序列中选取一个基准元素（pivot），通过一趟划分把序列分成两部分，左侧元素都不大于基准、右侧元素都不小于基准，基准落到最终位置；然后对左右两部分递归执行同样的过程。平均时间复杂度为 O(n log n)。最坏情况为 O(n^2)，通常出现在序列已经基本有序、且基准固定取第一个或最后一个元素时，此时每次划分极不均衡。","points":[{"text":"分治思想：选基准并划分成左右两部分","score":3},{"text":"基准归位后对左右子序列递归处理","score":3},{"text":"平均时间复杂度 O(n log n)","score":2},{"text":"最坏 O(n^2)，出现在基本有序且基准取端点时","score":2}]}',
 '注意"平均"和"最坏"要分开答。只写 O(n log n) 而不提最坏情况，是这道题最常见的失分点。',
 3, 10.0, '模板题库', 'MANUAL', MD5('简述快速排序的基本思想，并说明它的平均时间复杂度和最坏情况出现的条件。'), 'PUBLISHED'),

-- 模板库 2：Java 基础 · 集合框架
(2, 'ESSAY',
 '简述 Java 中 == 与 equals 的区别。',
 NULL,
 '{"reference":"== 用于比较值：基本类型比较的是数值本身，引用类型比较的是两个引用是否指向同一个对象（地址相同）。equals 是 Object 定义的方法，默认实现等价于 ==；但很多类（如 String、Integer、List）重写了 equals，改为比较对象的内容是否相等。因此判断「内容是否相同」应当用 equals，判断「是否是同一个对象」才用 ==。注意调用 equals 时要把常量放在前面或先判空，避免空指针。","points":[{"text":"== 对基本类型比较值，对引用类型比较是否为同一对象","score":4},{"text":"equals 默认等价于 ==，通常被重写为比较内容","score":4},{"text":"举例：String 重写了 equals，内容相同即返回 true","score":2}]}',
 '关键是把"值/地址"和"内容"分清。能举出 String 的例子基本就说明理解了。',
 2, 10.0, '模板题库', 'MANUAL', MD5('简述 Java 中 == 与 equals 的区别。'), 'PUBLISHED');

-- 用户副本（题库 3）同步补两道，便于直接演示
INSERT INTO `qb_question`
  (`bank_id`, `type`, `stem`, `options_json`, `answer_json`, `analysis`, `difficulty`, `score`,
   `source`, `origin`, `stem_hash`, `status`)
SELECT 3, 'ESSAY', q.stem, NULL, q.answer_json, q.analysis, q.difficulty, q.score,
       q.source, q.origin, q.stem_hash, 'PUBLISHED'
  FROM `qb_question` q
 WHERE q.bank_id = 1 AND q.type = 'ESSAY';

-- 题目-知识点关联
INSERT INTO `qb_question_kp` (`question_id`, `kp_id`)
SELECT q.id, 1 FROM `qb_question` q
 WHERE q.type = 'ESSAY' AND q.stem LIKE '简述栈和队列%';
INSERT INTO `qb_question_kp` (`question_id`, `kp_id`)
SELECT q.id, 6 FROM `qb_question` q
 WHERE q.type = 'ESSAY' AND q.stem LIKE '简述快速排序%';
INSERT INTO `qb_question_kp` (`question_id`, `kp_id`)
SELECT q.id, 7 FROM `qb_question` q
 WHERE q.type = 'ESSAY' AND q.stem LIKE '简述 Java 中%';
-- 题库 3 的知识点 ID 与模板库不同（10 线性结构 / 13 排序算法）
INSERT INTO `qb_question_kp` (`question_id`, `kp_id`)
SELECT q.id, 10 FROM `qb_question` q
 WHERE q.bank_id = 3 AND q.type = 'ESSAY' AND q.stem LIKE '简述栈和队列%';
INSERT INTO `qb_question_kp` (`question_id`, `kp_id`)
SELECT q.id, 13 FROM `qb_question` q
 WHERE q.bank_id = 3 AND q.type = 'ESSAY' AND q.stem LIKE '简述快速排序%';

-- 同步题目计数
UPDATE `qb_bank` b
   SET b.question_count = (SELECT COUNT(*) FROM `qb_question` q
                            WHERE q.bank_id = b.id AND q.deleted = 0);
