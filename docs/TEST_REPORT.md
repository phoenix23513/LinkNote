# LinkNote 正式版测试报告

执行日期：2026-12-12（Asia/Shanghai）；应用代码提交1cc2bf1，分支develop/final-version。基线main 877b236，review参考3fe89c2。后续文档提交不改变被测Java代码；最终HEAD从Git读取。

## 实际环境

Windows 11家庭版中文版，版本10.0.26300，Intel Core Ultra 5 225H，中文用户目录与包含空格的项目路径。最终回归使用OpenJDK21.0.2（从OpenJDK官方归档下载并核对SHA-256），Maven3.9.12、JavaFX21.0.10。早期基线测试使用IDEA内置JBR21.0.3。JDK下载在系统临时目录，不写个人路径到仓库配置。

## 命令与结果

| 命令 | 实际结果 |
|---|---|
| mvn clean test | BUILD SUCCESS；发现38项，37通过，1项桌面用例按默认开关跳过；0失败/0错误 |
| mvn '-Dlinknote.desktopSmoke=true' test | BUILD SUCCESS；38项通过，0失败/0错误/0跳过；含真实JavaFX窗口与WebView |
| mvn javafx:run | 真实窗口标题LinkNote1.2；正常关闭后退出码0，BUILD SUCCESS |
| scripts/package-windows.ps1 -JdkHome <完整JDK21> -Destination <目录> | 干净提交4e4bd80构建成功；禁用系统Java环境、在项目外启动EXE，实际点击包内示例并载入矩阵分块；BUILD_INFO为dirty=false |
| Git SSH fetch / push --dry-run | 已读取main/review真实历史，开发分支创建dry-run成功；正式推送以交付记录为准 |

## JUnit分组

| 测试类 | 项数 | 覆盖 |
|---|---:|---|
| AITest | 5 | Mock、身份快照、Paper结构/来源、超时/取消、本机Chat协议、401/403/402/429/500、设置保护 |
| AssetServiceTest | 2 | 同名图片、独立目录ZIP重开、图片字节、非法/缺图路径、旧ZIP保护 |
| DesktopSmokeTest | 1 | 原有真实窗口流程+Paper人工字段/Mock提取/总结/公式审核+图谱布局+图片解码+Java键盘补全 |
| EditorExtrasTest | 3 | Java围栏/关键词/模板/变量、非Java/注释、前缀/旧候选、公式区间/非法文本 |
| FinalStorageTest | 7 | 目录/搜索/删除恢复、恢复占用、AST改写、重名、Paper往返、提交预检、关系重建 |
| GraphTest | 2 | 空图/100/101节点、自环/有限坐标、确定性、旧会话/代号/请求票据 |
| LinkIndexTest | 1 | 同源有效有向边、自链、双向、反链 |
| MarkdownPreviewTest | 5 | 渲染、AST链接、代码/HTML边界、远程图片阻止 |
| NoteStorageTest | 5 | 原有UTF-8/UUID/未知字段、冲突、扫描/重复ID、路径解析、普通Markdown |
| ReviewRegressionTest | 2 | 吸收review的根assets排除及外部id/type冲突保护 |
| IndexRecoveryTest | 2 | 保存已成功但索引失败、刷新恢复；重命名确认后来源变化 |
| RenameRecoveryTest | 3 | 首次写入后故障回滚、外部再改不覆盖、模拟进程中断日志重开 |
| 合计 | 38 | 完整桌面开关下均通过 |

## 真实窗口覆盖的调用与磁盘证据

设置中的Mock测试连接成功（异步，不发送笔记）；从正常控件入口新建Note、编辑表格与公式、保存；点击双链与反链；关闭时继续/放弃；标题重命名影响确认后检查来源文件自动改为根相对路径；失效链接提示；重新创建窗口并打开文件。随后新建Paper填方法，Mock总结确认追加保存，MockPaper提取逐项选择研究问题并检查sources.verified=false，Mock公式通过KaTeX预览后只插入草稿，再Ctrl+S；图谱后台布局完成；本地图片在WebView complete且naturalWidth正确；光标移动后公式采纳禁用；Java候选方向键+Tab替换前缀并保留后文。

## 本轮发现并修复的问题

- Paper共享空集合被YAML序列化为别名，与禁别名读取规则冲突；递归复制普通容器后序列化，往返测试通过。
- SplitPane控件皮肤和WebView加载是异步；桌面测试等待真实布局/加载条件，保留原功能断言。
- Java补全采纳引发光标监听清空Offer，造成空指针；采纳先捕获不可变候选并在提交阶段隔离监听，方向键/Tab桌面回归通过。
- review差异暴露HTML范围、根assets扫描、外部YAML保留字段三项保护需求，已吸收并补回归。
- 保存成功但索引重建失败原先无法区分；增加SavedButIndexException和健康状态，磁盘成功与派生状态失败分别报告并禁止旧索引写入。

## 证据与未测范围

JUnit原始XML/txt位于target/surefire-reports，简短汇总位于test-evidence/automated-summary.txt。桌面截图仅本机target，不提交个人屏幕。打包脚本提取依赖许可并保留运行时legal。

本机HttpServer是协议测试；Mock是离线测试；两者均不是供应商真实调用。未获得真实endpoint/model/Key配置时，T24/T44记未执行。另一台无JDKWindows、另一台电脑收图、发布包内完整工作流、图谱全部手势与性能、真断电/强杀与磁盘耗尽等边界见FEATURE_ACCEPTANCE，不写成通过。

## 重新验证

```powershell
mvn clean test
mvn '-Dlinknote.desktopSmoke=true' test
mvn javafx:run
.\scripts\package-windows.ps1
```

不要删除有效旧测试来消除失败；默认跳过桌面测试时必须在报告中说明。测试实现和交付源码一起保存。

## 最终发行证据

包由干净提交 `4e4bd803a9c4ddb6989f5ebcd0c88ad8e752e2fc` 构建，应用代码为 `1cc2bf1`；后续文档提交不修改应用代码。包路径 `outputs/windows-final/LinkNote/LinkNote.exe`，许可文件位于同级 dependency_licenses；本机启动验证详见 `test-evidence/windows-package.txt`。构建脚本新增许可逻辑曾有语法错误，已修复并实际重新构建成功，未将失败记为通过。
