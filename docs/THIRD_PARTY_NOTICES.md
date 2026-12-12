# 第三方组件与发行材料

实际版本以 pom.xml 和 Maven 解析结果为准：JavaFX 21.0.10、flexmark 0.64.8（含 tables/wikilink）、SnakeYAML Engine 2.10、Jackson databind/core 2.20.1 与对应 annotations、KaTeX 0.18.11，及各自传递依赖。JUnit 是测试依赖，不随运行包分发。

发行脚本从每个实际运行 JAR 中提取 LICENSE / NOTICE / COPYING 到 dependency_licenses；组件自身的 JAR 与内置许可文本保持完整。Java 运行时的 legal 目录由 jpackage 保留，分发时不可删除。

本文件是组件清单和许可材料位置说明，不取代各组件的原文许可。团队对自己的源码应另行确定授权方式；本轮不虚构项目已有开源许可证。
