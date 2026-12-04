-- =============================================================
-- 埃思辅 种子数据 V02：系统模板题库
-- 说明：
--   模板题库 owner_id = 0，is_template = 1，用户"下载"时深拷贝
--   数据结构题库含 1 个材料组（3 小题），用于演示题组抽题
--   用户账号由后端 DataInitializer 在首次启动时创建（密码需 BCrypt 加密）
-- =============================================================

USE `aisifu`;

DELETE FROM `qb_question_kp`;
DELETE FROM `qb_question`;
DELETE FROM `qb_question_group`;
DELETE FROM `qb_knowledge_point`;
DELETE FROM `qb_bank`;

-- ---------- 题库 ----------
INSERT INTO `qb_bank` (`id`,`owner_id`,`name`,`subject`,`description`,`is_template`,`question_count`,`group_count`,`status`) VALUES
(1, 0, '数据结构基础', '计算机', '线性表、树、图、排序四大板块，含一组阅读材料题。', 1, 15, 1, 'PUBLISHED'),
(2, 0, 'Java 基础', '计算机', '集合、并发、JVM 基础概念。', 1, 8, 0, 'PUBLISHED');

-- ---------- 知识点树（题库 1）----------
INSERT INTO `qb_knowledge_point` (`id`,`bank_id`,`parent_id`,`name`,`code`,`level`,`sort_no`,`question_count`) VALUES
(1, 1, 0, '线性结构', '1', 1, 1, 4),
(2, 1, 0, '树与二叉树', '2', 1, 2, 6),
(3, 1, 2, '二叉树遍历', '2.1', 2, 1, 3),
(4, 1, 2, '二叉搜索树', '2.2', 2, 2, 3),
(5, 1, 0, '图', '3', 1, 3, 3),
(6, 1, 0, '排序算法', '4', 1, 4, 4),
(7, 2, 0, '集合框架', '1', 1, 1, 4),
(8, 2, 0, '并发编程', '2', 1, 2, 2),
(9, 2, 0, 'JVM', '3', 1, 3, 2);

-- ---------- 题组（材料 + 3 小题）----------
INSERT INTO `qb_question_group` (`id`,`bank_id`,`kp_id`,`title`,`material`,`material_type`,`sub_count`) VALUES
(1, 1, 6, '阅读材料：三种排序',
'下表给出对同一数组 {49, 38, 65, 97, 76, 13, 27} 分别执行三种排序时的关键比较次数：\n\n- 算法甲：25 次比较，稳定\n- 算法乙：21 次比较，不稳定\n- 算法丙：18 次比较，最坏 O(n²)\n\n请根据材料回答下面三题。', 'TEXT', 3);

-- ---------- 题目 ----------
INSERT INTO `qb_question` (`id`,`bank_id`,`group_id`,`type`,`stem`,`options_json`,`answer_json`,`analysis`,`difficulty`,`score`,`source`,`origin`,`status`) VALUES

-- 线性结构
(1, 1, NULL, 'SINGLE', '在长度为 n 的顺序表中，在第 i 个位置（1≤i≤n+1）插入一个元素，需要平均移动多少个元素？',
 '[{"key":"A","content":"n","correct":false},{"key":"B","content":"n/2","correct":true},{"key":"C","content":"(n+1)/2","correct":false},{"key":"D","content":"1","correct":false}]',
 '{"keys":["B"]}',
 '顺序表插入平均移动 n/2 个元素；删除平均移动 (n-1)/2 个。选项 C 是删除的干扰项。', 3, 2.0, '自编', 'MANUAL', 'PUBLISHED'),

(2, 1, NULL, 'SINGLE', '单链表中，若要在 p 所指结点之后插入 s 所指结点，正确的操作序列是？',
 '[{"key":"A","content":"s->next=p->next; p->next=s;","correct":true},{"key":"B","content":"p->next=s; s->next=p->next;","correct":false},{"key":"C","content":"s->next=p; p->next=s;","correct":false},{"key":"D","content":"p->next=s->next; s->next=p;","correct":false}]',
 '{"keys":["A"]}',
 '必须先让 s 接管 p 的后继，再让 p 指向 s。顺序颠倒会丢失 p 之后的整条链。', 2, 2.0, '自编', 'MANUAL', 'PUBLISHED'),

(3, 1, NULL, 'JUDGE', '栈和队列都是操作受限的线性表。',
 '[{"key":"T","content":"正确","correct":true},{"key":"F","content":"错误","correct":false}]',
 '{"keys":["T"]}',
 '栈只允许在一端插入删除，队列只允许一端插入另一端删除，都属于操作受限的线性表。', 1, 1.0, '自编', 'MANUAL', 'PUBLISHED'),

