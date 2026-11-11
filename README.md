# GTSteam Modern

Stellar Quantum Legacy 的蒸汽科技附属模组。模组 ID 为 `stellar_quantum_steam`。

用 Java 17，在 HMCL 或 Prism Launcher 导入玩家包，即可游玩青铜压力、热力酚醛和首枚 MV 电路路线。[下载玩家包 R14](pack/GTSteam-Modern-1.20.1-furnace-limits-r14.mrpack) · [安装与校验](docs/player-pack.md)

首张空白酚醛板需要热力蒸馏塔提供粗煤焦油，再由热力化学反应釜固化。取得 MV 后继续用热釜制板。装配机负责压合浸渍基板。热力蒸汽锅炉仍可自由选用。[酚醛板用料与温度](#空白酚醛板的热力制法)

R9 中，隔热铜管的接头和管身都有橡胶外层。煤、熔岩和太阳能热源按材料与普通／致密外壳区分。热仓单放时可辨电压档位，多方块成形后仓口沿用机器外壳。[机器外观与升级方式](docs/player-pack.md)

第一台真空腔可以直接贴住蒸汽喷射真空泵的抽气口。两台泵分别供足蒸汽时可缩短抽气时间，每节管道则会增加待抽容积。R8 的三个方块在物品提示中说明了接法。[青铜真空泵的接法与实测](docs/player-pack.md#青铜真空泵怎么接)

R7 中，把准星对准热源或热仓，Jade 就会显示温度、HU 库存，以及上个完整 20 刻实际增加和减少的 HU。看铜管可查每格损耗，看满热输入仓可查预热接仓提示。[用 Jade 检查热路](docs/thermal-system.md#用-jade-检查热路) · [九档电加热器规格和配方](docs/thermal-system.md#电加热器)

真空管组件使用全局配方。手工用锡箔、玻璃管和铅线每批做 1 个，热电子加工台每批做 4 个，装配机用铜线或退火铜线分别做 2 或 4 个。专服加载同一套配方并同步给所有客户端。铜导热管随同一份模组 JAR 安装。[热电子配方](src/main/java/dev/stellarquantum/steam/ElectronicHeatRecipes.java) · [铜导热管的接法和流量](docs/thermal-system.md#铜导热管网)

## 机器行为验收

R11 已用普通铅熔岩燃烧室和铜导热管，从零电路制出 48 枚 LV 电路、首张热釜酚醛板和首枚 MV 电路。把首枚 MV 电路、木粉和胶水放入供电充足的 LV 装配机，120 tick 后原料仍在，未产出酚醛板。[R11 验收实录](docs/player-pack.md#r11-改动与校验)

R10 的零电路工坊使用有限原料，实作真空管、LV 电路、热力蒸馏塔、首张空白酚醛板和首枚 MV 电路。同一台 LV 装配机在取得首枚 MV 后，用它作催化剂，消耗 1 木粉和 50 mB 胶水制出第二张板。专服在 873 K 干馏到 20/900 tick 和固化到 15/180 tick 时分别存档。重启后两批都按原进度完工，产物没有重复。[玩家包与校验码](docs/player-pack.md)

R4 的默认 Forge GameTest 通过 449/449 项，其中 14 项覆盖铜导热管。实机用两个沉淀锭磨出六份生橡胶粉并制出首根绝缘线。专服重启前后累计经单管发送 1,000 HU，接收 999 HU。独立客户端直连专服，从各自的配方表核实同一研磨工艺每锭产出三粉。EMI 扫描了 54,154 条配方。[玩家包与校验码](docs/player-pack.md)

### 已确认的验收标准

下表列出审核稿第 2 页确定的 A–G 行为和对应回归场景。旧版本的实测数据保存在表后，可用于比较升级前后行为。

| 项目 | 玩家应当观察到的结果 | 复验场景 |
| --- | --- | --- |
| A　热仓过温（1.9） | 额定 673 K 的 LV 热仓实际接收 873 K 时，先预警 40 tick，再按温差对应的强度 1 爆炸。地形设置控制周围方块的破坏。 | 分别模拟接收、实际接收；模拟时无预警或爆炸。两种地形设置分别检查热仓与周围方块。 |
| B　热力锅炉干烧（1.9） | 周期启动缺水时等待。已开工后缺工艺水，主控与已登记的各多方块部件分别预警、引爆。读档后的首次运行缺水同样触发。 | 分别在启动前、运行中及读档后断水，检查预警与爆点。继续核对每周期开工另扣 1 mB 水、满口排汽以及水和 HU 的存档结转。 |
| C　ULV 电力研磨机（1.9） | 配方最多输出一项物品，同一项按配方数量发放。蒸汽筛选机、洗矿机继续按原配方结算副产物。 | 再用单股石墨烯电缆核对首项产物及数量，确认第二项未产出；另跑蒸汽筛洗副产物对照。 |
| D　蒸汽太阳能锅炉、蒸汽水泵（1.9） | 太阳能锅炉按周期开工时的晴昼条件和节流设定运行，途中天气改变不打断本周期，出口满仍耗水排汽。水泵每 20 tick 按整批额定量扣汽，即使出口只能接收部分水或已满；蒸汽不足一批时不扣。 | 在锅炉周期内和周期间切换天气、节流并堵口；水泵分别留出整批、部分和零容量，逐次核对蒸汽扣量与实际入仓的水。 |
| E　可扩展仓库（现版） | 拆掉升级卡，容量降到 400 万时，已存的 1100 万件全部保留。普通存入要等到库存低于容量才可继续。 | 检查降级前后总数、超额时的存入，以及取出至低于容量后的再次存入。 |
| F　蒸汽加工开工后堵口或断汽 | 已扣料批次在出口疏通后自动交清全部应得产物。共用物品总线或流体仓被另一台机器抢先占满时，未交付部分继续等待。补汽后自动续作，无需手动启动或重新投料。 | 用两台机器争用同一出口，分别覆盖物品和流体。反复腾空再堵住，最后留足容量，核对两批各自的原料与总产出；检验同批概率产物只结算一次。另在待交付时保存、重启后核对余量，单独断汽再恢复验证自动完工。 |
| G　粉末反向萃取（1.9） | 移除乳胶粉、树脂粉各自反萃为 144 mB 对应流体的两条配方；保留正向萃取、凝固和硫化。 | 从加载后的萃取表检查两条配方均已移除，再从树脂实际加工至橡胶，核对正向链。 |

F 适用于本表讨论的蒸汽加工多方块。热力锅炉满口继续排汽，单方块电力发电机继续销毁副产物；蒸汽提取机仍须在扣料前拒绝需要流体出口的配方。

2026-11-09 的历史构建通过 427/427 项 Forge GameTest、215,239 条离线计量断言和 6 组启动日志自检。隐藏 EMI 客户端扫描了 54,145 个页面。独立客户端与专服逐项比对 32 条工作台配方，专服重启验证了蒸汽离心机堵口补发、锅炉与钻机的物料结算。首根绝缘线在青铜蒸汽设备上实测耗汽 22,140 mB，得到 1 根绝缘线和 200 mB 胶水。[本轮实机复核](docs/thermal-system.md#本轮实机复核) · [工作台用料与来源](docs/thermal-system.md#生存配方的来源)

### `fbf2938` 实测基线

`fbf2938` 的蒸汽离心机在启动前缺汽或堵口时保留原料。另用一批 1280 mB 丁烷在 1/7 工作进度强制将出口填满水，机器耗尽 378 mB 蒸汽，疏通后 40 tick 内未补发应得的 1480 mB LPG。仅中途断汽的对照在 2/7 断供 12 tick，进度退到 1，补汽后自动产出完整的 1480 mB。该结果限于此设备、配方和干预时点。

ULV 电力研磨机有 4 个物品输出槽，旧机限 1 项。用 1 个单股石墨烯电缆实机加工 11 tick，产出 1 橡胶粉和 2 小堆石墨烯粉。运行时萃取表还保留两条 1.9 显式移除的配方，每份乳胶粉或树脂粉可在 98 tick、30 EU/t 下回收 144 mB 对应流体。正向橡胶链和蒸汽筛洗副产物规则应分别验收。热源遗漏、热仓过温和锅炉干烧的对照见[热力系统](docs/thermal-system.md#注册与生存范围)。

大型流体储罐的控制器每 20 tick 会向可用出口转存。混跑时曾观察到物品 NBT 回读后控制器为 0 mB；该次未记录出口。隔离复验中，堵住出口时控制器准确存取 5000 mB，开放出口后则是控制器 0、出口 5000 mB，两组总量均守恒。以上新增行为观察来自独立验收探针，未纳入原提交的 355 项 GameTest。

## 蒸汽加工设备

本模组提供十三种消耗蒸汽的加工多方块。控制器使用 GTSteam 1.9 的工作台配方，加工时读取 GTM 对应的配方类型；蒸汽熔岩炉使用保留旧版实际参数的独立配方表。以下蓝图 ID 也可用于 `/place template stellar_quantum_steam:<蓝图 ID> ~2 ~ ~2`。请预留足够的空地，使用 EMI 的多方块结构页查看搭建方式。

电路 1 普通水洗每份粉碎铁矿必出 1 份净化粉碎铁矿和 1 份石粉，另有 1/3 概率产出 1 份镍粉。电路 2 快速水洗只产出净化矿。蒸汽机器额定 LV（32 EU/t），不超频。GTM 的概率档等于配方档加实际超频档数，蒸汽仓容量、补汽量和并行数均不给单份概率加成。默认 OR 逻辑保留全部原配方产物，按批次发放概率乘以并行数的整数部分，余数由 GTM 的概率缓存处理。例如 8 并行加工 25% 产物时必出 2 份。[GTM 7.5.3 概率档](https://github.com/GregTechCEu/GregTech-Modern/blob/91a79b8a7a2b62ec6277423e6c0ded4af89a831e/src/main/java/com/gregtechceu/gtceu/api/recipe/RecipeRunner.java#L77-L117) · [默认 OR 算法](https://github.com/GregTechCEu/GregTech-Modern/blob/91a79b8a7a2b62ec6277423e6c0ded4af89a831e/src/main/java/com/gregtechceu/gtceu/api/recipe/chance/logic/ChanceLogic.java#L39-L68)

| 机器 | 蓝图 ID | 最大并行 | 试机方式 |
| --- | --- | ---: | --- |
| 蒸汽离心机 | `steam_centrifuge` | 4 | 工艺输入仓加入丁烷，液化石油气从工艺输出仓产出。 |
| 蒸汽线材轧机 | `steam_wire_mill` | 4 | 物品总线放入铅锭并将电路设为 1，每个铅锭产出两根单股铅导线，可用于 ULV 马达。 |
| 大型蒸汽压缩机 | `steam_compressor` | 8 | 每 8 个马铃薯压成 1 个植物球。投入 72 个，可连续观察 8 份和 1 份两批。 |
| 蒸汽洗矿厂 | `steam_ore_washer` | 8 | 物品总线放入粉碎的铁矿石并将电路设为 2，给工艺输入仓供水。每份消耗 100 mB 水。结构水池和蒸汽仓各有独立用途。 |
| 蒸汽搅拌机 | `steam_mixer` | 4 | 物品总线放入 2 石粉、2 粘土粉、1 骨粉，产出 5 骨陶瓷粘土粉。 |
| 蒸汽筛选机 | `steam_sifter` | 8 | 物品总线放入沙砾，经 GTM 筛选配方筛出燧石；模板带两只蒸汽物品输出总线，结构没有工艺流体仓。 |
| 蒸汽车床 | `steam_lathe` | 4 | 投入锻铁锭车杆。当前 `harderRods=true` 时，每锭产 1 根锻铁杆和 2 小堆锻铁粉。关闭该选项后每锭产 2 根杆。16 EU/t 的配方最多 2 并行。 |
| 蒸汽卷板机 | `steam_bender` | 4 | 编程电路设为 1，投入锻铁锭，每锭产 1 块锻铁板。24 EU/t 的配方一次处理 1 锭。 |
| 蒸汽锻造锤 | `steam_hammer` | 8 | 3 块圆石分成 2+1 两批，产出的 3 块沙砾可直接交给筛选机。低功率的粗铁块拆分配方可跑满 8 并行。 |
| 大型蒸汽提取机 | `steam_extractor` | 4 | 用焦炉砖物品回收配方试机。橡胶链现改为萃取乳胶；这台机器没有工艺流体出口，会拒绝乳胶配方，即使开启流体销毁也不吞料。 |
| 青铜蒸汽合金炉 | `steam_alloy_furnace` | 8 | 可批量烧制陶瓷瓦；蒸汽仓仅可放在火箱层，物品仓替换青铜砖机壳。 |
| 蒸汽酿造室 | `steam_brewing` | 4 | 使用 GTM 酿造配方，例如马铃薯和水制生物质；蒸汽与工艺流体分别供给。 |
| 蒸汽熔岩炉 | `steam_lava_furnace` | 1 | 石粉、圆石或石头制熔岩，需工艺流体出口；也是热力熔岩炉的合成前置。 |

机壳能装普通物品输入总线时，可用一只 ULV 物品输入总线作电路选择器。右键该总线打开界面，点编程电路图标，再点数字 2。默认 `ghostCircuit=true` 时无需制作实体编程电路。原料可放进蒸汽物品输入总线，比如蒸汽搅拌机的红合金配方在 GTM 7.5.3 中用 1 铜粉加 4 红石粉，电路 2 产出 1 红合金粉。普通 ULV 输入总线只有 1 个物品槽，不同固体需分装到不同输入槽或总线。输出总线收产物，蒸汽仓供汽，工艺流体仓只放配方液体。

前十种控制器的工作台配方都在四角放蒸汽机械方块，上下放 ULV 电路。中心部件可在 EMI 的工作台页查看。车床和卷板机的中心都是 ULV 电动活塞，车床两侧放青铜框架，卷板机两侧放钢框架。两台机身都用青铜框架。锻造锤和提取机的中心分别是 GTM 青铜蒸汽锻造锤和青铜蒸汽提取机，两侧放青铜框架。线材轧机中心放 ULV 电动马达，两侧放钢框架，机身用青铜框架。离心机、压缩机、洗矿厂、搅拌机和筛选机两侧用青铜框架，中心依次放 ULV 电动马达、GTM 青铜蒸汽压缩机、ULV 电动泵、ULV 传送带和 ULV 机械臂。[1.9 控制器配方](https://github.com/GTQT/GregTech-SteamTech/blob/ccbb394cfc155b8df24cff064cfa9c75ed7af9c1/src/main/java/meowmel/gtsteam/loader/recipes/MachineRecipes.java#L50-L140)

同一物品总线可以混放不同原料。蒸汽机器一次运行一条配方，能用于这一配方的原料合计并行，其他配方的原料留待后续批次。GTSteam 1.9 的锻锤、提取机和筛选机声明 `APPEND_ITEMS`，但版本为 1.9.0 的公开核心在蒸汽逻辑中返回 `CROSS_RECIPE`。普通蒸汽控制器沿单配方路径加工，该路径把 `CROSS_RECIPE` 分派到当前配方的并行计算。这里以作者源码为依据，GTSteam 构建引用的本地依赖文件没有记录哈希。[GTSteam 的依赖](https://github.com/GTQT/GregTech-SteamTech/blob/ccbb394cfc155b8df24cff064cfa9c75ed7af9c1/gradle/scripts/dependencies.gradle#L68) · [同期 1.9.0 蒸汽逻辑](https://github.com/GTQT/GregTech/blob/0ebe16af83a59d95c013c70dc3299b6f69b891b8/src/main/java/gregtech/api/capability/impl/SteamMultiWorkable.java#L17-L32) · [核心的配方分派](https://github.com/GTQT/GregTech/blob/0ebe16af83a59d95c013c70dc3299b6f69b891b8/src/main/java/gregtech/api/recipes/logic/IParallelableRecipeLogic.java#L113-L122)

筛选机沿用 1.9 的 5×5×5 结构，用青铜砖机壳、青铜框架和青铜管道机壳搭建。青铜砖机壳位置可安装恰好 1 个蒸汽仓，蒸汽物品输入总线和输出总线各允许 0 至 4 个。蓝图和 EMI 预览各装 2 个输出总线，每个 4 槽，共 8 槽。GTM 7.5.3 正式安装默认关闭 `generateLowQualityGems`，红宝石筛选有 4 种候选产物。启用低品质宝石后有 6 种，ForgeGradle 开发环境会强制启用该项。[GTM 7.5.3 CommonProxy](https://github.com/GregTechCEu/GregTech-Modern/blob/91a79b8a7a2b62ec6277423e6c0ded4af89a831e/src/main/java/com/gregtechceu/gtceu/common/CommonProxy.java#L103-L108) · [1.9 筛选机结构](https://github.com/GTQT/GregTech-SteamTech/blob/ccbb394cfc155b8df24cff064cfa9c75ed7af9c1/src/main/java/meowmel/gtsteam/common/metatileentities/multi/steam/MetaTileEntitySteamSifter.java#L39-L57)

ULV 电动泵在工作台用锻铁螺丝、锻铁转子、两块羊毛、普通铜流体管、微型青铜流体管和 ULV 电动马达制作，需要螺丝刀和扳手。此物品也可作为 ULV 泵覆盖板安装在可处理流体的 GTM 方块表面，在供液充足、接收端有空间时每 20 tick 最多传输 640 mB，平均 32 mB/t。模组通过 GTM 的材料注册事件启用锻铁转子。[1.9 电动泵配方](https://github.com/GTQT/GregTech-SteamTech/blob/ccbb394cfc155b8df24cff064cfa9c75ed7af9c1/src/main/java/meowmel/gtsteam/loader/recipes/ULVAge.java#L116-L124)

ULV 传送带的工作台配方上下两排各放 3 块任意颜色的羊毛，中排依次放 ULV 电动马达、微型青铜流体管和 ULV 电动马达。传送带也可装在 GTM 的物品接口侧面，最高每秒搬运 8 件。[1.9 传送带配方](https://github.com/GTQT/GregTech-SteamTech/blob/ccbb394cfc155b8df24cff064cfa9c75ed7af9c1/src/main/java/meowmel/gtsteam/loader/recipes/ULVAge.java#L91-L96) · [1.9 覆盖板](https://github.com/GTQT/GregTech-SteamTech/blob/ccbb394cfc155b8df24cff064cfa9c75ed7af9c1/src/main/java/meowmel/gtsteam/common/covers/GTSCoverBehavior.java#L18-L24)

ULV 电动活塞的旧版工作台配方上排放 3 块锻铁板，中排依次放微型青铜流体管、锻铁杆和锻铁杆，下排依次放微型青铜流体管、ULV 电动马达和锻铁小齿轮。小齿轮的配方由 GTM 7.5.3 生成，用 2 根锻铁杆和 1 块锻铁板制作，需要锤子和剪线钳。[1.9 电动活塞配方](https://github.com/GTQT/GregTech-SteamTech/blob/ccbb394cfc155b8df24cff064cfa9c75ed7af9c1/src/main/java/meowmel/gtsteam/loader/recipes/ULVAge.java#L99-L105) · [GTM 7.5.3 小齿轮配方](https://github.com/GregTechCEu/GregTech-Modern/blob/91a79b8a7a2b62ec6277423e6c0ded4af89a831e/src/main/java/com/gregtechceu/gtceu/data/recipe/generated/PartsRecipeHandler.java#L242-L247)

ULV 机械臂的上排放 3 根微型青铜流体管，中排依次放 ULV 电动马达、锻铁杆和 ULV 电动马达，下排依次放 ULV 电动活塞、ULV 电路和锻铁杆。机械臂也可作为覆盖板装在 GTM 方块表面，安装后可在界面中切换任意传输、精确补给和保持补给三种模式，额定 8 件/秒：任意传输在稳定供料时每个 20 tick 窗口最多 8 件；精确补给按过滤卡（或界面）设定的数量整批搬运，单次可用额度不足时会累积额度，直到能够整批搬运，适合定量投料；保持补给把目标容器补到设定数量，同样受每秒额度限制，适合维持目标库存。电路槽接受 `#gtceu:circuits/ulv`。[1.9 机械臂配方](https://github.com/GTQT/GregTech-SteamTech/blob/ccbb394cfc155b8df24cff064cfa9c75ed7af9c1/src/main/java/meowmel/gtsteam/loader/recipes/ULVAge.java#L108-L114) · [1.9 覆盖板](https://github.com/GTQT/GregTech-SteamTech/blob/ccbb394cfc155b8df24cff064cfa9c75ed7af9c1/src/main/java/meowmel/gtsteam/common/covers/GTSCoverBehavior.java#L23-L24) · [GTM 7.5.3 机械臂](https://github.com/GregTechCEu/GregTech-Modern/blob/91a79b8a7a2b62ec6277423e6c0ded4af89a831e/src/main/java/com/gregtechceu/gtceu/common/cover/RobotArmCover.java)

## 蒸汽搅拌机与镀锌瓷瓦砖

搅拌机的结构长宽各 5 格、高 3 格。使用 `/place template stellar_quantum_steam:steam_mixer ~2 ~ ~2` 可放置带仓口的完整蓝图。生存制作按下表顺序进行，搅拌、烧制和镀锌三条机器配方的基础参数均为 100 tick、8 EU/t。[GTSteam 1.9 陶瓷配方](https://github.com/GTQT/GregTech-SteamTech/blob/ccbb394cfc155b8df24cff064cfa9c75ed7af9c1/src/main/java/meowmel/gtsteam/loader/recipes/chain/CeramicChain.java#L20-L56)

| 设备 | 每次投入 | 每次产出 |
| --- | --- | --- |
| 蒸汽搅拌机 | 2 石粉、2 粘土粉、1 骨粉 | 5 骨陶瓷粘土粉 |
| 工作台 | 中央放木制砖模，外围放 8 骨陶瓷粘土粉 | 3 未烧制的陶瓷瓦，返还砖模 |
| 青铜蒸汽合金炉 | 1 未烧制的陶瓷瓦、1 小撮石英砂粉 | 1 已烧制的陶瓷瓦 |
| 青铜蒸汽合金炉 | 1 已烧制的陶瓷瓦、1 小撮锌粉 | 1 镀锌的陶瓷瓦 |
| 工作台 | 四角放铁螺丝，四边各放 1 镀锌的陶瓷瓦，中央放耐火砖机壳 | 4 镀锌瓷瓦砖 |
| 工作台 | 同样摆法，中央放焦炉砖机壳 | 1 镀锌瓷瓦砖 |

在 GTM 默认工具配置下，使用格雷扳手可回收已放置的镀锌瓷瓦砖。

搅拌机每批最多处理 4 份。投入 10 石粉、10 粘土粉和 5 骨粉可依次观察满批和尾批。两批分别产出 20 粉和 5 粉，各用 37 个工作 tick。若投入 5 石粉、8 粘土粉和 4 骨粉，石粉仅够 2 并行，这一批产出 10 粉，仓内剩下 1 石粉、4 粘土粉和 2 骨粉。

## 使用镀锌瓷瓦砖的原始机器

GTSteam 1.9 中有五种多方块用镀锌瓷瓦砖砌炉体，全部属于原始设备。三种小窑可以直接通过控制器投料和取料，也支持最多两个原始输入仓和两个原始输出仓。两种工业炉使用普通物品总线，工业焦炉还需要流体输出仓来收集副产物。[1.9 原始机器结构](https://github.com/GTQT/GregTech-SteamTech/tree/ccbb394cfc155b8df24cff064cfa9c75ed7af9c1/src/main/java/meowmel/gtsteam/common/metatileentities/multi/primitive)

| 机器及蓝图 ID | 生存试机 |
| --- | --- |
| 合金窑 `alloy_kiln` | 未烧制的陶瓷瓦、小撮石英砂粉和 1 mB 岩浆，5 tick 烧成一片瓷瓦。运行时从 GTM 合金炉配方中选择最高 128 EU/t 的物品配方，工时取原配方的 1/20，最低 1 tick。 |
| 砖窑 `brick_kiln` | 每批用 16 个粘土球、压缩焦炉粘土或压缩耐火粘土，产出对应的 16 块砖。木炭烧 100 tick，煤烧 150 tick。 |
| 原始熔炉 `primitive_furnace` | 在燃料槽放入木棍、煤等固体燃料。1 根木棍提供 400 个工作 tick，圆石烧成石头每件用 64 tick。 |
| 工业级焦炉 `industrial_coke_oven` | 冷炉用 1 煤在 900 tick 后产出 1 焦炭和 500 mB 杂酚油。炉身可搭 1–8 段，每高出初始 300 K 满 200 K，下一批工时乘 0.8。 |
| 工业级土高炉 `industrial_primitive_blast_furnace` | 向物品输入总线放入 1 锻铁锭和 2 煤，冷炉加工 800 tick，得到 1 钢锭和 2 小撮黑灰。连续加工时，裸炉每 20 tick 升 1 K，最高 700 K。单附属升 2 K，最高 1100 K。双附属升 3 K，最高 1500 K。每比 300 K 高满 200 K，新开工的配方耗时再乘 0.8。 |

工业级土高炉的 EMI 结构页可以切换主炉、单侧两种和双侧四张蓝图。每座附属炉另需 9 个钢火箱、27 块镀锌瓷瓦砖和 1 个钢管道方块。两座左右镜像，钢管道贴主炉侧壁，和控制器同高，在正面往里数两格。成型后打开控制器查看附属炉数量，加装或拆除后最多等 20 tick 刷新。控制器显示当前炉温和对应座数的温度上限。加工中拆除附属炉后，若炉温高于新上限，会按停工时的速度逐 tick 降到新上限并保持。停工后继续降至 300 K。旧玩家包已搭好的完整附属炉也会继续计数。

三个小窑的控制器配方均在四角放镀锌瓷瓦砖，中央放扳手。合金窑四边各放一桶岩浆，合成后返还四只空桶。砖窑四边放钢框架，原始熔炉四边放熔炉。原始仓由箱子、瓷瓦砖、锤和扳手合成，两种工具的左右位置决定输入或输出。仓口朝向外部容器，每 5 tick 搬运一次。[1.9 控制器和原始仓配方](https://github.com/GTQT/GregTech-SteamTech/blob/ccbb394cfc155b8df24cff064cfa9c75ed7af9c1/src/main/java/meowmel/gtsteam/loader/recipes/MachineRecipes.java#L301-L334)

工业炉控制器在上排放三块钢板，中排放 LV 电路、钢框架、LV 电路，下排放三台基础控制器。工业土高炉消耗三个 GTM 土高炉。1.9 源码仅登记了工业焦炉，工作台入口沿用旧版高级焦炉的配方，消耗三个 GTM 焦炉。[旧版高级焦炉配方](https://github.com/GTQT/GregTech-SteamTech/blob/1954e5a9107e807e523ff4808db43e0228976abe/src/main/java/keqing/gtsteam/loader/recipes/MiscRecipes.java#L124-L131)

工业焦炉可做仙人掌和甘蔗的两段焦化，各段分别用 500 和 600 tick，每段产 30 mB 杂酚油。也可焦化褐煤或褐煤块，或把 5 方解石粉煅烧成 2 生石灰粉和 1000 mB 二氧化碳。四种植物炭和褐煤可在土高炉中配锻铁炼钢。褐煤矿脉可在主世界 Y=0–60 的新生成区块中找到。[植物焦化配方](https://github.com/GTQT/GregTech-SteamTech/blob/ccbb394cfc155b8df24cff064cfa9c75ed7af9c1/src/main/java/meowmel/gtsteam/loader/recipes/chain/CokeOvenChain.java) · [褐煤配方](https://github.com/GTQT/GregTech-SteamTech/blob/ccbb394cfc155b8df24cff064cfa9c75ed7af9c1/src/main/java/meowmel/gtsteam/loader/recipes/chain/LigniteChain.java) · [原包褐煤矿脉](https://github.com/GTQT/GT-QuantumTransition/blob/26104556aab3567395202bd3af9c687251c820fc/overrides/config/gregtech/worldgen/vein/overword/lignite_vein.json)

## ULV 单方块与公共设施

新增 19 种 ULV 加工单机和 4 种 ULV 发电机，使用 GTM 原生单机逻辑。加工单机覆盖电炉、研磨、合金、卷板、酿造、离心、化学浸洗、压缩、切割、提取、发酵、锻锤、车床、搅拌、洗矿、打包、筛选、热力离心和线材轧制。ULV 发电机额定 8 EU/t，使用独立燃料配方类型以免与原生 LV 燃料配方冲突。**单方块发电机自动销毁所有物品和流体副产物**，例如蒸汽轮机不回收蒸馏水；配方页仍展示原配方产物。

ULV 发射器、传感器、力场发生器和燃料配方均沿用 1.9 参数。真空管组件物品已登记，其两条装配机配方与 GTM 原生真空管输入冲突，即使数量不同也无法并存；原生手工真空管路线已永久移除，组件配方随常驻电路链启用，成品真空管只由青铜真空腔或 LV 装配机批量产出。镀锌钢、密封木、密封木墙与底板也已接入，满足酿造室的材料需求。

| 公共设施及蓝图 ID | 行为 |
| --- | --- |
| 蒸汽太阳能锅炉 `steam_solar_boiler` | 水平尺寸 3–15 格，控制器所在边长为奇数；内部每块集热板满热额定 10 mB/t，2000 tick 达到满热。晴昼满足开工条件后按周期锁定节流。出口满时继续耗水并排汽。 |
| 蒸汽水泵 `steam_water_pump` | 固定 5×5×6，按群系、降雨与仓规格计算每 20 tick 的额定产量。够一批就扣整批蒸汽，产水只填入出口可接收的部分；缺整批蒸汽时等待。 |
| 大型流体储罐 `large_fluid_tank` | 三轴尺寸 3–15 格，控制器所在边长为奇数；容量为内部体积乘 16000 mB。支持仓口转存、控制器流体能力、拆壳保留内容和存档恢复。 |
| 可扩展仓库 `scalable_storage` | 固定 3×3×3，按物品与 NBT 严格区分单一库存；基础容量 400 万，三级扩容为 3200 万、6400 万、2.56 亿。前两级扩容卡每 200 tick 磨损，降级不删超容量库存；销毁卡仅在库存和所有出口均满时销毁输入。 |

蒸汽水泵使用本移植自定的工作台配方。可扩展仓库采用原作者独立模组的六个 ULV 外壳加箱子配方，合成时使用锤和扳手。四种仓库升级卡保留装配机工艺、焊锡用量、工时和电压。储罐合成中的旧核心 `STEEL_TANK` 控制器在 GTM 没有对应物，必要适配为钢制流体桶；没有改动 GTM 本体。模型复用 GTM 原生图像；对 GTM 缺失的六种木管纹理名称提供现有木管图像作为回退资源，不覆盖已有纹理。

## 橡胶与树脂链

移植无电凝固槽 `coagulation_tank`、化粪池 `septic_tank`、LV–IV 五档乳胶收集器，以及旧 GTQT 1.9 核心的青铜和钢制蒸汽硫化压机。凝固槽按长度提供 1–8 并行，酸和铁杆催化剂不随并行增加或消耗；化粪池使用 GTM 发酵配方。乳胶收集器要求背面贴着配方指定原木，400 tick、30 EU/t 的基础配方将 10 mB 水转为 100 mB 乳胶；其他原木分组使用蒸馏水或润滑油获取树脂。

本阶段已替换五条原生树脂/橡胶木萃取配方和两条离心配方，橡胶木、树叶的副产物沿用原配方基础概率。主路线为黏性树脂萃取乳胶 → 凝固为乳胶粉 → 专用硫化压机加工橡胶。每份硫化配方消耗 4 乳胶粉和 1 硫粉，模具与氧化锌/氧化镁催化剂不消耗；可制 4 锭、4 板、8 杆、16 环、16 箔或 1 齿轮。基础工时 200 tick、7 EU/t，原生低压青铜机用 400 tick，高压钢机用 200 tick，两者每份均耗 2800 mB 蒸汽。压机使用 GTM 成型压机外观，工艺为独立的硫化配方类型。

凝固缸制得的生橡胶沉淀锭可在蒸汽研磨机中每锭磨出 3 份生橡胶粉。乳清送入离心机后得到胶水和盐水。第二阶段同时提供热力橡胶/树脂工艺，现有非热力路线继续可用。

## 第二阶段边界

煤化工增加热力蒸馏塔、热力裂化装置、五种材料和十二条原生 HU 配方，以及石粉→方解石和石灰浆制作入口。既有生石灰煅烧与 ULV 燃料气复用，蒸馏保留全部馏分，出口不足时不吞料；1–8 层塔身与默认四出口结构可在 EMI 查看。完整数值和搭建规则见 [热力系统](docs/thermal-system.md#热力蒸馏裂化与煤化工)。

木化工增加十条原生 HU 配方，连接生物质干馏、粗木煤气/木醋酸净化、蒸馏和木焦油裂化；复用现有酒糟回用配方、石灰浆及燃料气。热力酿造室与热力发酵槽标称最多 16 并行，读取 GTM 对应电配方并按既有热力规则转换；实际并行、温度、HU 和耗时保留旧版耦合。详细数值与生存入口见 [木化工与酿造、发酵](docs/thermal-system.md#木化工与热力酿造发酵)。

热力焦炉与热力高温离心机分别沿用 1.9 的 4 / 8 标称并行，复用 GTM 的焦炉和高温离心配方表。焦炉增加必要的流体出口，保留杂酚油、二氧化碳及物品；零 EU 配方依然消耗 HU。高温离心实际并行与耗时保留温度耦合，矿物概率副产物完整保留。结构、生存合成和概率兼容规则见 [热力焦炉与高温离心机](docs/thermal-system.md#热力焦炉与高温离心机)。

热力蒸发池提供 5–13 格的五档正方形结构，对应 1/2/4/8/16 并行，使用泥土蒸发床将盐水制成盐粉，保留四项概率产物。热力熔岩炉最多 4 并行，将石粉、圆石或石头制成熔岩。生存合成、蒸汽前置与搭建方式见 [热力蒸发池与熔岩炉](docs/thermal-system.md#热力蒸发池与熔岩炉)。

热力蒸汽锅炉按内部容积与温度制汽，保留每周期 1 mB 启动水、满出口排汽和缺水爆炸，修正水与 HU 结转及存档计量；散热器按内部面积排 HU，流体钻机按 32 HU/t、20 工作 tick 抽取原生基岩流体。热力电子处理器新增六条常驻电子配方（两条成品真空管转换由青铜压力线接管），化学反应釜增加一条基板配方。电子处理器采用原版控制器配方，锅炉、散热器、钻机与蛇形管采用本移植自定工作台配方。搭建、规则与验收见 [四种热力设备](docs/thermal-system.md#热力锅炉散热器流体钻机与电子处理器)。

第二阶段实现热力基础、铅至钛六种材质的普通/致密煤、熔岩、太阳能热源（共 36 种）、ULV–UV 热输入/输出仓、热力熔炉和热力合金炉，并接入旧版高温热力超频。第三批增加四种低/高压固体/流体燃烧室及配套方块、热力化学反应釜和七条橡胶/树脂原生 HU 配方；原生热配方使用声明的 HU/t 和温度，不使用 EU 占位值。启动时先预热热源，再安装或接入耐温匹配的热输入仓；详细规则、操作步骤、配方来源与验收记录见 [热力系统](docs/thermal-system.md)。18 种热仓可在工作台按等级制造。另有四档大型燃烧室、普通和极限燃油燃烧室。电路替换、青铜压力线和酚醛树脂生产均默认启用。[空白酚醛板的热力制法](#空白酚醛板的热力制法)列出了各步用料。四条 SteamTech 大型燃烧室原配方、两条旧核心蒸汽工艺仓原配方、一个参照原作者的仓库入口与 25 个本移植自定入口见[生存配方的来源](docs/thermal-system.md#生存配方的来源)。保持 Forge 1.20.1 和官方 GTM 7.5.3，通过附属模组实现，不修改或替换 GTM。三个无生存合成入口的高级压力测试多方块不列入必做移植范围。现有太阳能锅炉保留自身热量计数。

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

获得磁化铁杆后，原版配方书解锁马达配方。获得马达后，配方书解锁控制器配方。蒸汽机械方块就是结构使用的青铜砖机壳。两个电路槽都接受 `#gtceu:circuits/ulv`，初期可使用青铜真空腔做出的 GTM 真空管。

在 EMI 中悬停蒸汽离心机并按 `R`，可切换工作台合成与多方块结构预览。查看工作台配方时，点击中央的马达可追溯它的合成材料。

### 搭建与试机

在启用命令的世界，站在平地上，选择一块空地并执行以下命令。蓝图会从玩家东边两格、南边两格处开始放置，控制器朝北。

```mcfunction
/place template stellar_quantum_steam:steam_centrifuge ~2 ~ ~2
```

这份蓝图使用 1 个控制器、60 个青铜砖机壳、4 个青铜框架、4 个青铜管道机壳和 3 个青铜齿轮箱。正面装有 1 个蒸汽仓、1 对蒸汽物品输入输出总线和 1 对普通流体输入输出仓。手工搭建时，必须保留恰好 1 个蒸汽仓，其余四种仓口各允许 0 至 4 个，替换青铜砖机壳的位置。

向蒸汽仓供汽，将原料送入对应的物品或工艺流体输入端。机器的总功率预算为 32 EU/t，单批最多 4 并行。实际并行数还受配方功率、输入数量和输出空间限制。例如基础功率为 30 EU/t 的配方一次只能处理一份。

同一配方在机器可承受的并行范围内，1 份和满并行的单批工时相同，多投料只增加本批处理量和耗汽。以下是蒸汽充足、输出仓有空间时，丁烷分离配方的服务端实测值。

| 投入的配方份数 | 丁烷输入 | 实际加工时间 | LPG 产出 | 蒸汽消耗 |
| --- | --- | --- | --- | --- |
| 1 | 320 mB | 7 tick | 370 mB | 98 mB |
| 2 | 640 mB | 7 tick | 740 mB | 196 mB |
| 3 | 960 mB | 7 tick | 1110 mB | 280 mB |
| 4 | 1280 mB | 7 tick | 1480 mB | 378 mB |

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

R14 使用 Java 17、Minecraft 1.20.1、Forge 47.4.18 和 GTM 7.5.3，单人和专服均默认启用电路替换、青铜压力线和酚醛制板。[下载玩家包 R14](pack/GTSteam-Modern-1.20.1-furnace-limits-r14.mrpack) · [安装说明和校验码](docs/player-pack.md)

R2 保留了早期附属构建 a916fe7。[历史玩家包 R2](pack/GTSteam-Modern-1.20.1-a916fe7-r2.mrpack)

### 默认电路替换与青铜压力线

电路替换和青铜压力线随成品始终生效，普通游戏、普通专服和默认 `build` 都不需要任何 JVM 参数；服务端生成配方，两端安装同一版附属即可。成品客户端不保留可关闭的开关，也不设置本地配方替换。旧参数 `-Dstellar_quantum_steam.circuitReplacement` 和 `-Dstellar_quantum_steam.bronzePressureTrial` 已不再读取，写成 `false` 也不会关闭对应内容；这两个参数和任何 `-P` 试验开关都不应出现在玩家实例中。

常驻替换移除 GTM 的十一条手工电路路线和两条红合金装配机路线，改由热加工链、两条组件装配机路线（分别产 2 或 4 个真空管组件）和五条引导工作台配方承接。原生 `gtceu:shaped/vacuum_tube` 手工路线一并移除；成品真空管只能由青铜真空腔或 LV 装配机批量产出，不能在工作台手工合成。LV 热输入仓消耗 ULV 电路，MV 热输入仓消耗 LV 电路。同一等级后续合成使用同一张常驻配方，输出仓和更高等级输入仓沿用原配方。

四种普通 ULV 物品总线和流体仓的早期工作台配方取自 GTQT-Core。另有一条本移植自定的配方，用一件 ULV 物品输入总线、一件 LV 机器外壳和可回收的扳手升级出四槽 LV 输入总线，使热电子机能同时放下五种原料。[GTQT-Core 原配方](https://github.com/GTQT/GTQT-Core/blob/7ab5b236c4839b84de5a65d4b56b5655732740d1/src/main/java/keqing/gtqtcore/loaders/recipes/MetaTileEntityLoader.java#L222-L240)

`-PcircuitTrial=true` 和 `-PbronzePressureTrial=true` 仍保留，但只用于选择隔离的 GameTest 目录、世界和命名空间；它们不再设置任何产品开关，加载的配方与默认运行相同。运行 `.\gradlew.bat --offline -PcircuitTrial=true runGameTestServer` 会在 `run/circuitGameTestServer` 的独立世界运行电路替换契约；`-PbronzePressureTrial=true` 则在 `run/pressureGameTestServer` 运行青铜压力整链。两者都只是测试选择器，不是产品开关，也不是玩家参数。

#### 空白酚醛板的热力制法

从 R10 起，新世界和已有世界均从服务端加载酚醛配方。单人和多人使用同一套进度。

开发验收使用 `.\gradlew.bat --offline -PphenolicTrial=true runGameTestServer` 选择独立工坊和测试命名空间。要验证专服同步，运行 `python scripts/check_dedicated.py phenolic-tracking --server-dir <隔离专服目录>`。两端都使用玩家默认配置。

热力蒸馏塔在 573 K、15 HU/t 下干馏 8 个煤，1000 刻产出 4000 mB 粗煤焦油。也可投入 8 个褐煤，1200 刻产出 6000 mB。热力化学反应釜用银粉催化甲醇制甲醛，再用甲醛处理粗煤焦油制成酚醛树脂。将浸渍基板与树脂放入热釜，在 648 K 固化得到首张空白酚醛板。热输入仓沿用先预热热源再接仓的操作方式。

| 阶段 | 输入 → 输出 | 温度 | HU/t | 工时 |
| --- | --- | ---: | ---: | ---: |
| 甲醛 | 16 银粉（催化，不消耗）+ 1000 mB 甲醇 → 100 mB 甲醛 + 200 mB 氢气 | 573 K | 20 | 100 t |
| 树脂 | 1000 mB 粗煤焦油 + 100 mB 甲醛 → 250 mB 酚醛树脂 | 623 K | 25 | 300 t |
| 浸渍基板 | 1 涂层板 + 8 铜箔 + 4 红合金锭 + 4 锡锭 → 2 浸渍基板（装配机 30 EU/t） | — | — | 100 t |
| 固化 | 1 浸渍基板 + 250 mB 酚醛树脂 → 1 空白酚醛板 | 648 K | 30 | 200 t |

甲醛配方来自旧核心 1.8.9 的 CPULine 原配方（16 银粉不消耗、1000 mB 甲醇 → 100 mB 甲醛 + 200 mB 氢气，原为 100 t／30 EU/t）；本移植只把它改成原生 HU 热配方（573 K、20 HU/t、100 t）。树脂的粗煤焦油路线、648 K 固化、装配机的固体压合（替代旧核心 576 mB 熔融批次）均为本移植设计，旧核心没有可直接引用的 HU／煤焦油版本。粗煤焦油和酚醛树脂是本模组私有材料。

GTM 原有的 `gtceu:assembler/phenolic_board` 已替换。木粉加胶水的两条制板配方均已移除，空白板的唯一直接生产者是热力化学反应釜。

#### 青铜压力开局

以下步骤在默认游戏和专服中直接生效，不需要 JVM 参数；工作台只制作管芯，成品真空管必须经真空腔或装配机。

1. 制作青铜蒸汽喷射真空泵、青铜真空腔和低真空管。工作台用 1 个玻璃管、2 张锡箔和 3 根铅线制作 1 个管芯。把蒸汽送入真空腔，在常压下投入 4 份黏性树脂、1000 mB 水及一根可重复使用的长铁杆，收集 200 mB 胶水。
2. 给泵供汽，从抽气口接管到真空腔，给排汽面留空。泵每次抽气消耗 160 mB 蒸汽，两次抽气相隔 20 tick。将 1 个管芯、2 个钢环、4 根细铜线及 200 mB 胶水送入真空腔。配方目标为 20,000 Pa，保留旧版 5% 的压力容差。
3. 进入 LV 后，普通装配机可以用同样数量的管芯、钢环和细铜线，配 100 mB 胶水制作 4 管，细线可选铜或退火铜。核算到每个成品，青铜路线需要 100 mB 胶水，LV 批产需要 25 mB。[旧核心的制胶与制管配方](https://github.com/GTQT/GTQT-Core/blob/7ab5b236c4839b84de5a65d4b56b5655732740d1/src/main/java/keqing/gtqtcore/loaders/recipes/circuits/PrimitiveCircuits.java#L52-L120)

无客户端验收运行 `.\gradlew.bat --offline -PbronzePressureTrial=true runGameTestServer`；该开关只选择隔离测试世界，配方与默认运行一致。用一段低真空管连接时，实测泵消耗 38,880 mB 蒸汽，拆管时腔压约 20.44 kPa。青铜腔制胶每批运行 1,200 个工作 tick，制管运行 400 个工作 tick，出管后腔压升到约 24.52 kPa。已具备 LV 设备时，装配机一批运行 120 个工作 tick。这些加工时间不含预抽气。运行 `python scripts/check_dedicated.py tracking` 可在同一次连接中核对专服与客户端的电路、压力、酚醛配方和泵读数。

#### 从蒸汽工坊做到首枚 MV 电路

R4 的普通电路验收通过 2/2 项，可选酚醛验收通过 15/15 项。两套流程分别实际做出首枚 MV 电路。普通工坊完成 240 批树脂加工，酚醛工坊完成 304 批，并在取得首枚 MV 后实际使用木粉与 50 mB 胶水的简化工艺。测试从有原料、工具、蒸汽和被动结构方块的工坊开始，电路、热仓、控制器、橡胶、绝缘线和铝均从零制作。各阶段共用有限库存，从机器出口取回产物，工作台合成扣除原料并处理工具耐久。

1. 在蒸汽工坊制作玻璃管和管芯，搭建青铜真空泵与真空腔。用黏性树脂在常压下制胶，再抽气制出首批真空管。
2. 用真空管制作蒸汽离心机和首批 LV 热输入仓。凝固缸加工树脂，研磨沉淀锭得到生橡胶粉，离心乳清回收胶水。用橡胶板包覆首根绝缘线，榨取种子油制作浸渍木板。将普通铅制熔岩燃烧室预热到 673 K，再通过铜管为 LV 热输入仓供热，由热力化学反应釜和热力电子处理器依次生产基础电路板、电阻和 LV 电子电路。
3. 电动设备：在装配机里生产 16 个白铜线圈，再用电路配置 1 做两个 LV 电压线圈，分别用于两个 LV 能源仓。电力高炉由四台 LV 蒸汽轮机供电；用六种工具修好维修仓后，将 42 个蓝宝石原矿锻成宝石，再经高炉得到 126 个铝粒，再用低压蒸汽压缩机压成 14 锭，最后用 LV 弯板机做成 14 张铝板。
4. MV 机壳与热仓：其中 8 张铝板用于 MV 机器外壳，其余 6 张直接进入首个 MV 热输入仓的配方；造仓时消耗一枚已有的 LV 电路。
5. 用热力蒸馏塔和热釜制出第一张空白酚醛板，在工作台加银线或经化学蚀刻得到优质印刷基板。将基板、两只二极管、钢板、两根铜线和三枚 LV 电子电路送入热力电子处理器。基础配方为 773 K、120 HU/t、300 tick。
6. 供热：用一根木棍预热普通殷钢煤燃烧室，待燃料用尽、热源自然降到 MV 仓耐温上限 873 K 时，再在热源正上方安装新仓，源内储热足以完成一批。普通青铜煤燃烧室即使预热到同一温度，持续供热仍会使这张配方因缺热回退。
7. 取得 MV 电路后再检查装配机。投入木粉、胶水和这枚电路，机器应保持待机，材料与电路均保留。

2026-11-09 实测，从同一份蒸汽库存先做出两只 LV 热输入仓，随后生产 48 枚 LV 电路。铝板工序消耗其中 18 枚，二极管和优质电路板工序又用掉 17 枚。造出 MV 热输入仓再完成第一次加工，共用去 4 枚 LV 电路，得到 1 枚 MV 电路。这些数量对应测试采用的设备布局。当时默认与试验专服各用一个独立客户端登录，客户端不设置产品开关，收到的 22 项配方状态逐项与对应专服一致。

> 以下 2026-11-08／11-09 的验收记录是**历史批次**；当时电路替换仍默认关闭，记录中的“默认电路替换仍关闭”不代表当前构建。当前行为以本节上方的常驻说明为准。

2026-11-08 第二阶段第二批验收：`build checkEmiClient` 的 227/227 个 GameTest、90,077 条离线热量断言、6 组启动日志自检与隐藏 EMI 客户端检查通过。新增热源配方、生产蓝图成型、自然预热后连续加工、高温超频和独立天气/生物群系测试；热力专服重启及真实双进程区块追踪同步通过。热仓缺少来源的合成入口单独列在 [热力系统](docs/thermal-system.md)，不计作已完成的生存建造链。

2026-11-08 第一阶段验收：`build checkEmiClient` 的 172/172 个 GameTest 与 6 组启动日志自检通过，包含真实树脂→乳胶→凝固→硫化流程。补齐客户端纹理资源后，再运行 `build checkEmiClient -x runGameTestServer`，EMI 页面、重复配方和缺失模型资源检查通过；资源修正未改动机器或配方逻辑。发布 JAR 不包含测试类或测试专用蓝图。

`build` 和 `check` 会自动启动无客户端 Forge GameTest。也可以单独执行 `.\gradlew.bat runGameTestServer`。测试仍以 `run/gameTestServer` 为工作目录、沿用原日志位置；每次启动前把 `gradle/game-test-server.properties` 的受控 worldgen 属性叠加到现有 `run/gameTestServer/server.properties`，保留其中的其他配置，并加载专用超平坦世界 `run/gameTestServer/gtsteam-flat-v1`：固定种子 187、关闭建筑生成，`generator-settings` 中显式关闭地物和熔岩湖，避免自然熔岩侵入测试结构。历史 `run/gameTestServer/world` 不会被加载或删除，普通专服和客户端存档也不受影响。一个独立的小型 GameTest 会核对实际世界由 `FlatLevelSource` 生成、种子为 187 且建筑生成关闭，以便尽早发现配置被改坏。测试服限制为每秒最多 20 tick，让 GTM 按真实时间调度的多方块扫描能在测试期间自然运行。测试使用随模组发布的结构蓝图，并检查合成、加工及普通和高级物品提示中的重复描述。若服务端加载失败、未输出本轮必需测试通过的汇总，Gradle 会判为失败。

新增并行机器时，用同一条确定性配方分别投入 1 份、部分并行和满并行的原料，保持供能和输出空间充足。逐批测量从工作进度 0 到首次产出的服务端 tick，同时断言实际并行数、输入扣除和最终产量。这样可以发现把闲置并行数用于缩短工时的回归。

GTM 7.5.3 用多方块控制器的注册 ID 创建 EMI 结构页。无客户端测试会将本模组启用结构预览的控制器与服务器已加载的配方比对。两者共用 ID 时，构建失败并列出冲突。启动验收还会拒绝涉及本模组的 GTM 同输入配方冲突、本模组配方或进度解析错误，以及没有成功 GameTest 汇总的启动；`selfTestStartupDiagnostics` 用六组日志样本验证这些规则。例如离心机的结构页使用 `stellar_quantum_steam:steam_centrifuge`，工作台配方使用 `stellar_quantum_steam:crafting/steam_centrifuge`。

修改 EMI 插件或升级依赖后，可在有图形环境的机器上执行 `.\gradlew.bat checkEmiClient`。它使用独立测试世界，等待真实 EMI 客户端完成索引，检查本模组命名空间中的重复页面 ID，逐个打开控制器的合成页和结构预览页（含蒸汽水泵及可扩展仓库的工作台页面），并检查 ULV 单机、部件、燃料、橡胶硫化链、仓库升级及热力设备的配方页与模型。日志门禁同时检查缺失贴图、模型和无效方块状态。测试客户端隐藏窗口，完成后自动退出。

2026-11-08 第二阶段第三批验收：256/256 个 GameTest、90,077 条离线断言、6 组启动日志自检及隐藏 EMI 客户端检查通过。四种燃烧室和反应釜的生产蓝图、九项工作台配方、七条热处理配方、固体/流体源自然预热后连续加工、催化剂保留及堵塞保护均通过；原生热化学双 JVM 重启和区块卸载后重追踪通过。默认电路替换继续禁用，热仓生存配方来源缺口保留。

2026-11-09 第二阶段第四批验收：276/276 个 GameTest、90,077 条离线断言、6 组启动诊断与隐藏 EMI 检查通过。热力蒸馏塔、裂化装置、十二条原生 HU 配方、真实搅拌石灰浆和煤化工整链物料账通过；四 JVM 重启验证两台机器持续供热及自然完工，双进程同步验证十二条配方的全部产物与热仓/燃烧室卸载重追踪。声明参数和先预热后接仓规则保留，不修改 GTM，默认电路替换仍关闭。

2026-11-09 第二阶段第五批验收：291/291 个 GameTest、90,077 条离线断言、6 组启动诊断与隐藏 EMI 通过。十条木化工热配方、酿造室/发酵槽、七批干馏至 2500 mB 醋酸钙浆的实际整链、酒糟回用、并行与温度预算、自然供热连续三批均通过；四 JVM 保存恢复和双进程配方/区块重追踪同步通过。累计 29 条原生 HU 配方，未修改 GTM，默认电路替换仍关闭；热仓合成来源缺口保留。

2026-11-09 第二阶段第六批验收：304/304 个 GameTest、90,077 条离线断言、6 组启动诊断及隐藏 EMI 通过。热力焦炉与高温离心机的生存合成、实际并行/热耗、植物焦化与方解石回收、出口保料、概率产物及四 JVM 保存恢复通过；双进程区块重追踪同步复验通过。详细规则与验收记录见 [热力系统](docs/thermal-system.md#热力焦炉与高温离心机)。

2026-11-09 第二阶段第七批验收：325/325 个 GameTest、90,077 条离线断言、6 组启动诊断及隐藏 EMI 通过。五档热力蒸发池、热力/蒸汽熔岩炉、生存合成、实际并行与满批/尾批、四项制盐概率产物、出口保料和自然供热加工均通过；四 JVM 保存恢复与双进程配方/区块重追踪同步通过。33 条原生 HU 配方保留声明数值，不修改 GTM，默认电路替换仍关闭。详细参数见 [热力蒸发池与熔岩炉](docs/thermal-system.md#热力蒸发池与熔岩炉)。

2026-11-09 第二阶段第八批验收：355/355 个 GameTest、215,239 条离线计量断言、源码/蓝图结构指纹、6 组启动诊断及隐藏 EMI 通过。四种热力设备、九条电子链原生 HU 配方、锅炉/钻机四 JVM 重启与双进程配方同步均通过。保留启动水、满出口排汽和缺水爆炸，修复结转计量与重启规则；默认电路替换仍关闭。详细规则与来源缺口见 [热力系统](docs/thermal-system.md#第八批验收记录2026-11-09)。

只运行不启动 Minecraft 的计量与结构检查：

```powershell
.\gradlew.bat checkHeatKernel checkSteamBoilerKernel checkLegacyShapes
```

以上三项也包含在 `build`/`check` 中。

### 专服重启与区块同步

使用 Python 3，在设置了 JDK 17 的开发环境中运行以下命令。脚本以 Gradle 离线模式运行，首次使用前请先通过普通构建和客户端启动准备依赖及游戏资源。

```powershell
python scripts/check_dedicated.py restart
python scripts/check_dedicated.py steam-delivery-restart
python scripts/check_dedicated.py thermal-restart
python scripts/check_dedicated.py thermal-chemistry-restart
python scripts/check_dedicated.py coal-chemistry-restart
python scripts/check_dedicated.py wood-bioprocess-restart
python scripts/check_dedicated.py thermal-ore-coke-restart
python scripts/check_dedicated.py thermal-evaporation-lava-restart
python scripts/check_dedicated.py thermal-utility-restart
python scripts/check_dedicated.py phenolic-restart
python scripts/check_dedicated.py tracking
python scripts/check_dedicated.py all
```

默认专用测试服目录为 `run/dedicatedTestServer`。首次运行会生成 `eula.txt`，请阅读文件指向的 Minecraft EULA，同意后在该测试服目录中将 `eula` 设为 `true`。使用已有的专用测试实例时可以传 `--server-dir <目录>`。该目录需要使用回环地址和单玩家测试白名单。

- `restart` 启动两个先后运行的专服进程。第一轮在离心机正在加工时正常关服，第二轮加载同一存档，检查首次机器 tick 前的进度、配方和仓内物料，再等待自然完工并核对总账。全程无需图形环境。
- `thermal-restart` 用两个专服进程验证热力炉的 HU、温度、燃料和加工状态恢复，再自然完工并核对物料与耗热。详细规则见 [热力系统](docs/thermal-system.md)。
- `thermal-chemistry-restart` 以真实煤预热高压燃烧室至 873 K，再接入反应釜执行原生 HU 配方；两个 JVM 验证燃料余数、HU/T、配方与催化剂的恢复和自然完工。区块追踪测试同时核对燃烧室状态及客户端收到的原生 HU 配方。
- `coal-chemistry-restart` 用四个先后运行的 JVM 验证蒸馏塔与裂化装置：真实煤自然预热至 873 K，安装生产蓝图，在加工 20 tick 后保存；各自重启后逐项复核状态、自然完工、核对完整产物与燃料/HU 总账，再观察 40 tick。两组世界相互隔离。
- `wood-bioprocess-restart` 用四个先后运行的 JVM 验证热力酿造室和发酵槽，采用侧面供热并遵守先预热后接仓规则；在加工中保存，各自重启后首次机器 tick 前精确复核状态，再自然完工并核对 HU、燃料和全部产物。两组世界相互隔离。
- `thermal-ore-coke-restart` 用四个 JVM、两套独立世界验证热力焦炉和高温离心机：真实煤预热、加工中保存、首次机器 tick 前恢复比对、独立 HU/燃料账、全部产物及概率缓存检查，完工后观察 40 tick 防止重复产出。
- `thermal-evaporation-lava-restart` 用四个 JVM 分别保存、恢复蒸发池和热力熔岩炉，使用真实煤预热及持续供热，逐 tick 核对热量、燃料与实际产物；蒸发池采用高压源和 LV 输出热仓自然限制到 673 K，验证 16 并行与概率缓存的恢复。
- `thermal-utility-restart` 用四个 JVM 验证锅炉与流体钻机：真实煤预热、两种非零结转的锅炉中途保存、满出口排汽与精确耗水/耗热、钻机实际矿脉状态恢复和无重复抽取，完工后均观察 40 tick。
- `tracking` 用不带任何产品开关的独立专服和带图形上下文的测试客户端；电路替换和青铜压力线作为常驻功能随每次启动验证。脚本等待客户端初始化后连接回环 TCP；客户端实际卸载目标区块后，专服拆下齿轮箱并修改两种热仓的 HU/温度。玩家返回时，从新方块实体读取热仓数据，并通过 Jade 的真实服务端响应验证结构状态。客户端不需要点击或截图。Linux 安装 `xvfb-run` 后会自动使用独立虚拟显示。
- `phenolic-restart` 验证热力蒸馏塔干馏和热釜酚醛工艺跨专服重启的进度、库存与产出。
- `phenolic-tracking` 是 `tracking` 的兼容名称。两者均核对客户端和服务端的四条默认酚醛配方，以及两条装配机制板入口的移除。

每轮的世界、客户端选项、双方断言和进程日志保存在新建的 `run/dedicatedChecks/check-*`。启动器要求各进程正常退出并写出本轮的 `PASS`，超时会终止该轮进程。常规 `build` 继续运行无客户端 GameTest，包括并行计时、输出仓堵塞后恢复和缺汽后补汽。每次启动重建 `run/gameTestServer` 下的专用测试世界，避免旧库存、测试摆放和注册表残留影响结果；玩家存档不参与测试。
