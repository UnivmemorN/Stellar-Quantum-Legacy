# GTSteam Modern 玩家包 R2（历史发行）

> **历史发行说明。** R2 是较早的 `.mrpack` 发行，附属构建为 `a916fe7`；它早于电路替换与青铜压力线的常驻默认。当前源码构建无需任何 JVM 参数即可使用这两条内容，只有酚醛树脂生产仍由 `-PphenolicTrial=true` 选择启用。R2 的旧参数说明只适用于该历史包，不随新构建重新发布。

把 `GTSteam-Modern-1.20.1-a916fe7-r2.mrpack` 拖到 HMCL 主页，或在 Prism Launcher 选择「添加实例 → 导入」。多人游戏请使用同一版包。运行版本为 Java 17、Minecraft 1.20.1、Forge 47.4.18、GTM 7.5.3。R2 复用附属构建 `a916fe7`，本次仅核对发行文件和依赖清单，未运行游戏、GameTest 或专服测试。[固定下载清单](../pack/modrinth.index.json)

## 辅助模组

| 用途 | R2 安装内容 | 安装位置 |
| --- | --- | --- |
| 连锁采集 | Ore Excavation 1.13.170。默认按住 R 采掘，可在控制设置中搜索 Excavate 改键。 | 客户端和服务端 |
| 渲染和光影 | Embeddium 0.3.31、Oculus 1.8.0。要使用着色器，可把自选光影包放入实例的 `shaderpacks`。 | 仅客户端 |
| 手持光源照明 | Sodium Dynamic Lights 1.0.10、Sodium Options API 1.0.10 | 仅客户端 |
| 内存和加载优化 | FerriteCore 6.0.1、ModernFix 5.27.15 | 客户端和服务端 |
| 配方、方块信息、中文搜索 | EMI 1.1.22、Jade 11.13.2、通用拼音搜索 4.6.3 | 客户端装三项，服务端装 Jade |

