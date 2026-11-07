# GTSteam Modern

Stellar Quantum Legacy 的蒸汽科技附属模组。模组 ID 为 `stellar_quantum_steam`。

## 蒸汽离心机

蒸汽离心机沿用 GTSteam 1.9 的 5×5×5 结构，使用 GTM 离心配方。生存模式下可以用工作台合成控制器。创造模式下可以在 GTM 的机器栏找到它，也可以执行 `/give @s stellar_quantum_steam:steam_centrifuge`。[GTSteam 1.9 原图](https://github.com/GTQT/GregTech-SteamTech/blob/ccbb394cfc155b8df24cff064cfa9c75ed7af9c1/src/main/java/meowmel/gtsteam/common/metatileentities/multi/steam/MetaTileEntitySteamCentrifuge.java#L37-L64)

![蒸汽离心机实机，正面可见控制器、蒸汽仓和四个工艺仓口](docs/steam-centrifuge.png)

### 工作台合成

两张配方均产出 1 件。表中各行对应工作台从左到右的三格。[GTSteam 马达原配方](https://github.com/GTQT/GregTech-SteamTech/blob/ccbb394cfc155b8df24cff064cfa9c75ed7af9c1/src/main/java/meowmel/gtsteam/loader/recipes/ULVAge.java#L84-L89) · [GTSteam 控制器原配方](https://github.com/GTQT/GregTech-SteamTech/blob/ccbb394cfc155b8df24cff064cfa9c75ed7af9c1/src/main/java/meowmel/gtsteam/loader/recipes/MachineRecipes.java#L79-L84)

| 工作台 | ULV 电动马达 | 蒸汽离心机控制器 |
| --- | --- | --- |
| 上排 | 微型青铜流体管道 · 1x铅导线 · 锻铁杆 | 蒸汽机械方块 · ULV 电路 · 蒸汽机械方块 |
| 中排 | 1x铅导线 · 磁化铁杆 · 1x铅导线 | 青铜框架 · ULV 电动马达 · 青铜框架 |
| 下排 | 锻铁杆 · 1x铅导线 · 微型青铜流体管道 | 蒸汽机械方块 · ULV 电路 · 蒸汽机械方块 |

获得磁化铁杆后，原版配方书解锁马达配方。获得马达后，配方书解锁控制器配方。蒸汽机械方块就是结构使用的青铜砖机壳。两个电路槽都接受 `#gtceu:circuits/ulv`，初期可以使用 GTM 自带的真空管。

在 EMI 中悬停蒸汽离心机并按 `R`，可切换工作台合成与多方块结构预览。查看工作台配方时，点击中央的马达可追溯它的合成材料。

### 搭建与试机

在启用命令的世界，站在平地上，选择一块空地并执行以下命令。蓝图会从玩家东边两格、南边两格处开始放置，控制器朝北。

```mcfunction
/place template stellar_quantum_steam:steam_centrifuge ~2 ~ ~2
```

这份蓝图使用 1 个控制器、60 个青铜砖机壳、4 个青铜框架、4 个青铜管道机壳和 3 个青铜齿轮箱。正面装有 1 个蒸汽仓、1 对蒸汽物品输入输出总线和 1 对普通流体输入输出仓。手工搭建时，必须保留恰好 1 个蒸汽仓，其余四种仓口各允许 0 至 4 个，替换青铜砖机壳的位置。

向蒸汽仓供汽，将原料送入对应的物品或工艺流体输入端。机器的总功率预算为 32 EU/t，单批最多 4 并行。实际并行数还受配方功率、输入数量和输出空间限制。例如基础功率为 30 EU/t 的配方一次只能处理一份。

可以用 GTM 自带的丁烷分离配方试机。向蒸汽仓注入 378 mB 蒸汽，向工艺流体输入仓注入 1600 mB 丁烷。四份同时加工需要 7 个工作 tick，产出 1480 mB 液化石油气，剩余 320 mB 丁烷。[GTSteam 1.9 并行与工时计算](https://github.com/GTQT/GregTech/blob/86ab9c882a73124cabaa3b3ae57d180bc93e8574/src/main/java/gregtech/api/capability/impl/SteamMultiWorkable.java#L27-L32)

## 开发环境

安装 64 位 JDK 17，将 `JAVA_HOME` 指向 JDK 根目录。在仓库根目录使用自带的 Gradle Wrapper。Minecraft、Forge 和 GTM 的依赖版本固定在 `gradle.properties`。Gradle 首次运行会下载依赖并准备官方映射。

如果此工作区使用放在 `.tools/jdk-17` 的便携 JDK，可以在 PowerShell 中执行 `$env:JAVA_HOME = (Resolve-Path '.\.tools\jdk-17').Path`。在仓库根目录运行以下命令。

```powershell
.\gradlew.bat clean build
.\gradlew.bat runClient
```

在 Linux 或 macOS 上使用 `./gradlew`。构建后的模组位于 `build/libs/`，普通 Forge 实例需要对应版本的 GTCEu Modern 完整发行 JAR。开发实例会自动加载以下辅助模组，普通实例可按需安装。

| 模组 | 游戏内用法 |
| --- | --- |
| EMI 1.1.24 | 打开物品栏，悬停物品按 `R` 查看配方、按 `U` 查看用途。 |
| [Jade 11.13.2](https://modrinth.com/mod/jade/version/LecuGude) | 将准星对准方块或机器即可查看目标信息。 |
| [通用拼音搜索 4.6.3](https://modrinth.com/mod/justenoughcharacters/version/nD9L5E2v) | 游戏语言设为简体中文，在 EMI 搜索框输入全拼 `zhengqilixinji` 或首字母 `zqlxj` 查找蒸汽离心机。仅在客户端安装。 |

## 回归测试

`build` 和 `check` 会自动启动无客户端 Forge GameTest。也可以单独执行 `.\gradlew.bat runGameTestServer`。测试使用随模组发布的结构蓝图，并检查合成、加工及普通和高级物品提示中的重复描述。若服务端加载失败、未输出本轮必需测试通过的汇总，Gradle 会判为失败。

GTM 7.5.3 用多方块控制器的注册 ID 创建 EMI 结构页。无客户端测试会将本模组启用结构预览的控制器与服务器已加载的配方比对。两者共用 ID 时，构建失败并列出冲突。例如离心机的结构页使用 `stellar_quantum_steam:steam_centrifuge`，工作台配方使用 `stellar_quantum_steam:crafting/steam_centrifuge`。

修改 EMI 插件或升级依赖后，可在有图形环境的机器上执行 `.\gradlew.bat checkEmiClient`。它使用独立测试世界，等待真实 EMI 客户端完成索引，检查本模组命名空间中的重复页面 ID，并验证离心机的工作台和结构预览页。测试完成后自动退出。
