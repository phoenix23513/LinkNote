# LinkNote 期末答辩源码学习指南

对应 develop/final-version。先运行示例，再按本文件设置断点阅读；只讲实际源码行为。真实 API、跨机图片和目标机验收状态见 FEATURE_ACCEPTANCE，不能把 Mock 说成真实调用。

## 1 架构与依赖

```mermaid
flowchart LR
 U[JavaFX LinkNoteApp] --> N[NoteService]
 N --> R[MarkdownNoteRepository]
 R --> M[(Markdown + YAML)]
 N --> C[NoteCatalog]
 C --> I[LinkIndex]
 U --> G[GraphWindow / ForceLayout]
 G --> I
 U --> A[AIPane]
 A --> S[AIService]
 S --> T[AITask R]
 S --> CL[AIClient]
 U --> F[AssetService]
 U --> J[JavaCompletion]
```

控制器连接对象；存储层处理文件；索引是已保存数据的派生状态；AI任务和布局只计算值，不直接写入笔记。

## 2 核心类职责

| Java类/接口 | 职责 |
|---|---|
| LinkNoteLauncher | 发行包普通入口，调用 Application 启动，避免 classpath 的 JavaFX 启动特殊判断 |
| LinkNoteApp | 组合各模块、单个活动文档、脏状态、切换/关闭、统一提交和 UI 刷新 |
| Note | 不可变保存快照；身份、标题、路径、YAML、正文和指纹；保留值比较 |
| PaperNote | 继承 Note，覆盖 isPaper 并持有结构化 PaperData |
| PaperData | 字段类型验证、深度冻结、未知值、人工编辑、按选择采纳及未核验来源 |
| MarkdownNoteRepository | UTF-8/YAML 编解码、扫描、原子保存、文件夹、新建、删除恢复、重命名日志及安全回滚 |
| NoteService | 一个库会话的协调；保存成功后重建 NoteCatalog 和 LinkIndex；已保存搜索 |
| AssetService | PNG/JPEG校验、复制入库、库内图片data URI、事务式ZIP导出 |
| SampleVault | 把包内示例复制到新的用户可写目录，不覆盖用户已有示例 |
| NoteCatalog | 由有效保存快照解析唯一标题/根相对路径，报告FOUND/AMBIGUOUS/MISSING |
| LinkIndex | 从同一目录与AST双链构建入链和有效有向边 |
| MarkdownPreview | flexmark AST、受限HTML、双链区间与改写、图片/公式区间、本地预览 |
| MathSyntax | flexmark自定义行内解析扩展，只把正文数学语法变为Formula AST节点 |
| KaTeXAssets | 从依赖JAR读取并提供本地KaTeX脚本、CSS、字体与CSP |
| ForceLayout | 纯数据、限轮、确定性力导向计算及会话/代号/请求票据 |
| GraphWindow | 图谱窗口、后台布局、过期丢弃、节点与边绘制、交互跳转 |
| PaperEditor | 字段控件与草稿签名，读取为PaperData；没有磁盘写权限 |
| AIPane | 设置、发送范围预览、异步状态、逐项审核和确认回调；公式渲染审核 |
| JavaCompletion | Java围栏/字符串/注释识别，关键词/模板/块内变量集合，过期范围校验 |
| JavaCompletionPopup | 候选菜单、方向键、Tab/Enter/Esc、只替换当前前缀 |
| AIClient | 统一异步模型传输接口，真实/Mock多态，不接触笔记文件 |
| CompatibleAIClient | HttpClient适配Chat Completions JSON、鉴权、状态/结构/体积检查，禁止重定向 |
| MockAIClient | 显式模拟成功、延迟、异常、畸形响应；不伪装真实服务 |
| AITask<R> | 泛型任务契约：构建AIRequest，解析AIResponse为R |
| ReadingTask | 当前材料总结提示与文本结果 |
| PaperTask | 所选字段JSON解析、白名单、未知项、应用控制的证据范围与来源 |
| CompletionTask | 公式小上下文请求、纯LaTeX校验，本地保留区间与光标 |
| AIService | 构造注入客户端、后台请求与解析、一次一个任务、超时取消和结果封装 |
| AISettings | 会话内endpoint/model/key/timeout验证，不自动生成含密钥的toString |
| AIRequest / AIResponse | 统一输入输出值对象，材料/响应非空和长度限制 |
| NoteSnapshot | 本地会话、UUID、编辑版本、正文/元数据及磁盘基线，供采纳比较 |
| AIResultEnvelope<R> | 本地taskId、快照、客户端模式和泛型结果的封装 |
| CompletionResult | LaTeX建议与本地绑定的替换范围、光标、显示类型 |
| Json | 统一受限JSON解析器配置，限制深度和字符串大小 |

