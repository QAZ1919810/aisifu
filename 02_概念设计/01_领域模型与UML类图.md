# 领域模型与 UML 类图

> 概念设计第一步：先定"系统里有哪些东西"，再定"它们怎么动"。
> 本文件只描述概念与关系，字段级设计与建表见 `03_详细设计\01_数据库设计.md`。

## 一、领域划分

| 限界上下文 | 职责 | 核心实体 |
| --- | --- | --- |
| **内容上下文** | 题库、题目、题组、知识点。与用户学习行为无关 | QuestionBank、QuestionGroup、Question、KnowledgePoint |
| **学习上下文** | 加载、组卷、作答、判分、错题、统计。全部带 mode | BankLoad、PracticeSession、AnswerRecord、WrongBook |
| **AI 上下文** | 密钥、调用、生成物。只被 AI 模式使用 | UserApiKey、AiGradeResult、GeneratedDoc、AiCallLog |
| **档案上下文** | 打包与解包，跨账号搬运数据 | BundleExport、BundleImport |
| **支撑上下文** | 用户、权限、审计、反馈 | User、AdminAuditLog、Feedback |

**依赖方向**：学习 → 内容；AI → 学习 + 内容；档案 → 全部只读；支撑 ← 全部。

## 二、核心概念

| 概念 | 定义 | 不变量 |
| --- | --- | --- |
| 题库（Bank） | 题目的容器，带知识点树；分模板（只读）与用户题库 | 模板不可被用户直接修改，只能下载副本 |
| 题组（Group） | 一段共用材料 + N 个子题（N≥2）；单题视为 size=1 的隐式组 | 抽题与作答必须以组为单位，组内子题连续 |
| 知识点（KP） | 树形标签，最多 4 层；题目的能力归属 | 统计的最小粒度；无标签题目不进知识点统计 |
| 加载（Load） | 题库 → 刷题区的引用关系，带 mode | 一个题库可被同一用户的两个模式各加载一次 |
| 会话（Session） | 一次刷题过程，固化题目快照 | 提交后不可变；重复提交幂等 |
| 作答（Answer） | 单题一次的答案与判分结果 | 一条作答最多一条 AI 评分 |
| 掌握度（Mastery） | 知识点维度的学习状态 | 无数据只能是"未测"，不能是"已掌握" |
| 学习包（Bundle） | 题库 + 学习数据的 zip 快照 | 导入为接管，不复用原 ID |

## 三、UML 类图