(4, 1, NULL, 'MULTI', '下列哪些结构适合实现"先进先出"的缓冲？',
 '[{"key":"A","content":"循环队列","correct":true},{"key":"B","content":"链队列","correct":true},{"key":"C","content":"栈","correct":false},{"key":"D","content":"优先队列","correct":false}]',
 '{"keys":["A","B"]}',
 '循环队列与链队列都满足 FIFO；栈是 LIFO；优先队列按优先级出队，不保证 FIFO。', 3, 2.0, '自编', 'MANUAL', 'PUBLISHED'),

-- 二叉树
(5, 1, NULL, 'SINGLE', '一棵有 10 个结点的二叉树，度为 2 的结点有 3 个，则叶子结点有多少个？',
 '[{"key":"A","content":"3","correct":false},{"key":"B","content":"4","correct":true},{"key":"C","content":"5","correct":false},{"key":"D","content":"6","correct":false}]',
 '{"keys":["B"]}',
 '由 n0 = n2 + 1 得叶子数 4。这是二叉树最基本的性质，务必与完全二叉树结点公式区分。', 3, 2.0, '自编', 'MANUAL', 'PUBLISHED'),

(6, 1, NULL, 'SINGLE', '已知某二叉树的中序序列为 DBEAC，前序序列为 ABDEC，则其后序序列为？',
 '[{"key":"A","content":"DEBCA","correct":true},{"key":"B","content":"DBECA","correct":false},{"key":"C","content":"EDBAC","correct":false},{"key":"D","content":"BDEAC","correct":false}]',
 '{"keys":["A"]}',
 '前序首元素 A 为根，中序被 A 分成 DBE 与 C 两段；递归得左子树后序 DEB、右子树 C，整体 DEBCA。', 4, 2.0, '自编', 'MANUAL', 'PUBLISHED'),

(7, 1, NULL, 'JUDGE', '二叉搜索树的中序遍历结果一定是一个有序序列。',
 '[{"key":"T","content":"正确","correct":true},{"key":"F","content":"错误","correct":false}]',
 '{"keys":["T"]}',
 '这是二叉搜索树的判别性质之一，也常用于校验建树是否正确。', 2, 1.0, '自编', 'MANUAL', 'PUBLISHED'),

(8, 1, NULL, 'BLANK', '含有 n 个结点的完全二叉树的高度为 ______（根结点高度记为 1，用 log 表示）。',
 NULL,
 '{"blanks":[["⌊log2n⌋+1","⌊log_2 n⌋+1","floor(log2n)+1","log2(n)+1"]]}',
 '完全二叉树高度 h = ⌊log₂n⌋ + 1。注意是向下取整，不是向上取整。', 4, 2.0, '自编', 'MANUAL', 'PUBLISHED'),

-- 题组子题
(9, 1, 1, 'SINGLE', '根据材料，算法甲最可能是下列哪一种？',
 '[{"key":"A","content":"快速排序","correct":false},{"key":"B","content":"冒泡排序","correct":true},{"key":"C","content":"堆排序","correct":false},{"key":"D","content":"希尔排序","correct":false}]',
 '{"keys":["B"]}',
 '比较次数 25 次偏多且稳定，符合冒泡排序的特征。', 3, 2.0, '自编（题组）', 'MANUAL', 'PUBLISHED'),

(10, 1, 1, 'SINGLE', '算法丙的比较次数最少但最坏 O(n²)，它可能是？',
 '[{"key":"A","content":"归并排序","correct":false},{"key":"B","content":"堆排序","correct":false},{"key":"C","content":"快速排序","correct":true},{"key":"D","content":"基数排序","correct":false}]',
 '{"keys":["C"]}',
 '快排平均比较次数少，但最坏退化为 O(n²)，且不稳定。', 3, 2.0, '自编（题组）', 'MANUAL', 'PUBLISHED'),

(11, 1, 1, 'JUDGE', '根据材料，可以确定算法乙是稳定排序。',
 '[{"key":"T","content":"正确","correct":false},{"key":"F","content":"错误","correct":true}]',
 '{"keys":["F"]}',
 '材料明确写"不稳定"，答案应为错误。此题用于检验是否认真读材料而非凭印象作答。', 2, 1.0, '自编（题组）', 'MANUAL', 'PUBLISHED'),

-- 图
(12, 1, NULL, 'SINGLE', '具有 n 个顶点的无向完全图，其边数为？',
 '[{"key":"A","content":"n(n-1)","correct":false},{"key":"B","content":"n(n-1)/2","correct":true},{"key":"C","content":"n²","correct":false},{"key":"D","content":"n-1","correct":false}]',
 '{"keys":["B"]}',
 '无向完全图边数 n(n-1)/2；有向完全图是 n(n-1)。', 2, 2.0, '自编', 'MANUAL', 'PUBLISHED'),

