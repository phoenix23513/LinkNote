# LinkNote 正式版架构与实现决策

2026-12-12；基线 main 877b236 + review 3fe89c2 中已核对的修复，最终分支 develop/final-version。需求 N01–N08、N12、N13、P01、A01–A03、A09、Q01。团队审查/合入 main 和目标机验收是独立步骤，本轮不代为批准。

## 模块关系

```mermaid
flowchart TB
 UI[LinkNoteApp 文档生命周期] --> NS[NoteService 库协调]
 UI --> PE[PaperEditor 草稿表单]
 UI --> AIUI[AIPane 发送与审核]
 UI --> G[GraphWindow]
 UI --> JC[JavaCompletionPopup]
 NS --> R[MarkdownNoteRepository]
 NS --> C[NoteCatalog]
 NS --> I[LinkIndex]
 NS --> MD[MarkdownPreview AST]
 G --> I
 G --> F[ForceLayout 后台计算]
 AIUI --> AS[AIService]
 AS --> T[AITask 泛型任务]
 AS --> CL[AIClient]
 CL --> MC[MockAIClient]
 CL --> RC[CompatibleAIClient HttpClient]
 UI --> A[AssetService]
 R --> D[(Markdown YAML / 恢复日志)]
 A --> IMG[(assets 和分享 ZIP)]
```

## 已采用的选择

| 选择 | 理由与边界 |
|---|---|
| Markdown/YAML 为唯一可信数据源 | 无数据库；NoteCatalog、LinkIndex、搜索和图谱可以重建。恢复资料不参与正常扫描 |
| Note 从 record 改为不可变普通类，PaperNote 继承 | 保留原取值方法及快照值比较，PaperData 深度冻结映射/集合；Note 的 UUID 和路径不能被表单修改 |
| NoteService 是 UI 的持久化协调入口 | Repository 集中实际 NIO 修改；单文件临时写入 + 指纹核对 + 原子替换。文件操作成功后才刷新派生索引 |
| 单套关系索引 | MarkdownPreview 同一 AST 提供跳转、引用区间和代码/HTML 排除；LinkIndex 派生边及反链。GraphWindow 不解析第二遍关系 |
| 重命名操作日志 | 先验证和备份，逐文件再次核对指纹；多文件不宣称原子事务。回滚只接受本次写入指纹，冲突时保留文件与备份并阻止继续写入 |
| 外部 YAML 保留字段冲突时停止 | 吸收 review DEF-001 的保护，不能把引用系统使用的 id/type 悄悄改成应用身份。缺元数据的纯 Markdown 需导入确认 |
| 根目录 assets 排除 | 吸收 review 附件扫描规则，附件内重复 UUID 不能污染有效目录、搜索和图谱；notes/assets 仍可以是普通目录 |
| 固定上限 100 的自主力导向布局 | O(轮数×(V²+E))，固定初始坐标、240 轮、斥力/引力/衰减/边界；结果带会话、索引代号和请求号 |
| 泛型 AI 任务和构造注入 | AIService 不识别具体任务类型；ReadingTask、PaperTask、CompletionTask 决定解析。客户端不持有 Repository，不能直接写文件 |
| API Key 会话内存 | 真实 HTTP 关闭重定向、不回显认证头、不落磁盘。Mock 是用户显式选项，无隐式回退 |
| 文件图片只以内存 data URI 进入预览 | AssetService 校验根内真实路径、类型、体积和像素；远程图片不自动访问。导出先全部校验，再原子替换 ZIP |
| 本地 Java 规则补全 | 课程范围使用集合、正则、围栏和字符串状态扫描，不引入语言服务器。菜单保存原文/光标边界并拒绝过期候选 |
| Windows 非模块化 app-image | 普通 Launcher + 依赖 JAR + JavaFX Windows native + jpackage 运行时；首次依赖下载联网，最终本地功能可离线 |

## 保存调用链

LinkNoteApp.saveCurrentNote → PaperEditor.read（Paper 时）→ NoteService.save → Repository.save → 校验 SHA-256 → UTF-8 编码并预解码校验 → 写同目录临时文件 → 再核对指纹 → ATOMIC_MOVE → NoteService.refresh → NoteCatalog/LinkIndex → 刷新目录、搜索、反链、图谱 → displayNote 标记已保存。失败保留编辑草稿；磁盘外部改动拒绝覆盖。

重命名在短暂 UI 提交期间同步完成；计划包含每个原快照、目标路径和新正文；Repository.commitChanges 负责持久化日志。索引更新由保存后的完整扫描完成，单实例设计不承诺进程间事务。

## 异步边界

网络、响应解析和图谱布局均离开 JavaFX 线程。AIService 用 CompletableFuture 和虚拟线程执行器，超时/取消向传输任务传播；AIPane 在 Platform.runLater 中显示结果。提交采纳时比较本地 NoteSnapshot（库会话、UUID、单调编辑版本、正文、元数据、磁盘指纹）；保存还会独立核对磁盘。公式额外比较光标和本地捕获的区间，并用 WebView/KaTeX 渲染验证。模型不能决定文件路径、ID 或来源核验标记。

## 尚待验收

真实供应商兼容性/费用/响应质量（用户明确后续在IDEA联调，不阻塞本轮源码交付）；另一台无 JDK Windows 启动；另一台电脑分享图片；100 篇20KB库的三次性能测量。现有自动测试与本机运行不能替代这些条件。完整记录见 FEATURE_ACCEPTANCE 与 TEST_REPORT。
