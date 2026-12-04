# UML 时序图

> 五条关键链路。答辩时讲这五张图，比讲一百页功能列表有效。

## 时序 1：模板题库下载（深拷贝）

```mermaid
sequenceDiagram
    actor U as 学员
    participant W as 前端
    participant B as BankService
    participant T as 模板库
    participant DB as MySQL

    U->>W: 点击"下载到我的题库"
    W->>B: POST /banks/{templateId}/download
    B->>T: 读取模板元信息
    T-->>B: 名称/学科/知识点树/题目数
    B->>DB: 校验是否已下载（同模板 + 同用户）
    alt 已存在
        DB-->>B: 存在记录
        B-->>W: 409 提示"已下载，覆盖或另存"
        U->>W: 选择另存
        W->>B: 重试带 newName
    end
    B->>DB: 开启事务
    B->>DB: 插入 question_bank（owner=当前用户）
    B->>DB: 复制知识点树（父子顺序）
    B->>DB: 复制题组 → 题目 → 选项
    B->>DB: 回查引用完整性
    alt 题目数 > 300
        B-->>W: 202 { jobId }
        W->>B: 轮询进度
    else
        B-->>W: 200 { bankId }
    end
    W-->>U: 跳转题库详情
```

## 时序 2：导入流水线（切块 → 题组识别 → 校对）

```mermaid
sequenceDiagram
    actor U as 学员
    participant W as 前端
    participant I as ImportService
    participant P as 解析器 POI/PDFBox
    participant G as GroupDetector
    participant L as LLM 网关
    participant DB as MySQL

    U->>W: 上传 docx
    W->>I: POST /imports（multipart）
    I->>I: 校验类型/大小 + 计算文件哈希
    I->>DB: 命中同哈希则提示重复
    I->>P: 提取段落/表格/缩进/字号
    P-->>I: 文本 + 结构信号
    I->>I: QuestionChunker 切块
    loop 每个块
        I->>G: 计算特征分
        G-->>I: 单题 / 题组 / 待确认
    end
    I->>L: 仅对"待确认"块请求结构化
    L-->>I: JSON（含 confidence）
    I->>I: Schema 校验 + 答案缺失标记
    I->>DB: 保存 import_task（待校对）
    I-->>W: 202 { taskId }
    W->>I: GET /imports/{taskId}
    I-->>W: 块列表（含置信度与类型）
    U->>W: 修改一个块的类型 / 合并 / 拆分
    W->>I: PATCH /imports/{taskId}/blocks
    U->>W: 确认入库
    W->>I: POST /imports/{taskId}/commit
    I->>DB: 事务写入 知识点→题库→题组→题目→选项
    I->>DB: 回查引用完整性，失败则回滚
    I-->>W: 200 { importedCount }
```

## 时序 3：组卷（按题组累加，超量整组保留）

```mermaid
sequenceDiagram
    actor U as 学员
    participant W as 前端
    participant S as SessionService
    participant R as 题库查询
    participant DB as MySQL

    U->>W: 选题库 + 范围 + 题量 20
    W->>S: POST /sessions
    S->>S: 校验题库已加载 + 模式匹配
    S->>R: 按范围查候选题组
    Note over R: 全库 / 知识点子树 / 收藏 / 错题
    R-->>S: 候选组列表（含 size）
    S->>S: 随机排序后按 size 累加至 ≥ 20
    S->>S: 生成题序（组内子题连续）
    S->>DB: 写入 session + session_question（含 version）
    S-->>W: 200 { sessionId, target:20, actual:22, groups:11 }
    W-->>U: 提示"目标 20 题，实际 22 题（含 1 组材料题 3 小题）"
    U->>W: 开始作答
```

## 时序 4：主观题 AI 评分（含防注入与降级）

```mermaid
sequenceDiagram
    actor U as 学员
    participant W as 前端
    participant G as GradingService
    participant L as LLM 网关
    participant K as KeyService
    participant DB as MySQL

    U->>W: 提交答案
    W->>G: POST /sessions/{id}/submit
    G->>DB: 客观题立即判分并返回
    G->>DB: 主观题写 answer_record（待评分）
    G-->>W: 202 + SSE 通道
    W->>G: 订阅 SSE
    G->>K: 取用户 Key（解密）
    G->>G: 组装 prompt：rubric + 题目 + 学生答案（定界符包裹）
    G->>L: chat/completions（temperature 0.2, json schema）
    alt 成功
        L-->>G: JSON 结果流
        G->>G: 校验 0≤score≤满分 / 采分点有依据
        alt 校验通过
            G->>DB: 保存 ai_grade_result
            G-->>W: SSE 推送评分卡片
        else 校验失败
            G->>G: 丢弃无依据命中点，降置信度
            G-->>W: 推送并标注"建议人工复核"
        end
    else 超时或失败
        L-->>G: error
        G->>L: 重试 2 次（指数退避）
        G-->>W: 降级为"自评模式" + 原因说明
    end
    W-->>U: 展示区间分/采分点/评语/免责声明
    U->>W: 发起申诉
    W->>G: POST /feedback
    G->>DB: 进入管理员复核队列
```

## 时序 5：学习包导出与导入

```mermaid
sequenceDiagram
    actor U as 学员
    participant W as 前端
    participant E as BundleService
    participant V as 校验器
    participant M as IdMapper
    participant DB as MySQL
    participant FS as 文件存储

    U->>W: 导出"完整档案"
    W->>E: POST /bundles/export
    E->>DB: 读取题库 + 学习数据（脱敏过滤）
    E->>FS: 写 assets/
    E->>E: 生成 manifest（format/version/bundleId/checksum）
    E->>FS: 打包 zip（manifest 作为第一个 entry）
    E-->>W: { downloadUrl }

    Note over U,FS: —— 换设备 / 换账号 ——

    U->>W: 上传 zip
    W->>V: POST /bundles/import
    V->>V: 读文件头 PK\x03\x04
    V->>FS: 只读 manifest entry（不解压）
    alt 非学习包
        V-->>W: 400 "不是埃思辅学习包"
    end
    V->>V: schemaVersion / checksum / 体积与条目数
    V-->>W: 预览：来自谁、多少题库、多少记录
    U->>W: 确认导入
    W->>M: 启动映射任务
    loop 依赖顺序
        M->>DB: 知识点 → 题库 → 题组 → 题目 → 学习数据
        M->>DB: 写入 localId→newId 映射
    end
    M->>DB: 校验引用完整性
    alt 失败
        M->>DB: 回滚整个事务
        M-->>W: 导入失败，已回滚
    else 成功
        M-->>W: { imported, skipped }
        W-->>U: 跳转"继续学习"
    end
```

## 补一张：会话状态流转（状态机，非时序）

```mermaid
stateDiagram-v2
    [*] --> 已创建
    已创建 --> 进行中 : 开始作答
    进行中 --> 进行中 : 自动保存草稿
    进行中 --> 已过期 : 超时
    进行中 --> 已提交 : 交卷
    已过期 --> 已提交 : 自动交卷
    进行中 --> 已放弃 : 用户退出
    已提交 --> 判分中 : 含主观题
    已提交 --> 已判分 : 全客观题
    判分中 --> 已判分 : AI 返回或降级
    已判分 --> [*]
    已放弃 --> [*]
```
