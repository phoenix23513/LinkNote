# LinkNote 功能验收报告

日期：2026-12-12（北京时间）；分支 develop/final-version。应用代码基线 1cc2bf1；文档后续提交不更改该代码。最终交付 SHA 由 GitHub 分支 HEAD 和本地 BUILD_INFO 确认。执行者：本轮开发自动化；不代签团队成员或第三方验收。

## 结论与状态口径

已实现原请求P0及用户追加的N12/N13/A09。本机自动回归38项，完整桌面开关下无跳过。真实API用户明确暂不提供真实Key，因此T24/T44保留待验收，不阻塞源码交付；另一台电脑的T32/T40未执行。所有P0已全部验收的结论尚不成立，当前为开发候选版。

“通过”只表示下表列出的实际条件。Mock、本机HTTP模拟服务器、独立目录收包、EXE启动都分别登记，不能互相替代。生产源码35个Java文件，原有3个测试类均保留并扩展。

## 功能、步骤与证据

| 编号 | 功能 | 操作步骤 | 实际结果 | 自动证据 |
|---|---|---|---|---|
| N01 | 库/目录/文件管理 | 打开中文路径空库→新建文件夹→选目录新建Note/Paper→保存→刷新 | 已实现；文件IO自动测试通过，真实窗口覆盖新建Note/Paper | FinalStorageTest、DesktopSmokeTest、ReviewRegressionTest |
| N02 | 编辑、保存与草稿 | 改正文/标题/字段→Ctrl+S→重开；编辑后切换/关闭选继续/放弃 | 通过；保存失败保留草稿；切换/退出提示已走真实窗口 | NoteStorageTest、DesktopSmokeTest |
| N03 | Markdown/公式预览 | 输入标题、表格、代码、行内/独立公式、坏公式→观察WebView | 通过；本地KaTeX渲染及字体加载被桌面用例断言 | MarkdownPreviewTest、DesktopSmokeTest |
| N04 | 双链/失效/歧义 | 唯一标题、两篇同名、路径、缺失、代码/HTML中的链接分别打开 | 解析自动测试通过，正常及失效点击已走真实窗口；歧义提示实现 | NoteStorageTest、MarkdownPreviewTest、LinkIndexTest |
| N05 | 反链 | A两次指B→只一条反链；A↔B→两方向；删链接保存后重建 | 通过；反链按钮跳回来源已走真实窗口 | MarkdownPreviewTest、LinkIndexTest、DesktopSmokeTest |
| N06 | 安全重命名 | 改标题/文件名→确认影响清单→检查UUID/引用/代码；注入冲突/中断后恢复 | 通过自动故障注入；标题改名自动引用与重开已走真实窗口；真实进程强杀待额外验收 | FinalStorageTest、RenameRecoveryTest、IndexRecoveryTest、DesktopSmokeTest |
| N07 | 图谱 | 打开图谱→Note/Paper颜色与有向边→拖拽/滚轮/重布局/双击；101节点超限 | 布局、上限与票据自动测试通过；真实窗口后台布局通过；全部鼠标手势待人工逐项复验 | GraphTest、LinkIndexTest、DesktopSmokeTest |
| N08 | 已保存关键词搜索 | 中文、英文大小写、多词、标题优先、无命中；点结果打开 | 搜索/刷新自动测试通过；UI实现路径/片段/无匹配占位 | FinalStorageTest、ReviewRegressionTest |
| P01 | Paper字段 | 新建→填作者/年份/方法→保存重开→检查null、未知与额外YAML | 通过；真实窗口人工方法字段保存和AI选字段采纳已验证 | FinalStorageTest、NoteStorageTest、DesktopSmokeTest |
| A01 | 统一AI基础 | 切换Mock场景/真实设置→执行→取消/超时/HTTP错误 | 异步测试连接、Mock、取消、超时、本机HTTP协议通过；真实供应商未联调 | AITest、DesktopSmokeTest |
| A02 | 阅读总结 | 选区/正文→发送范围确认→Mock返回→审核保存→检查原正文仍在 | Mock真实窗口完整流程通过；真实总结未联调 | AITest、DesktopSmokeTest |
| A03 | Paper提取 | 粘贴摘要→选范围/字段→逐项勾选→确认→YAML来源verified=false | Mock真实窗口完整流程通过，未知/错类型/伪造核验保护自动测试通过；真实提取未联调 | AITest、DesktopSmokeTest |
| N12 | 图片与ZIP分享 | 导入同名PNG/JPEG→保存→ZIP→独立中文/空格目录解压重开；坏路径导出 | 同名图/离开发送库的独立目录测试通过，WebView实际解码通过；另一台电脑未验 | AssetServiceTest、DesktopSmokeTest |
| N13 | Java补全 | Java围栏输入ret/sout/fori/变量前缀；方向键Tab；非Java/注释不触发 | 规则、前缀替换和过期检查通过；真实窗口方向键/Tab采纳通过 | EditorExtrasTest、DesktopSmokeTest |
| A09 | AI公式补全 | 公式内光标→局部材料确认→预览→确认插草稿→手动保存；移动光标拒绝 | Mock真实窗口通过，非法格式/范围自动测试通过；真实行内/独立公式调用未联调 | EditorExtrasTest、AITest、DesktopSmokeTest |
| Q01 | Windows构建与恢复 | 完整JDK21运行打包脚本→移除系统Java环境→启动EXE→关闭 | app-image干净构建、本机独立启动及包内示例载入通过；无预装JDK的第二台电脑与包内完整功能回归待验 | package-windows.ps1、真实EXE进程窗口检查、RenameRecoveryTest |