本机 GTSW 1.0.2 使用上述渲染及内存优化组合，连锁采集用 FTB Ultimine 2001.1.8。FTB 对包含其模组的整合包限定了 CurseForge 分发渠道，所以可直接转发的 R2 选用 Ore Excavation。整合包通过作者的 Modrinth 下载源取得第三方文件。[GTSW 官方发行](https://www.curseforge.com/minecraft/modpacks/stellarisworkshop/files/all) · [FTB 许可](https://feed-the-beast.com/raw/docs/mod-license) · [Ore Excavation 发行版本](https://modrinth.com/mod/ore-excavation/version/Rh4rH5QS)

## 电路替换与青铜压力线的当前默认

当前源码构建把电路替换和青铜压力线作为常驻内容加载：普通单人、普通专服和默认 `build` 都使用替换后的配方，无需 JVM 参数。旧参数 `-Dstellar_quantum_steam.circuitReplacement` 与 `-Dstellar_quantum_steam.bronzePressureTrial` 已不再读取，设为 `false` 也不会关闭。联机时由服主安装同一版附属，玩家登录时正常同步配方；替换通过精确的配方 ID 生效，登记一张热配方不会自动删除同产物的其他配方。酚醛树脂生产仍由 `-PphenolicTrial=true` 单独选择启用。[当前替换清单](../src/main/java/dev/stellarquantum/steam/CircuitReplacementTrial.java)

R2 历史包仍使用 `a916fe7`，需要按旧说明在实例 JVM 参数或 `user_jvm_args.txt` 添加 `-Dstellar_quantum_steam.circuitReplacement=true`（青铜压力另加 `-Dstellar_quantum_steam.bronzePressureTrial=true`）并重启；这是历史包的兼容说明，不适用于当前构建。

| EMI 中查看的产物 | 常驻替换后仍然可见的入口 |
| --- | --- |
| 基础／优质电子电路，LV／MV 成品 | 两条原生工作台配方被移除。热力电子处理器可制作两档成品。GTM 电路组装机仍可分别用熔锡、焊锡合金生产，合计四条。 |
| 覆膜印刷电路基板，LV 成品的原料 | 原生手工基础板配方被移除。热力化学反应釜和普通装配机 `gtceu:assembler/basic_circuit_board` 均可生产。 |
| 酚醛树脂印刷电路基板，MV 成品的原料 | 默认保留 GTM 银线工作台配方 `gtceu:shaped/good_circuit_board`，以及过硫酸盐和氯化铁两种化学蚀刻；酚醛模式会移除 GTM 的 `gtceu:assembler/phenolic_board` 并由本地酚醛链供板。 |
| 成品真空管 | 原生手工真空管被移除；青铜真空腔在 20,000 Pa 下制管，进入 LV 后由装配机批量制管。GTM 的普通装配机真空管路线保留。 |

SteamTech 1.9.0 替换的是 LV／MV 成品的手工入口；同一代 GregTech 自己注册了电路组装机路线。若设计目标改为热力独占成品，需要额外移除 `gtceu:circuit_assembler/electronic_circuit_lv`、`gtceu:circuit_assembler/electronic_circuit_mv` 及各自的 `_soldering_alloy` 变体。酚醛模式现已提供本地热制 MV 基板并移除 `gtceu:assembler/phenolic_board`；默认仍保留 GTM 基板路线，因此首枚 MV 电路不依赖该可选模式。以上对照以可核实的 SteamTech 和 GregTech 1.9.0 源码为限。[SteamTech 原配方](https://github.com/GTQT/GregTech-SteamTech/blob/ccbb394cfc155b8df24cff064cfa9c75ed7af9c1/src/main/java/meowmel/gtsteam/loader/recipes/chain/ULVCircuitChain.java#L45-L68) · [旧版电路组装机](https://github.com/GTQT/GregTech/blob/1d6dcad959021ec1530238620211f55aef471daf/src/main/java/gregtech/loaders/recipe/CircuitRecipes.java#L1023-L1056) · [GTM 基板配方](https://github.com/GregTechCEu/GregTech-Modern/blob/91a79b8a7a2b62ec6277423e6c0ded4af89a831e/src/main/java/com/gregtechceu/gtceu/data/recipe/misc/CircuitRecipes.java#L778-L820)

## 对照「蒸汽＋ULV 时代」设计图

图里的箭头包括制造原料、供能选择和阶段解锁。历史生存验收从有限的蒸汽库存连续做到首枚 MV 电路，证明所走路线的材料可得；当时特意保留了手工真空管，当前构建已改为青铜压力线制管。验收也使用了树脂离心和种子榨油入口。这些选择直接影响玩家会经历哪些节点。

| 图中的连接 | 按现有代码游玩时会发生什么 |
| --- | --- |
| 凝固缸 → 树脂处理 → 橡胶 | 凝固缸、乳胶和树脂处理、专用硫化工艺已移植。1.9 自己另有黏性树脂离心配方，每份产 3 份生橡胶粉和 100 mB 胶水。现代包可接青铜蒸汽合金炉加硫制橡胶。专用压机已接乳胶粉，但旧 GregTech 压机另有生橡胶粉、生丁苯橡胶粉和聚二甲基硅氧烷粉三组输入，当前附属的压机未注册这三组。 |
| 农业发酵 → 种子油 → 蜡封木板 → 覆膜基板 | 种子油浸木板、加黏性树脂制覆膜基板，以及热化学釜制覆膜印刷电路基板均已实现。旧 GregTech 和 GTM 都可以直接萃取种子油，例如每份小麦种子产 10 mB。已核对的发酵配方产发酵生物质，未找到发酵产生种子油的直接配方。普通装配机另可用普通木板、4 张铜箔和 100 mB 胶水直接做覆膜印刷电路基板。 |
| 杂酚油 → 热力锅炉 → 热电子加工台 | 杂酚油可以供流体热源产 HU。热力蒸汽锅炉消耗 HU 和水产蒸汽；热力电子处理器从热输入仓取 HU。旧版和移植版的处理器控制器都由 4 个 ULV 机械臂、2 个 ULV 传送带、2 件 ULV 电路和 1 个坚固钢机壳合成。它能独立接入达到温度与供热要求的热源。 |
| 压力系统 → 真空管／ULV 电路 | 可核实的旧 GTQT-Core 有蒸汽喷射真空泵和真空腔。现代附属现在常驻移植这条路线：青铜泵把腔压抽到 20,000 Pa，真空腔制管，进入 LV 后由装配机批量制管。原生手工真空管已移除，GTM 的普通装配机真空管路线保留。GTM 的 ULV 电路标签收录真空管和 NAND 芯片，真空管可直接填入 ULV 电路槽。 |
| LV 电路 → 热力蒸馏塔／裂化机 | 控制器分别消耗 4 件和 2 件 LV 电路，两者各需 2 个 ULV 泵。这条阶段门槛已移植；任何符合 LV 标签的成品电路都可使用。 |
| 木化／煤化 → 合成气、酒糟、乙酸、沥青 | 木煤气、煤气及焦油均有通往合成气的路线。1000 mB 合成气蒸馏出 600 mB 氢、300 mB 一氧化碳、100 mB 甲烷。酒糟与乙酸来自发酵生物质分馏；木醋酸另可产乙酸。木焦油和煤焦油都可脱沥青。 |
| 沥青 → 电极 | 若图中指石墨电极，旧 GTQT-Core 有从浸渍石墨棒、流体沥青、碳粉到高炉制电极的后段。现代附属已可产沥青。旧核心配方引用核心自己的流体沥青，后续还需统一材料身份，并移植浸渍石墨棒和电极配方。 |

[旧 GregTech 硫化输入表](https://github.com/GTQT/GregTech/blob/1d6dcad959021ec1530238620211f55aef471daf/src/main/java/gregtech/loaders/recipe/chemistry/RubberRecipes.java#L16-L33) · [1.9 树脂离心配方](https://github.com/GTQT/GregTech-SteamTech/blob/ccbb394cfc155b8df24cff064cfa9c75ed7af9c1/src/main/java/meowmel/gtsteam/loader/recipes/chain/RubberChain.java#L189-L193) · [1.9 种子油浸木与覆膜](https://github.com/GTQT/GregTech-SteamTech/blob/ccbb394cfc155b8df24cff064cfa9c75ed7af9c1/src/main/java/meowmel/gtsteam/loader/recipes/chain/ULVCircuitChain.java#L23-L68)

压力和电极的归属依据公开 GTQT-Core 提交 `7ab5b236`，该提交自报 1.8.9。SteamTech 独立路线和控制器配方依据自报 1.9.0 的 `ccbb394c`。设计图是否还打算用整合包脚本强制其他阶段顺序，不能单从这两份代码确定。[核心真空腔配方](https://github.com/GTQT/GTQT-Core/blob/7ab5b236c4839b84de5a65d4b56b5655732740d1/src/main/java/keqing/gtqtcore/loaders/recipes/circuits/PrimitiveCircuits.java#L75-L112) · [SteamTech 对核心的条件分支](https://github.com/GTQT/GregTech-SteamTech/blob/ccbb394cfc155b8df24cff064cfa9c75ed7af9c1/src/main/java/meowmel/gtsteam/loader/recipes/chain/ULVCircuitChain.java#L107-L130) · [热力控制器合成](../src/main/java/dev/stellarquantum/steam/ThermalCrafting.java) · [现代煤、木化工的物料表](thermal-system.md#热力蒸馏裂化与煤化工) · [旧核心石墨电极](https://github.com/GTQT/GTQT-Core/blob/7ab5b236c4839b84de5a65d4b56b5655732740d1/src/main/java/keqing/gtqtcore/loaders/recipes/handlers/Electrolyzer.java#L34-L60)

## 待补的淋雨测试

R2 沿用 GTM 的 `config/gtceu.yaml` 默认值 `machines.shouldWeatherOrTerrainExplosion: false`，本机 GTSW 1.0.2 设为 `true`。开启后，普通分级电机和电力能源仓在服务端加载时订阅天气检查，内部有 EU 即可触发，空闲状态也在检查范围。天气判定检查机器本格和东南西北四个邻格。旁边有一格淋雨时，只遮机器正上方仍有风险。普通雨和雷雨均有随机分支，结果可能是起火或爆炸。[GTM 天气及流体判定](https://github.com/GregTechCEu/GregTech-Modern/blob/91a79b8a7a2b62ec6277423e6c0ded4af89a831e/src/main/java/com/gregtechceu/gtceu/api/machine/feature/IExplosionMachine.java#L23-L60)

| 后续用例 | 验收重点 |
| --- | --- |
| 带电普通电机和电力能源仓 | 露天、下雨、雨爆开启时分别覆盖起火和爆炸。保持同一机器，对照零 EU、晴天、配置关闭，以及带电空闲。 |
| 露天和遮盖 | 比较完全露天、只盖正上方、一侧仍露天、中心与四邻全部遮盖。在相同的随机分支下观测结果。 |
| 耐雨设备与多方块部件 | 用明确耐雨的 GTM 电泵作对照；检查蒸汽控制器、HU 热仓与有 EU 的电力能源仓各自的行为。 |
| LV–IV 电动乳胶收集机 | 旧版有明确耐雨豁免。现代移植继承普通电机，缺少该覆写。未来以旧版耐雨为回归预期，并单独处理这项已识别的差异。 |

计划在隔离服务端加载机器前配置天气爆炸开关，以确定性方式触发随机分支，同时观察机器方块和爆炸事件。ULV 爆炸强度可为零，机器仍可能被移除。邻接流体、锅炉干烧、热仓过温和太阳能雨天停机各有独立触发条件，应与雨爆分别验收。[旧版乳胶收集机豁免](https://github.com/GTQT/GregTech-SteamTech/blob/ccbb394cfc155b8df24cff064cfa9c75ed7af9c1/src/main/java/meowmel/gtsteam/common/metatileentities/single/MetaTileEntityLatexCollector.java#L157-L160) · [现代乳胶收集机](../src/main/java/dev/stellarquantum/steam/LatexCollectorMachine.java)
