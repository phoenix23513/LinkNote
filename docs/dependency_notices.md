# Windows 发行包依赖清单

Windows 发行包使用 JDK 21.0.10 与 Maven 解析的运行时依赖。完整解压并保留 runtime/legal 和 dependency_licenses。下表依据本地 POM、JAR 和运行时中的声明整理。

| 组件 | 版本 | 许可与定位 |
|---|---|---|
| JNA | 5.17.0 | Apache 2.0，供 Windows 凭据管理器调用 |
| OpenJDK | 21.0.10 | 见 LinkNote/runtime/legal 下各模块的 LICENSE、ASSEMBLY_EXCEPTION 和其他说明 |
| OpenJFX | 21.0.10 | GPL v2 with Classpath Exception。含 base、graphics、controls、media、web |
| Flexmark Java 及其扩展 | 0.64.8 | BSD 2-Clause，参见 flexmark-java 父 POM |
| Jackson | core、databind 2.21.9，annotations 2.21 | Apache 2.0，随包附 LICENSE 和 NOTICE |
| SnakeYAML Engine | 2.10 | Apache 2.0 |
| JetBrains annotations | 24.0.1 | Apache 2.0 |
| KaTeX | 0.18.11 | MIT，见随包 LICENSE |

构建脚本提取运行库 JAR 内的 LICENSE、NOTICE 和 COPYING。