## 计划书用例逐项对照

| 用例 | 本轮结果与边界 | 证据 |
|---|---|---|
| T01 | 通过：新建/编辑/保存/重开，身份与正文稳定 | NoteStorageTest、DesktopSmokeTest |
| T02 | 通过：Paper字段与正文往返 | FinalStorageTest、DesktopSmokeTest |
| T03 | 通过：未知YAML字段值保留，排版/注释不承诺逐字保留 | NoteStorageTest |
| T04 | 通过已测输入：缺ID/重复UUID/无效schema排除；更全面损坏样例可补充 | NoteStorageTest |
| T05 | 通过：重复引用仅一条关系，AST保留每个位置 | LinkIndexTest、MarkdownPreviewTest |
| T06 | 通过：双向和自链保留方向 | LinkIndexTest |
| T07 | 通过：代码/HTML不生关系 | MarkdownPreviewTest、FinalStorageTest |
| T08 | 通过解析规则：唯一/歧义/路径；UI有效跳转已测 | NoteStorageTest、DesktopSmokeTest |
| T09 | 通过：新建目标/新增同名/删除后重新解析 | FinalStorageTest |
| T10 | 通过已测越界/保留名/路径输入 | NoteStorageTest、FinalStorageTest、AssetServiceTest |
| T11 | 部分验证：文件冲突、重命名故障保留内容；真实只读磁盘与磁盘耗尽未执行 | NoteStorageTest、RenameRecoveryTest |
| T12 | 通过：注入保存后扫描失败，磁盘保留、索引标待重建并阻止继续写入，刷新后恢复 | IndexRecoveryTest |
| T13 | 通过：外部修改指纹拒绝覆盖；UI提示复制草稿后刷新 | NoteStorageTest |
| T14 | 通过：有效引用逆序改写为路径，UUID和代码保留，真实窗口重开 | FinalStorageTest、DesktopSmokeTest |
| T15 | 自动通过：碰撞、部分写入、模拟中断日志恢复；真正强杀进程未执行 | RenameRecoveryTest、FinalStorageTest |
| T16 | 通过：删除边失效、恢复边重建，恢复拒绝路径占用 | FinalStorageTest |
| T17 | 通过已测标题/正文/多词/英文大小写/无匹配；UI点搜索结果待人工复验 | FinalStorageTest |
| T18 | 通过：空图/100节点/自环、有限坐标、限轮确定性；显式重合坐标输入不是公开接口 | GraphTest |
| T19 | 通过Mock/本机协议：401/403/402/429/500、超时、取消；真实网络服务未测 | AITest |
| T20 | 通过：无效JSON、错类型、无所选字段拒绝或未知 | AITest |
| T21 | 通过：模型sources/verified不可信，用户选择后应用写false；真实窗口检查落盘 | AITest、DesktopSmokeTest |
| T22 | 部分验证：快照revision比较、公式移动光标过期；多库切换的全部任务排列未逐个UI执行 | AITest、DesktopSmokeTest |
| T23 | 存储/界面保护已实现；AI字段采纳后真实写入故障的完整UI场景未独立执行 | NoteStorageTest、IndexRecoveryTest；待专项UI补验 |
| T24 | 未执行：需要真实服务与材料人工核查 | 无真实调用证据 |
| T25 | 已实现12000字符预算与完整范围预览，公式1200；超长UI专项待补 | AIRequest、CompletionTask |
| T26–T31 | 未实现/未承诺：P1 Connect、Writing、BFS | 无 |
| T32 | 部分通过：本机app-image、无系统Java路径环境可启动；非第二台无JDK电脑 | test-evidence/windows-package.txt |
| T33 | 已执行源码/暂存文件扫描；密钥只内存，发行脚本不保存个人JDK路径 | Git扫描、THIRD_PARTY_NOTICES |
| T34 | 通过：备份、临时文件与根assets排除，不污染目录/搜索/索引 | NoteStorageTest、ReviewRegressionTest |
| T35 | 通过：确认清单后改来源，提交拒绝且目标/外部内容保留 | IndexRecoveryTest |
| T36 | 通过故障注入：部分写入后外部修改，保留外部文件与备份，阻止继续使用未完成操作 | RenameRecoveryTest |
| T37 | 自动通过100/101上限；真实窗口101再降回100的整段流程待补验 | GraphTest |
| T38 | 票据规则通过：会话/代号/请求任一不符都拒绝；强制重排返回顺序的窗口注入待补验 | GraphTest、GraphWindow |
| T39 | 通过：同名源图独立入库/ZIP重开与WebView实际解码 | AssetServiceTest、DesktopSmokeTest |
| T40 | 部分通过：另一独立中文空格目录可重开，无需原库；另一台电脑未执行 | AssetServiceTest |
| T41 | 通过：缺图/绝对/越界/远程路径拒绝，旧ZIP保留 | AssetServiceTest |
| T42 | 通过规则与真实窗口方向键/Tab，后文保留 | EditorExtrasTest、DesktopSmokeTest |
| T43 | 规则/过期检查通过；Esc与全部光标/切换组合待人工UI复验 | EditorExtrasTest、JavaCompletionPopup |
| T44 | 未执行真实调用；Mock行内公式确认插稿、手动保存和渲染通过 | DesktopSmokeTest、EditorExtrasTest |
| T45 | Mock移动光标过期及基础取消/超时/非法格式通过；所有延迟/切库排列待专项补验 | AITest、EditorExtrasTest、DesktopSmokeTest |

## 可复现命令与证据位置

```powershell
mvn clean test
mvn '-Dlinknote.desktopSmoke=true' test
mvn javafx:run
.\scripts\package-windows.ps1 -JdkHome '<Windows JDK 21>' -Destination '.\outputs\windows-final'
```

本地JUnit明细在target/surefire-reports，真实窗口截图在target/desktop-evidence.png（仅本机证据，不提交用户屏幕与二进制）。精简测试摘要在docs/test-evidence/automated-summary.txt。清理target会删除原始报告；重新执行命令可重建。包内BUILD_INFO记录源提交与干净状态，发行二进制在outputs/，按.gitignore不进入Git。

## 待验收与限制

真实总结/Paper/公式调用、另一台无JDKWindows、跨机ZIP收包、发布包完整控件流程、图谱全部鼠标操作、只读盘/磁盘耗尽、真实进程强杀恢复、100篇20KB样例三次性能测试，以及T23完整UI失败注入尚未执行。图片分享仅支持内联PNG/JPEG，双链目标不会自动打包。Java补全是规则实现，不是完整Java语义分析。仅大小写文件重命名拒绝。P1/P2不伪装成已完成。课程最终PDF/PPT、成员贡献与权重仍由团队确认。
