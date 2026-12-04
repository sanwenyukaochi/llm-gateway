# M0 工程基线记录

验证日期：2026-12-04。

状态：本机验证通过；GitHub Actions 已配置，远程执行待验证。M0 的远程 CI 条件尚未闭合，不将配置文件存在视为 CI 成功。

本记录只证明当前工程骨架能够构建、执行现有测试、打包和启动，不代表聊天、流式、工具调用或真实供应商接入已经实现。

## 环境与构建配置

| 项目 | 本轮使用的版本或配置 |
| --- | --- |
| 系统 | macOS 26.5，aarch64 |
| 构建 JDK | Oracle JDK 26.0.2；Gradle Launcher 与 Daemon 均为该版本 |
| Gradle Wrapper | 9.9.3 |
| Java toolchain | 26 |
| Kotlin Gradle 插件 | 2.5.0 |
| Spring Boot | 4.2.0 |
| Spotless | 8.12.0 |
| Web 与测试 | Spring MVC、JUnit Platform；现有 Java 启动测试 1 个 |
| 默认监听 | `127.0.0.1:8080`；本轮启动验证覆盖为本机随机端口 |

版本来自当前构建配置和实际命令输出。本轮沿用已有依赖版本，未为基线验证替换框架或新增业务依赖。

## 实际检查与结果

| 检查 | 实际执行或观察 | 结果 |
| --- | --- | --- |
| Wrapper 权限 | 检查发现 `gradlew` 为 100644，执行 `chmod +x gradlew` | 修复为可执行文件；提交时需保留 100755 模式 |
| Gradle 与 JDK | `./gradlew --version` | 退出码 0；版本见上表 |
| 首次格式、测试、打包 | `./gradlew --no-daemon --console=plain --continue spotlessCheck test bootJar` | 退出码 0；BUILD SUCCESSFUL |
| 清理后重建 | `./gradlew --no-daemon --console=plain clean spotlessCheck test bootJar` | 退出码 0；22 个任务实际执行，Kotlin 与 Java 测试重新编译 |
| 测试发现 | 读取 JUnit XML 报告 | `LlmGatewayApplicationTests.contextLoads()` 实际执行；tests=1，failures=0，errors=0，skipped=0 |
| JAR 启动 | 对清理后生成的 JAR，设置 `--server.address=127.0.0.1 --server.port=0` 启动 | 本机随机端口成功监听 |
| 健康检查 | 通过实际 HTTP 请求访问 `/actuator/health` | HTTP 200，`status=UP`；检查后已停止本轮启动的进程 |
| CI 文件 | Ruby YAML 解析和 Spotless 检查 | 本地检查通过；不能替代 GitHub Actions 运行 |

命令中的 `checkKotlinGradlePluginConfigurationErrors SKIPPED` 是构建插件条件任务，不是业务测试被跳过；测试执行状态以 JUnit XML 为准。`compileJava NO-SOURCE` 和 `compileTestKotlin NO-SOURCE` 分别对应当前没有 Java 主代码和 Kotlin 测试。

本地证据由构建生成，不提交到 Git，执行 clean 后会重新生成：

- `build/reports/tests/test/index.html`：测试报告。
- `build/test-results/test/TEST-com.gateway.llm.LlmGatewayApplicationTests.xml`：测试数量与结果。
- `build/libs/llm-gateway-0.0.1-SNAPSHOT.jar`：本轮验证的可执行 JAR。
- `build/reports/baseline/startup.log`：本轮启动日志。
- `build/reports/baseline/startup-result.json`：本轮健康检查结果。

## 遇到的问题与处理

1. 原 `gradlew` 缺少执行权限，导致文档中的直接调用方式不可用；只修复文件权限，未更改 Wrapper 内容或版本。
2. 最初在受限执行环境使用项目内隔离的 Gradle 用户目录时，下载发行包出现 `UnknownHostException: services.gradle.org`。随后在获准的正常执行环境使用本机 Gradle 缓存完成验证；该失败不记录为测试失败，也不据此降级依赖版本。

本机 clean 构建清理了工程产物，但使用了已有依赖缓存，不能据此声称空缓存、全新操作系统环境已验证；该条件由后续远程 CI 补证。

## 复现方式

安装 JDK 26，并让当前 shell 的 Java 与 Gradle 使用该 JDK，然后在项目根目录执行：

```sh
./gradlew --version
./gradlew --no-daemon --console=plain spotlessCheck test bootJar
```

需要复核从空工程产物开始的构建时，在检查任务前增加 `clean`。日常开发只运行相关测试与必要回归，不要求每次 clean。

手动启动验证可在一个终端执行：

```sh
java -jar build/libs/llm-gateway-0.0.1-SNAPSHOT.jar --server.address=127.0.0.1 --server.port=18080
```

另一个终端执行 `curl --fail http://127.0.0.1:18080/actuator/health`，应返回包含 `"status":"UP"` 的 JSON；验证后在启动终端按 Ctrl+C 停止应用。此时仅验证工程骨架，不需要模型密钥。

## CI 与剩余验证

[CI 工作流](../.github/workflows/ci.yaml)对 push、pull_request 和手动触发运行检查，使用 Ubuntu runner、Temurin JDK 26、仓库自带 Gradle Wrapper，并保存测试与检查报告。命令与本地入口一致，不需要真实模型密钥，不执行发布。

当前只在本地创建工作流，未提交、推送或触发远程执行。Temurin/Ubuntu 与本机 Oracle/macOS 的组合尚未验证。后续在已有授权范围内提交和运行后，需要在本记录追加运行链接、commit、测试数量及结果，才能关闭 M0 的远程条件。

工作流用法参考：[checkout](https://github.com/actions/checkout)、[setup-java](https://github.com/actions/setup-java)、[setup-gradle](https://github.com/gradle/actions/blob/main/setup-gradle/README.md)、[upload-artifact](https://github.com/actions/upload-artifact)，查阅日期为 2026-12-04。

下一步是[首条聊天链路](../specs/001-chat-completions/spec.md)的技术方案与测试实现。M0 的启动测试不会被当成任何业务验收用例的完成证据。