```mermaid
classDiagram
    direction LR

    class User {
        +Long id
        +String username
        +String email
        +String passwordHash
        +String nickname
        +String role
        +String currentMode
        +Integer status
    }

    class UserApiKey {
        +Long id
        +Long userId
        +String provider
        +String baseUrl
        +String model
        +String keyCipher
        +String keyMask
        +Integer status
    }

    class QuestionBank {
        +Long id
        +Long ownerId
        +String name
        +String subject
        +Boolean isTemplate
        +Long templateId
        +Integer questionCount
        +String status
    }

    class KnowledgePoint {
        +Long id
        +Long bankId
        +Long parentId
        +String name
        +Integer level
        +String code
    }

    class QuestionGroup {
        +Long id
        +Long bankId
        +Long kpId
        +String materialHtml
        +String materialType
        +Integer subCount
    }

    class Question {
        +Long id
        +Long bankId
        +Long groupId
        +String type
        +String stem
        +String optionsJson
        +String answerJson
        +String analysis
        +Integer difficulty
        +BigDecimal score
        +String stemHash
        +Integer version
        +String status
    }

    class QuestionKp {
        +Long questionId
        +Long kpId
    }

    class BankLoad {
        +Long id
        +Long userId
        +Long bankId
        +String mode
        +Integer sortNo
    }

    class PracticeSession {
        +Long id
        +Long userId
        +String mode
        +Long bankId
        +String scopeType
        +String scopeRef
        +Integer targetCount
        +String targetUnit
        +Integer actualCount
        +String status
        +Date startedAt
        +Date submittedAt
        +BigDecimal score
    }

    class SessionQuestion {
        +Long id
        +Long sessionId
        +Long groupId
        +Long questionId
        +Integer questionVersion
        +Integer sortNo
        +BigDecimal score
    }

    class AnswerRecord {
        +Long id
        +Long sessionId
        +Long questionId
        +Long userId
        +String answer
        +Boolean isCorrect
        +BigDecimal score
        +Integer timeSpent
        +Date answeredAt
    }

    class AiGradeResult {
        +Long id
        +Long answerRecordId
        +BigDecimal score
        +String scoreRange
        +String level
        +String pointsJson
        +String comment
        +String suggestions
        +String confidence
        +String rubricSource
        +String model
        +String promptVersion
    }

    class WrongBook {
        +Long id
        +Long userId
        +String mode
        +Long bankId
        +Long questionId
        +Integer wrongCount
        +Date lastWrongAt
        +String mastery
        +Date nextReviewAt
        +String reason
        +String note
    }

    class Favorite {
        +Long id
        +Long userId
        +String mode
        +Long bankId
        +Long questionId
    }

    class ImportTask {
        +Long id
        +Long userId
        +Long bankId
        +String fileHash
        +String status
        +String structuredJson
        +String errorMsg
    }

    class BundleExport {
        +Long id
        +Long userId
        +String bundleId
        +String scope
        +String countsJson
        +String filePath
    }

    class BundleImport {
        +Long id
        +Long userId
        +String bundleId
        +String status
        +String mappingJson
    }

    User "1" --> "*" QuestionBank : 拥有
    User "1" --> "*" UserApiKey : 配置
    User "1" --> "*" BankLoad : 加载
    User "1" --> "*" PracticeSession : 发起
    User "1" --> "*" WrongBook : 持有
    User "1" --> "*" Favorite : 持有

    QuestionBank "1" --> "*" KnowledgePoint : 含
    QuestionBank "1" --> "*" QuestionGroup : 含
    QuestionBank "1" --> "*" Question : 含
    QuestionGroup "1" --> "*" Question : 含子题
    Question "1" --> "*" QuestionKp : 标注

    BankLoad "*" --> "1" QuestionBank : 引用

    PracticeSession "1" --> "*" SessionQuestion : 快照
    PracticeSession "1" --> "*" AnswerRecord : 产生
    SessionQuestion "*" --> "1" Question : 引用版本
    AnswerRecord "1" --> "0..1" AiGradeResult : 评分

    WrongBook "*" --> "1" Question : 指向
    Favorite "*" --> "1" Question : 指向
```

## 四、关系说明与设计意图

1. **`BankLoad` 是唯一的"加载"载体**，只存引用 + mode。这保证了 BR-01（题库内容全局一份），也让"同一题库在两个模式各自出现"成为自然结果。
2. **`Question.groupId` 可空**：空即独立单题。不额外建"单题组"记录，避免为每道题都插一条组记录。
3. **`SessionQuestion` 存 `questionVersion`**：题目被改后，历史会话仍能还原当时的样子（BR：会话快照）。
4. **`AiGradeResult` 与 `AnswerRecord` 一对一**：不是所有作答都有 AI 评分（经典模式没有），所以是 0..1 而非 1..1。
5. **`WrongBook` / `Favorite` 带 `mode`**：因为它们是学习数据，不是内容。这是"模式隔离"的落点之一。
6. **`BundleExport/Import` 独立成表**：打包与导入是异步任务，需要状态、进度、失败原因，不能只存一个文件路径。

## 五、状态机

**题库**：`草稿 → 已发布 → 已归档`（模板额外有 `已下架`）

**导入任务**：`待处理 → 切块中 → 结构化中 → 待校对 → 已入库 | 失败`

**会话**：`已创建 → 进行中 →（超时）已过期 → 已提交 → 判分中 → 已判分 | 已放弃`

**AI 评分**：`排队 → 调用中 → 成功 | 重试 → 降级自评`

**学习包导入**：`已上传 → 校验通过 → 映射中 → 已导入 | 已回滚`

## 六、需要配套的图（详细设计阶段）

- ER 图（`erDiagram`）与建表语句
- 时序图见 `03_UML时序图.md`
- 用例图见 `02_UML用例图.md`