## 3 面向对象关系

```mermaid
classDiagram
 Note <|-- PaperNote
 PaperNote *-- PaperData
 AIClient <|.. MockAIClient
 AIClient <|.. CompatibleAIClient
 AITask <|.. ReadingTask
 AITask <|.. PaperTask
 AITask <|.. CompletionTask
 AIService o-- AIClient
 AIService ..> AITask
 NoteService o-- MarkdownNoteRepository
 NoteService *-- NoteCatalog
 NoteService *-- LinkIndex
```

继承表达 Paper 与普通 Note 的共用身份/保存契约。接口多态让服务替换真实客户端与 Mock；泛型使 PaperTask 得到 PaperData，ReadingTask 得到 String，避免把所有结果当字符串再强制转换。构造注入使 AITest 可以注入可取消的假客户端。封装与不可变快照让后台计算不读取正在变化的控件。

## 4 打开、编辑、保存的完整调用链

打开库：按钮 → LinkNoteApp.openVault → Repository.pendingRenames（先恢复）→ new NoteService → Repository.scan → checkedNotePath/read/decode → 排除损坏、重复UUID、.linknote和根assets → NoteCatalog → LinkIndex → refreshLibrary → displayNote。

打开普通外部Markdown：先提示导入；Repository.importMarkdown 在指纹保护下补入稳定UUID与时间。原有外部YAML与应用id/type冲突时停止，不猜测映射。笔记快照是磁盘版本，TextArea与PaperEditor是编辑草稿。

编辑：控件监听 → revision单调递增 → isDirty/refreshDraftStatus → 延迟预览；正文即使改回旧值，AI版本仍不同。反链、搜索与图谱在此时不改。

保存：Ctrl+S → saveCurrentNote → PaperEditor.read（若Paper）→ NoteService.save → Repository.save → savedBytes编码/预解码 → SHA-256核对 → 同目录临时文件 → 再核对 → ATOMIC_MOVE替换 → 返回新Note → NoteService.refresh → 更新目录/索引/搜索/图谱 → displayNote，才显示已保存。保存异常保留草稿。

删除恢复：确认影响 → Repository.delete核对指纹 → 写恢复记录 → 将文件移入隐藏恢复区；恢复读取记录/校验指纹/检查UUID及占用 → 无覆盖move回原路径 → 重建。

## 5 双链、反链、重命名、图谱原理

MarkdownPreview使用flexmark AST找WikiLink，并排除代码及HTML作用域；提供与正文绑定的start/end区间。NoteCatalog先分标题和含斜线的根相对路径，唯一命中才有效。失效/歧义不会造出真实图节点。

LinkIndex遍历来源笔记的双链，解析到目标UUID后，将来源放入incoming映射，并把(sourceUUID,targetUUID)放入Set。反链查询与图谱取边都来自它。重复写两次同一链接不会出现两条关系，自链保留有向语义。

重命名：NoteService先刷新保存快照，按旧目录解析每个AST链接，只改真正指向目标UUID的区间；从后向前替换为新根相对路径。Repository先生成替代字节/备份/指纹日志，再逐文件校验和提交。失败恢复仅接受仍匹配本次after指纹的文件，外部再改过的内容不会被回滚覆盖。多文件操作不宣称原子事务。

ForceLayout初始化圆形坐标，计算两点斥力与边引力，应用速度衰减、速度上限和边界，最多240轮。n≤100；时间复杂度O(I(V²+E))。GraphWindow用后台执行器计算，在JavaFX线程提交前比较vaultSession、indexGeneration、layoutRequest，丢弃旧库或旧请求结果。节点拖拽只改变展示坐标，不写笔记。

## 6 AI请求、异步和确认流程

设置的“测试连接”复用异步AIService，发送固定测试材料并显示HTTP认证/权限/余额/限流、网络/TLS、超时或解析原因，不发送笔记。真实接口兼容性以用户后续的DeepSeek或第三方服务联调为准。

AIPane捕获NoteSnapshot → AITask构建请求 → 用户查看发送范围并确认 → AIService在后台调用AIClient.complete → HttpClient.sendAsync或Mock → 后台parseResponse → AIResultEnvelope → Platform.runLater显示。

