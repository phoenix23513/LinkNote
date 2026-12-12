# LinkNote 正式版源码审查

审查日期：2026-12-12（Asia/Shanghai）。本报告先于本轮功能修改形成。

## 版本关系

- 用户工作目录为 `E:\grade 2\grade 2 autumn\LinkNote-main`，实际 Maven 根目录为其下 `LinkNote-main`。
- 外层和 Maven 根目录均没有 `.git`，不能取得本地分支、提交、remote 或未提交差异。
- 经 GitHub HTTPS 页面读取，main 当前为 `877b236fbdca5730589c7468a61c273f8466d801`；下载该 SHA 的官方源码 ZIP，逐文件 SHA-256 比对，所有远程源码文件均与本地一致。
- 邻目录存在 Windows RC 包 `linknote-windows-x64-rc-60c01cf(1)`；未将 EXE、JAR 或 class 作为源码，不推测其实现。用户确认当前中期源码即正式版开发基础。
- 原始 `LinkNote-main.zip` 和 RC 包保持原状。没有旧版覆盖新版操作。
- Git 的 Windows / OpenSSL TLS 最初均报告证书信任失败；未关闭证书验证。随后使用 PowerShell 原生 HTTPS（正常证书校验）读取 Git smart HTTP 的 refs 与 upload-pack，获得真实 Git 对象包；`git index-pack --strict` 校验成功后导入历史，恢复 main 与 origin/main 到上述 SHA，通过 `git read-tree main` 仅建立索引而不覆盖工作文件，并创建 `feat/final-p0`。推送和 PR 权限仍待后续验证。
- 原 JAVA_HOME 无效；找到 IDEA 2024 JBR 21.0.3，可用于 Java 21 构建。系统另有 JDK 17、25，不能误记为 21。

## 初始实现与 P0 缺口

| 需求 | 初始状态 | 核心类 | 原有测试 | 缺口 |
|---|---|---|---|---|
| N01 库与文件管理 | 部分 | MarkdownNoteRepository、LinkNoteApp | NoteStorageTest | UI 只扫描单层；无目录树、文件夹、删除恢复 |
| N02 编辑保存 | 已实现基础 | Note、MarkdownNoteRepository、LinkNoteApp | NoteStorageTest、DesktopSmokeTest | 统一服务入口、导入确认待补 |
| N03 预览 | 已实现基础 | MarkdownPreview、MathSyntax、KaTeXAssets | MarkdownPreviewTest、DesktopSmokeTest | 失效/歧义可见标记待补 |
| N04 双链 | 已实现基础 | NoteCatalog、MarkdownPreview | NoteStorageTest、MarkdownPreviewTest | 需防同名与新功能回归 |
| N05 反链 | 已实现基础 | LinkIndex | MarkdownPreviewTest、DesktopSmokeTest | 图谱应复用此索引 |
| N06 重命名 | 未完成 | LinkNoteApp 仅改标题后提醒手工修复 | DesktopSmokeTest 原型用例 | 引用自动改写、备份、指纹保护与恢复缺失 |
| N07 图谱 | 未实现 | 无 | 无 | 节点、边、布局、拖拽、缩放、跳转、布局代号 |
| N08 搜索 | 未实现 | 无 | 无 | 基于已保存目录的标题/正文搜索、路径摘要 |
| P01 Paper | 未实现 | repository 仅接受 type=paper | 无 | PaperData、PaperNote、字段表单与往返存储 |
| A01 AI 基础 | 未实现 | 无 | 无 | Client、泛型任务、异步 Service、设置、取消/超时/异常 |
| A02 总结 | 未实现 | 无 | 无 | 选区/正文范围提示、结果审核、版本校验与确认保存 |
| A03 Paper 提取 | 未实现 | 无 | 无 | 字段白名单、未知、未核验来源、逐项审核 |
| Q01 发布恢复 | 未实现 | 无发行脚本 | 无 | Windows app-image 构建及独立启动验证 |

## 保护与实施约束

保留 3 个原有测试类，随行为演进更新过时的手工修复断言，不能移除有效覆盖。全部笔记写入集中到存储层，保存成功才重建同一套 NoteCatalog / LinkIndex。外部改动冲突停止覆盖。密钥只保留会话内存，不写入仓库。真实 API 无凭据时标为未联调；无 JDK 目标机测试不得写成通过。

最终实现、测试步骤与证据另见 `docs/FEATURE_ACCEPTANCE.md`；本表保留开发前状态，避免把初始缺口写成既有功能。

## SSH 恢复后的增量审查（2026-12-12）

用户提供已修复的 SSH 443 环境后，origin 改为 `git@github.com:phoenix23513/LinkNote.git`，正常执行 `git fetch origin`。main 仍为 `877b236fbdca5730589c7468a61c273f8466d801`；review/v1-2-dev-baseline 为 `3fe89c253c8fa9085746d27c8f43696d3d09deea`，包含 5 个 main 后的提交：基础图谱、重命名、搜索、边界保护、开发文档。

保留已经完成的 4 个本地提交，从它们的 HEAD 创建 `develop/final-version`。未合并、修改或推送 main/review 分支。review 已有功能与本轮代码有重叠，因此按差异吸收 HTML 解析实现及测试，并用适配后的测试覆盖附件扫描、外部 YAML 冲突；不复制第二套图谱、搜索、重命名和链接索引。新增 `ReviewRegressionTest`、`LinkIndexTest`，保留原有测试。

review 计划还新增 N12（图片分享）、N13（Java 补全）、A09（AI 公式补全）。用户明确确认纳入本次 P0，现以该计划为正式范围；实现和实际验收结果见 `docs/FEATURE_ACCEPTANCE.md`。初始审查表仍表示开发前状态。

## 本轮交付状态

已在 develop/final-version 按模块保留提交：原子存储/Paper、异步AI、知识图谱、恢复与边界修复、图片分享、Java和AI公式、主窗口/发行、BYOK连接测试、架构/答辩/验收文档。完整桌面回归38项通过（0跳过），mvn clean test默认跳过1项桌面用例，其余37项通过。干净提交4e4bd80的Windows app-image在本机禁用系统Java路径时启动并打开包内示例。用户明确真实Key后续在IDEA中配置，真实供应商测试仍待验收，不作为本轮源码交付阻塞。第二台电脑与其他未执行项按FEATURE_ACCEPTANCE登记。