(13, 1, NULL, 'SINGLE', 'Dijkstra 算法不适用于下列哪种情况？',
 '[{"key":"A","content":"有向图","correct":false},{"key":"B","content":"无向图","correct":false},{"key":"C","content":"含负权边的图","correct":true},{"key":"D","content":"稀疏图","correct":false}]',
 '{"keys":["C"]}',
 'Dijkstra 基于贪心，遇到负权边会失效；负权需用 Bellman-Ford 或 SPFA。', 4, 2.0, '自编', 'MANUAL', 'PUBLISHED'),

(14, 1, NULL, 'MULTI', '下列哪些算法可以得到图的最小生成树？',
 '[{"key":"A","content":"Prim","correct":true},{"key":"B","content":"Kruskal","correct":true},{"key":"C","content":"Dijkstra","correct":false},{"key":"D","content":"Floyd","correct":false}]',
 '{"keys":["A","B"]}',
 'Prim 与 Kruskal 是求 MST 的算法；Dijkstra 求单源最短路，Floyd 求多源最短路。', 3, 2.0, '自编', 'MANUAL', 'PUBLISHED'),

-- 排序
(15, 1, NULL, 'SINGLE', '下列排序算法中，平均时间复杂度为 O(n log n) 且稳定的是？',
 '[{"key":"A","content":"快速排序","correct":false},{"key":"B","content":"堆排序","correct":false},{"key":"C","content":"归并排序","correct":true},{"key":"D","content":"希尔排序","correct":false}]',
 '{"keys":["C"]}',
 '归并排序是唯一同时满足"O(n log n) + 稳定"的常见比较排序，代价是需要 O(n) 额外空间。', 3, 2.0, '自编', 'MANUAL', 'PUBLISHED'),

-- Java 基础
(16, 2, NULL, 'SINGLE', 'ArrayList 与 LinkedList 相比，随机访问更快的原因是？',
 '[{"key":"A","content":"基于数组，支持下标直接定位","correct":true},{"key":"B","content":"内部使用红黑树","correct":false},{"key":"C","content":"会自动扩容","correct":false},{"key":"D","content":"线程安全","correct":false}]',
 '{"keys":["A"]}',
 'ArrayList 底层是数组，随机访问 O(1)；LinkedList 需从头遍历，O(n)。', 2, 2.0, '自编', 'MANUAL', 'PUBLISHED'),

(17, 2, NULL, 'JUDGE', 'HashMap 是线程安全的。',
 '[{"key":"T","content":"正确","correct":false},{"key":"F","content":"错误","correct":true}]',
 '{"keys":["F"]}',
 'HashMap 非线程安全，并发场景应使用 ConcurrentHashMap。', 1, 1.0, '自编', 'MANUAL', 'PUBLISHED'),

(18, 2, NULL, 'MULTI', '下列哪些方式是创建线程的合法方式？',
 '[{"key":"A","content":"继承 Thread 类","correct":true},{"key":"B","content":"实现 Runnable 接口","correct":true},{"key":"C","content":"实现 Callable 接口配合 FutureTask","correct":true},{"key":"D","content":"直接 new Thread 并重写 run 方法","correct":true}]',
 '{"keys":["A","B","C","D"]}',
 '四种方式都合法，本质都是围绕 Thread 与 Runnable；Callable 可返回结果并抛出异常。', 3, 2.0, '自编', 'MANUAL', 'PUBLISHED'),

(19, 2, NULL, 'SINGLE', 'JVM 中对象主要分配在哪个区域？',
 '[{"key":"A","content":"方法区","correct":false},{"key":"B","content":"堆","correct":true},{"key":"C","content":"虚拟机栈","correct":false},{"key":"D","content":"程序计数器","correct":false}]',
 '{"keys":["B"]}',
 '绝大多数对象在堆上分配；栈帧中存放的是引用与基本类型局部变量。', 2, 2.0, '自编', 'MANUAL', 'PUBLISHED'),

(20, 2, NULL, 'BLANK', 'Java 中用于声明"不可被继承的类"的关键字是 ______。',
 NULL,
 '{"blanks":[["final"]]}',
 'final 修饰类表示不可被继承；修饰方法表示不可被重写；修饰变量表示不可重新赋值。', 3, 2.0, '自编', 'MANUAL', 'PUBLISHED');

-- ---------- 题目-知识点 ----------
INSERT INTO `qb_question_kp` (`question_id`,`kp_id`) VALUES
(1,1),(2,1),(3,1),(4,1),
(5,2),(6,3),(7,4),(8,2),
(9,6),(10,6),(11,6),
(12,5),(13,5),(14,5),
(15,6),
(16,7),(17,7),(18,8),(19,9),(20,9);

UPDATE `qb_bank` SET `question_count` = (SELECT COUNT(*) FROM `qb_question` WHERE `bank_id` = 1) WHERE `id` = 1;
UPDATE `qb_bank` SET `question_count` = (SELECT COUNT(*) FROM `qb_question` WHERE `bank_id` = 2) WHERE `id` = 2;
