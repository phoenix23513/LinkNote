# LinkNote 1.2 正式版开发候选

Java 21 / JavaFX 21 / Maven 本地 Markdown 知识管理软件。开发分支为 develop/final-version，main 与 review 分支保持原状。当前交付是待真实 API 与跨机验收的候选版，不能把 Mock 或本机收包测试作为全部 P0 已验收。

## 功能

- 打开笔记库、递归目录树、新建目录、普通笔记和 Paper；手动保存、未保存提示、外部文件指纹冲突保护。
- 删除到恢复区，原路径恢复且拒绝覆盖新文件；重命名保留 UUID、备份并更新有效引用，失败或重启后按写入指纹恢复。
- 标题/根相对路径双链、反链、失效与同名提示；代码和 HTML 区域不生成关系。搜索已保存标题/正文，支持多词、路径和片段。
- 100 节点以内的后台力导向图谱、Note/Paper 区分、有向边、拖动、画布平移、缩放、重新布局和双击打开。
- Paper 作者、年份、venue、DOI、URL、研究问题、方法、贡献、局限、材料范围，未知值与来源随 YAML 保存。
- 统一 AIClient / AITask<R> / AIService；明确标记 Mock，兼容 Chat Completions 的真实客户端，超时、取消、异常和旧建议保护。总结确认后追加保存，Paper 逐项审核保存，公式建议经渲染校验后确认插入草稿。
- PNG/JPEG 入库、相对路径预览、单篇 Markdown 与引用图片 ZIP 分享；Java 围栏内离线关键词、模板与当前块变量补全。

## IntelliJ IDEA 运行

1. 打开本目录的 pom.xml，选择完整 JDK 21 作为 Project SDK 和 Maven Runner JRE；语言级别 21。不要选择 Java 17 或 25 代替。
2. Maven Reload 下载依赖。Maven 工具窗口执行 javafx:run，或在终端执行 mvn javafx:run。
3. 点击“打开笔记库”选择可写目录，或“打开示例”。安装包会把示例复制到用户目录下的新文件夹，避免写入安装位置。
4. Ctrl+S 手动保存。未保存内容可预览，但搜索、反链和图谱只反映成功保存的内容。

```powershell
# 先在本机正确配置 JAVA_HOME 为完整 JDK 21
mvn clean test
mvn '-Dlinknote.desktopSmoke=true' test
mvn javafx:run
```

## Windows 发行

在 Windows x64 完整 JDK 21 下执行；不需要 WiX（app-image）。

```powershell
.\scripts\package-windows.ps1
# 或显式指定本机 JDK，不将该路径提交为配置
.\scripts\package-windows.ps1 -JdkHome 'C:\path\to\jdk-21' -Destination '.\target\windows-release'
```

脚本先执行 Maven 测试、打 JAR、复制运行依赖，再由 jpackage 生成 LinkNote/LinkNote.exe 和包内 runtime。整份 LinkNote 文件夹一起分发，不能只复制 EXE。已有发行目录不会被删除；重复构建请选择新目录。target 与发行二进制不提交 Git。

## 使用 AI

展开“AI 阅读与论文提取”，在“AI 设置”中选择 Mock 或填写完整 HTTPS endpoint（含 /chat/completions）、模型和 API Key。密钥仅保留会话内存；关闭应用后清除，仓库不提供真实密钥。Mock 不会在真实请求失败时自动替代。“测试连接”异步发送固定测试文本，不发送笔记；显示成功或认证、权限、额度/限流、超时、网络/TLS、JSON解析等具体失败原因。完整 endpoint 可使用 DeepSeek 或其他兼容服务的 Chat Completions 地址，兼容性仍以用户实际联调为准。

总结默认发送选区，无选区发送当前正文；执行前展示完整材料与字符数（最多 12000）。Paper 提取仅发送粘贴框中的文本并声明 abstract/excerpt/full_text。结果先审核，Paper 建议需逐项勾选，来源均为未核验。已修改或切换的笔记不能采纳旧结果。

公式补全：把光标放在已有 $...$ 或 $$...$$ 内，点击“AI 公式补全”，确认不超过 1200 字符的局部材料。返回纯 LaTeX 后展示源文和 KaTeX 预览；确认只替换公式内部并标为草稿，再 Ctrl+S 保存。移动光标、编辑或切库会使旧建议失效。渲染通过只表示语法可显示，推导仍需人工检查。

## 图片、分享与补全

“插入图片”支持 PNG/JPEG，单图至多 10 MiB / 1600 万像素，复制到当前库 assets/，正文写相对路径。保存后点“分享 ZIP”，接收者解压整个 ZIP 后打开 note.md。缺图、绝对路径或越界会阻止导出并保留已有包。分享暂限内联图片语法，不会自动携带双链目标笔记；参考式图片会明确拒绝导出。

Java 围栏内输入 ret、sout、fori 或已声明变量名前缀，候选可用上下键选择、Tab/Enter 采纳、Esc 关闭；Ctrl+Space 可主动触发。仅替换当前前缀，保留后文。普通段落、行内代码、其他语言与注释不触发。

## 恢复与限制

删除副本在笔记库 .linknote/recovery；重命名记录在 .linknote/rename_operations。不要把这些目录作为普通笔记导入。发现未完成重命名时，启动入口要求先安全恢复；若文件又被外部修改或旧路径被占用，会保留文件和备份并提示人工处理，不能强行覆盖。

目前不支持文件夹递归删除、文件夹批量移动、多进程并发编辑、自动保存、多标签、RAG、云同步、PDF 导入。P1 Connect/Writing 未排入本次交付。仅大小写文件重命名会拒绝。真实供应商联调、另一台无 JDK Windows 的完整验收和课程 PDF/PPT 交付仍须补齐。

## 文档

- [版本与功能审查](FEATURE_AUDIT.md)
- [最新 V1.2 计划](docs/linknote_v1_2_development_plan.md)
- [软件使用说明](docs/linknote_team_software_guide.md)
- [架构与设计决策](docs/ARCHITECTURE.md)
- [功能验收、步骤与证据](docs/FEATURE_ACCEPTANCE.md)
- [测试报告](docs/TEST_REPORT.md)
- [答辩源码学习指南与问答](docs/DEFENSE_CODE_GUIDE.md)