AI结果没有Repository引用，不能直接保存。总结确认后由主窗口追加并走同一保存入口；Paper只采纳勾选字段，未知不清空人工值，来源写verified=false。采纳前比较本地快照，保存时再比较磁盘，防止旧建议覆盖新稿。取消/超时取消传输，晚到回调用token丢弃。

公式任务额外绑定公式内部区间和光标，限制1200字符，模型不能提供替换位置。返回纯LaTeX后先做长度/分隔符/括号检查，再用本地KaTeX校验完整公式能否渲染。用户确认只改草稿，Ctrl+S后持久化。语法可渲染不等于推导正确。

## 7 数据结构及选择

| 结构 | 用处和理由 |
|---|---|
| List<Note>不可变快照 | 目录顺序稳定，可直接遍历、搜索和布局 |
| Map<UUID,List<Note>> | 快速反链查询，UUID不随重命名变化 |
| Set<Edge> | 去重关系，保留方向与自链 |
| Map<String,Object> + List | 保留未知YAML字段，PaperData对已知字段加类型验证和深度冻结 |
| AST节点源码区间 | 避免正则误改代码、转义、HTML；逆序替换避免偏移漂移 |
| Properties操作日志 | 课程IO范围内保存from/to/before/after/phase，不引入数据库 |
| double[]坐标/速度 | 小图布局内层循环简洁，Map UUID→下标连接边 |
| CompletableFuture<R> | 组合异步请求、解析、超时和取消，保持结果类型 |
| LinkedHashMap候选 | Java关键词/模板/变量去重并保持可预测顺序 |
| ZipOutputStream | 流式生成单篇笔记及图片分享包，不捆绑整个库 |

## 8 异常处理和测试设计

IOException表达磁盘、编码、越界与协议问题；IllegalArgumentException表达字段/设置输入不合法。异常传回UI并保留草稿；有效异常不吞掉。HTTP错误只展示状态，禁止打印Authorization。原子替换不支持时明确失败，不悄悄降为不安全覆盖。

单元测试用@TempDir隔离真实文件；不仅断言返回值，还重读字节/指纹/UUID、反链和备份。RenameRecoveryTest用写入观察点注入第一次写入后的故障、外部修改和进程中断状态；验证冲突时保留文件。AITest使用Mock与本机HttpServer，不消耗真实API额度，也不冒充供应商联调。GraphTest检查100/101节点、确定性及旧票据。AssetServiceTest在独立接收目录解压，不依赖发送端图片。DesktopSmokeTest真实创建窗口并驱动控件，等待WebView和后台结果，保存后再重开核对。

## 9 按模块答辩问答

### 1 文件与存储

1. **为什么Note不直接绑定TextArea？** Note是最后保存快照，TextArea是草稿。分离后保存失败仍能保留编辑内容，并能判断脏状态。

2. **指纹为什么用SHA-256而不是修改时间？** 修改时间/长度可能不变；内容哈希能发现实际字节变化，保存前与加载基线比较。它仍不是跨进程事务锁。

3. **临时文件为什么放同目录？** 同一文件系统上更可能支持原子move；先写完并验证才替换原文件，失败清理临时文件。

4. **删除为什么不直接Files.delete？** 先保留可恢复副本与原路径/指纹；恢复拒绝覆盖用户后来创建的文件。

5. **为什么先写磁盘再改索引？** 索引描述已保存事实。写入失败时提前更新会让图谱、反链、搜索展示不存在的数据。

### 2 双链与重命名

1. **为什么不用正则替换所有[[旧名]]？** 正则会误改代码、HTML、转义或歧义标题；AST区间加旧目录解析能限定真实引用。

2. **同名标题如何处理？** 零匹配失效，一个匹配有效，多个歧义；用户用根相对路径消歧。

3. **反链为什么不写回目标文件？** 反链由来源正文推导，写回会造成两份权威关系和一致性问题。

4. **重命名为什么备份还不够？** 回滚时文件可能已被其他程序修改，必须核对after指纹，否则备份会覆盖新内容。

5. **多文件修改为什么不能说原子？** 每个文件的原子替换不能构成跨文件原子提交，故用日志、阶段和安全恢复处理部分成功。

### 3 图谱

1. **图谱关系从哪里来？** 直接取当前LinkIndex.edges；与反链共用解析结果，没有第二个索引。

