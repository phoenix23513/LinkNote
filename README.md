# LinkNote

LinkNote 是一款 Windows 桌面 Markdown 笔记软件。笔记保存在本地文件夹里，写下 `[[笔记标题]]` 就能把两篇笔记连起来。编辑、预览、搜索和图谱都可以离线使用。

[下载 Windows x64 免安装版](https://github.com/phoenix23513/LinkNote/releases/latest/download/linknote-windows-x64.zip) · [图文使用指南](docs/guide.md) · [查看发行记录](https://github.com/phoenix23513/LinkNote/releases)

![编辑贝叶斯公式时，左侧列出笔记，中间显示 Markdown，右侧预览表格和公式](docs/images/sample.png)

## 第一次打开

1. 完整解压下载的 ZIP，打开 `LinkNote` 文件夹，双击 `LinkNote.exe`。发行包自带 Java 运行环境，请保留旁边的 `app`、`runtime` 和 `sample_vault`。
2. 选择 **帮助 → 打开示例**，在《贝叶斯公式》的预览中点击“条件概率”。展开下方的“引用此笔记”，就能找到刚才读过的《贝叶斯公式》。
3. 选择 **视图 → 笔记图谱** 查看所有连接。箭头从写有链接的笔记指向被引用的笔记，双击节点就能打开它。
4. 开始写自己的笔记时，选择 **文件 → 打开笔记库**，在程序目录外选一个可写的文件夹。用左侧的 **＋** 新建笔记，按 `Ctrl+S` 保存。

![七篇示例笔记之间的引用关系](docs/images/linked.png)

## 写作与分享

- **编辑和预览**　并排查看 Markdown 与排版结果，支持表格、数学公式、本地图片和代码块。粘贴代码时自动识别格式，按 `Ctrl+Shift+V` 可保留剪贴板原文。
- **查找和整理**　按标题或正文搜索。重命名前可以查看受影响的引用，在软件中删除的笔记可以从恢复区找回。
- **导出单篇笔记**　选择 **文件 → 导出单篇分享包**，将正文和配图放进同一个 ZIP。被双链引用的其他笔记需要单独分享。

## AI 辅助（可选）

打开 **AI → AI 设置**，填写兼容 Chat Completions 的完整接口地址、模型 ID 和 API Key，也可从本地 `.env` 文件导入。核对接收服务，点击 **测试连接**，成功后选择 **保存并使用**。凭据保存在当前用户的 Windows 凭据管理器中。

可以选中一段文字进行总结或整理，在公式中按 `Alt+/` 补全，或用《论文阅读练习》对照原文提取研究方法。提取论文时，先核对建议下方的引文，再勾选要追加的字段。

**发送范围**　总结和整理在没有选区时会发送整篇正文。公式补全可以携带附近文字。使用第三方服务前请检查内容和费用，分享笔记时不要附带密钥。

## 从源码运行

在 Windows x64 上安装 JDK 21 和 Maven 3.9，在包含 `pom.xml` 的项目根目录执行以下命令。首次构建需要联网下载依赖。

```powershell
mvn javafx:run
```

运行单元测试用 `mvn test`。生成自带运行环境的 Windows 发行包，使用 PowerShell 7 执行 `./scripts/package-windows.ps1`。

## 代码导览

[JavaFX 主窗口](src/main/java/linknote/LinkNoteApp.java) 管理编辑和预览。[存储模块](src/main/java/linknote/storage) 将笔记写入 Markdown 文件，[链接模块](src/main/java/linknote/links) 按已保存的内容更新反链和图谱。[AI 模块](src/main/java/linknote/ai) 负责请求和解析，用户确认后再把结果写入笔记。

[示例笔记](sample_vault/notes) · [测试代码](src/test/java/linknote) · [第三方依赖及许可说明](docs/dependency_notices.md)
