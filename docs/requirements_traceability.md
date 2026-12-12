# 正式版需求与验收入口

最新用户授权范围为review/v1-2-dev-baseline中的V1.2计划：N01–N08、N12、N13、P01、A01–A03、A09、Q01。main保持877b236，review保持3fe89c2；develop/final-version包含本轮独立实现与吸收的边界修复。

开发前实现状态和版本关系见[FEATURE_AUDIT](../FEATURE_AUDIT.md)。最终逐项实现、操作步骤、测试证据和T01–T45状态见[FEATURE_ACCEPTANCE](FEATURE_ACCEPTANCE.md)，真实执行命令见[TEST_REPORT](TEST_REPORT.md)。已实现不自动等于全部环境验收通过，真实API与跨机仍待验证。

功能模块提交可由git log查看：存储/Paper、异步AI、图谱、边界恢复、图片分享、Java与AI公式、主窗口与发行、文档。没有合并到main，没有改写review，不创建PR。
