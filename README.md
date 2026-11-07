# GTSteam Modern

Stellar Quantum Legacy 的蒸汽科技附属模组。模组 ID 为 `stellar_quantum_steam`。

## 开发环境

安装 64 位 JDK 17，将 `JAVA_HOME` 指向 JDK 根目录。在仓库根目录使用自带的 Gradle Wrapper。Minecraft、Forge 和 GTM 的依赖版本固定在 `gradle.properties`。Gradle 首次运行会下载依赖并准备官方映射。

如果此工作区使用放在 `.tools/jdk-17` 的便携 JDK，可以在 PowerShell 中执行 `$env:JAVA_HOME = (Resolve-Path '.\.tools\jdk-17').Path`。然后运行：

```powershell
.\gradlew.bat clean build
.\gradlew.bat runGameTestServer
```

在 Linux 或 macOS 上使用 `./gradlew`。构建后的模组位于 `build/libs/`。安装到普通 Forge 实例时，另行安装对应版本的 GTCEu Modern 完整发行 JAR。

## 无客户端测试

`runGameTestServer` 启动 Forge 测试服务器并在用例执行后退出。`loadsGregTech` 检查本模组与 GTM 的加载状态和 GTM 版本，再将 GTM 注册的青铜管道机壳放入测试世界并读回。通过时控制台会报告一个必需用例成功。测试类和 NBT 场景保存在 `src/gameTest/`，只加载到 GameTest 实例中。