2. **力导向算法用了哪些力？** 节点间斥力、边吸引力，加速度衰减、速度上限和边界，限轮保证终止。

3. **为什么限制100节点？** 两两斥力每轮O(V²)，上限控制桌面响应。超限只暂停图谱，笔记功能继续。

4. **后台计算结束为什么还要校验票据？** 计算期间可能切库、刷新或重新布局；只允许当前会话/索引/最新请求更新画布。

5. **拖动节点会改变笔记吗？** 不会；改变的是展示坐标，UUID关系仍由磁盘正文重建。

### 4 Paper与模型

1. **继承体现在哪里？** PaperNote extends Note，共用身份和保存契约，额外封装PaperData并覆盖类型方法。

2. **为什么未知用null/空列表加unknown_fields？** 避免把未取得证据误认为确认不存在，也避免模型编造作者/DOI。

3. **怎样保存未识别的YAML字段？** 解析为普通映射，更新已知字段时保留其他键值，重新序列化不保证原排版和注释。

4. **为什么AI来源不能直接verified=true？** 模型不能替代人工核验；应用采纳时强制写false，外部可信来源仍需人核查。

5. **为什么Paper结构字段不再自动复制一份正文？** 两个同义位置容易分歧；字段以paper映射为准，正文是材料和个人笔记。

### 5 AI与异步

1. **接口多态带来什么实际收益？** AIService只依赖AIClient，替换Mock/真实客户端不用改服务或界面任务调用。

2. **AITask<R>的R有什么作用？** 让不同任务保留String/PaperData/CompletionResult等类型，统一调度仍能安全解析结果。

3. **为什么不能在JavaFX线程调用网络？** 网络耗时不可预测，会阻塞输入与重绘；请求和解析后台执行，结果通过Platform.runLater显示。

4. **怎样防止旧结果覆盖新正文？** 本地封装会话、UUID、revision、正文/元数据/指纹，采纳前比较，保存时再核对磁盘；公式还比较位置。

5. **取消后响应晚到会怎样？** 服务取消活动Future与传输，UI递增token忽略旧回调；不会写文件。

6. **真实HTTP测试通过等于真实模型通过吗？** 不等于。本机HttpServer只能证明协议适配，供应商鉴权、额度、模型质量和兼容性仍需真实联调。

### 6 图片与本地补全

1. **跨电脑图片为什么不能存绝对路径？** 接收者没有发送者路径；导入库内并写相对路径，ZIP带上图片后才能脱离原库重开。

2. **同名图片如何避免覆盖？** 每次入库生成唯一UUID文件名；ZIP只携带当前笔记实际引用的图片。

3. **导出遇到缺图如何保证旧包？** 先验证全部引用，写临时ZIP，完整成功才原子替换；失败不破坏旧包。

4. **Java补全为何不用AI？** 关键词、模板、当前块变量可本地规则生成，离线、可预测，也不上传代码。

5. **如何避免补全删掉后文？** 只替换start到caret的捕获前缀，检查原文和光标没有变化，保留end之后所有文本。

6. **为什么公式采纳不自动保存？** 最新计划要求确认先插入草稿，让用户核对公式，再通过Ctrl+S显式持久化。

### 7 工程测试与发布

1. **JUnit用临时目录有什么好处？** 隔离用户笔记，能用真实文件操作验证保存、冲突和恢复，不污染项目样例。

2. **故障测试为什么不能只抛异常就结束？** 必须检查磁盘、备份、索引和草稿是否保持预期，才能证明失败路径不会丢数据。

3. **为什么保留单独桌面测试开关？** 普通单测不要求桌面；显式开关运行真实JavaFX/WebView，不能把跳过写成通过。

4. **app-image为什么要包含整个runtime？** 接收者运行EXE时不依赖本机JAVA_HOME，JavaFX native及JAR也须随包保留。

5. **构建成功可以直接说发布验收通过吗？** 不可以；还要运行EXE、检查预览和文件流程，并在无JDK目标机与跨电脑收包条件下验收。

## 10 建议分工与演示断点

A讲文件生命周期、Repository原子保存及恢复；B讲AST/目录解析、反链、重命名与ForceLayout；C讲PaperData、AITask泛型、Mock/真实客户端和审核。每人都跟读一次完整保存链，并能指出失败时哪个对象保留草稿。实际贡献与权重由团队按提交和测试证据登记，本文件不虚构成员工作量。
