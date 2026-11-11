# GTSteam Modern 玩家包 R14

使用 Java 17、Minecraft 1.20.1 和 Forge 47.4.18。下载后，在 HMCL 或 Prism Launcher 中导入文件。多人游戏请使用同一版包。[下载玩家包 R14](../pack/GTSteam-Modern-1.20.1-furnace-limits-r14.mrpack)

R14 使用 GTM 7.5.3，默认启用电路替换、青铜压力线和酚醛制板。已有 R12 或 R13 实例可解压 R14 的 `.mrpack`，用 `overrides/mods/gtsteam-modern-1.20.1-r14.jar` 替换客户端和服务端 `mods` 中的旧附属 JAR。如果从 R11 升级，客户端还需把 EMI 1.1.22 换成 1.1.24 的 Forge 1.20.1 版。仓库是私有的，可以直接把玩家包文件发给朋友。[R13 玩家包](../pack/GTSteam-Modern-1.20.1-blast-furnace-r13.mrpack) · [R12 玩家包](../pack/GTSteam-Modern-1.20.1-emi-r12.mrpack) · [R11 玩家包](../pack/GTSteam-Modern-1.20.1-heat-pipes-r11.mrpack) · [历史玩家包 R10](../pack/GTSteam-Modern-1.20.1-phenolic-r10.mrpack) · [R9](../pack/GTSteam-Modern-1.20.1-thermal-models-r9.mrpack) · [R8](../pack/GTSteam-Modern-1.20.1-pressure-tips-r8.mrpack) · [R7](../pack/GTSteam-Modern-1.20.1-thermal-diagnostics-r7.mrpack) · [R6](../pack/GTSteam-Modern-1.20.1-electric-r6.mrpack) · [R5](../pack/GTSteam-Modern-1.20.1-electric-r5.mrpack) · [R4](../pack/GTSteam-Modern-1.20.1-copper-r4.mrpack) · [R3](../pack/GTSteam-Modern-1.20.1-e891981-r3.mrpack) · [R2](../pack/GTSteam-Modern-1.20.1-a916fe7-r2.mrpack)

新开局先用热力蒸馏塔干馏煤或褐煤，再用热力化学反应釜制树脂、固化首张空白酚醛板。取得 MV 后继续在热釜中固化空白板。热力蒸汽锅炉可按需建造。[各步用料与温度](../README.md#空白酚醛板的热力制法)

对准热源或热仓，用 Jade 查看温度、存热、额定吞吐和上一组 20 个游戏刻的实际收支。多人游戏要读到服务器的热量，客户端和服务端都要安装对应版本的附属和 Jade。已有 R6 玩家实例可以只替换 `mods` 中的附属 JAR。[用 Jade 检查热路](thermal-system.md#用-jade-检查热路)

R6 的 ULV–UV 九档电加热器均可在工作台制作。LV、MV、HV、EV、IV 沿用有旧版出处的五条配方。ULV、LuV、ZPM、UV 使用相同布局和对应档位的材料，四台的物品提示均注明“移植补方”。[各档用料与接法](thermal-system.md#电加热器)

R4 新增五种管径的普通铜导热管和对应的隔热管。青铜研磨机现在每研磨 1 个生橡胶沉淀锭就产出 3 份生橡胶粉。真空管组件每批产量为手工 1 个、热电子加工台 4 个、铜线装配 2 个、退火铜线装配 4 个。单人与多人使用同一套配方。[管网额定流量与损耗](thermal-system.md#铜导热管网)

### R14 工业级土高炉的温度上限

| 成型的附属炉 | 持续加工时每 20 tick 升温 | 工作温度上限 | 基础 800 tick 配方在上限开工的耗时 |
| --- | --- | --- | --- |
| 0 座 | 1 K | 700 K | 512 tick |
| 1 座 | 2 K | 1100 K | 327 tick |
| 2 座 | 3 K | 1500 K | 209 tick |

控制器显示当前炉温和工作温度上限。运行中拆掉附属炉后，最多 20 tick 会更新座数。若炉温超过新上限，就按停工时的速度逐 tick 散热，到新上限为止。到达上限后照常炼钢。装回附属炉后，持续加工即可重新升温。停工时炉温继续降至 300 K。每批开工时按当时的实际炉温计算耗时，已开始的一批按原定耗时完成。

三座实机从 300 K 连续用锻铁和煤炼钢，均在约 8000 个游戏 tick（20 TPS 时约 6 分 40 秒）达到各自上限。上表记录的是满温开工到产出钢锭的实测时间，每批得到 1 个钢锭和 2 小撮黑灰。

R14 玩家包 SHA-256 为 `aa5990babd0c2b37d7e5c2e3ab74ff08cdef2b6b0a717aaa46a240bc9d280462`。

### R13 工业级土高炉

- EMI 结构页提供主炉、两种单侧附属和双附属蓝图，双附属左右镜像。手持控制器的世界投影只显示第一张主炉图，搭附属炉时在 EMI 结构页切换变体。每座附属炉用 9 个钢火箱、27 块镀锌瓷瓦砖和 1 个钢管道方块。管道口在控制器后两格、与控制器同高，贴主炉侧壁。主炉可独立工作，加装后最多等 20 tick，控制器界面会显示实际识别的座数。已有的完整 R12 附属炉也能识别。
- 持续加工时，每 20 tick 裸炉升 1 K，一座附属升 2 K，两座升 3 K。从 300 K 起步，每升满 200 K，新开工的一批耗时乘 0.8，温度上限 1500 K。例如锻铁加煤的配方，冷炉要 800 tick，500 K 开工要 640 tick，700 K 开工要 512 tick。停工后炉温逐 tick 下降，最低 300 K。

R12 原图的右炉和左炉用料不同，按左炉镜像搭右炉时，实测等了 60 tick 仍只认一座。R13 正式包的四种蓝图各朝东南西北搭建一次，16 台均按图成型。实机保持控制器界面开启，拆下一侧火箱并装回，界面依次显示 2、1、2 座。双附属从 300 K 连续炼三批钢，实测前两批各用 800 tick，第三批用 640 tick，共产出 3 钢锭和 6 小撮黑灰。

R13 玩家包 SHA-256 为 `26cc977358e10600b51f0a30b6e28924262f751b01898b93744831f42e20824c`。

### R12 在 EMI 中查看可用机器

打开配方页，将鼠标移到底部工作站栏的最后一格。EMI 1.1.24 会在这一格轮换显示放不下的机器，悬停提示列出合并的图标。搅拌类共有 11 台工作站。在显示 9 格的界面上，末格包含 UV 搅拌机、蒸汽搅拌机和大型搅拌机。工作站按配方类别展示，具体配方还需满足机器的加工条件，例如蒸汽搅拌机最高支持 LV 配方。[EMI 官方修复](https://github.com/emilyploszaj/emi/pull/1161) · [Forge 1.20.1 客户端下载](https://modrinth.com/mod/emi/version/Axuu9I9R)

想把搅拌类的 11 台机器并排显示，可以在 EMI 设置里将“配方页最小宽度”从 `176` 调到 `216`，工作站位置选底部，再重新打开配方页。这也适用于 R11 的 EMI 1.1.22。在 R11 实测的默认布局中，滚轮会翻配方页，调宽后才能看到第 10 格的蒸汽搅拌机。

R12 沿用 R11 的 GTSteam Modern JAR 和服务端依赖。玩家包 SHA-256 为 `411baf08d38adaca10b243a7eb66fc1e1a7b6fb27903851e8b5b0698990468e8`。

### R11 改动与校验

- 铜导热管可用剪线钳分面断开和接回。手持工具瞄准接头，想操作远离自己的背面时瞄准方格角落。设置随世界保存。[接线及传热规则](thermal-system.md#铜导热管网)
- 六种机身材质的致密煤、熔岩、太阳能燃烧室都需要 6 张同材致密板和 1 张致密铜板。普通款仍用单板。热源顶部为铜板，太阳能款保留上层集热板。
- 大型青铜、钢、钛、钨钢燃烧室成型后，仓口分别披上蒸汽机械方块（青铜色）、脱氧钢机械方块、加强钛机械方块和强化钨钢机械方块。两台燃油燃烧室分别使用钛和钨钢仓壳。低、高压固体或流体燃烧室的燃料入口贴对应火箱，热输出仓贴压力罐。仓口正面保留功能标记，拆开结构后恢复仓自身的外观。
- 空白酚醛板在各阶段都通过热釜固化，装配机仍可制作浸渍基板。木粉、胶水加 MV 电路的配方已移除。
- 玩家包 SHA-256 `cd797a9e343caea3c14a8ddb84d8e24018d77bd7d2ad6931a437467d67e942fe`
- 内嵌附属 SHA-256 `a84df9cc11eb360716bcacdfd0ac10a9996650709d428760db55a3e55e989362`
- 清单 SHA-256 `1725900eef23801be6d8ea6e9875ff2d12a4d149b5c37cd18be1bf15b49b6cc8`

隔离工坊从零电路起步，用自制的普通铅熔岩燃烧室和铜导热管做出 48 枚 LV 电路，干馏得 4,000 mB 粗煤焦油，再于 648 K 固化首板，用自制 MV 热仓做出首枚 MV 电路。随后把这枚电路、1 份木粉和 50 mB 胶水投入已存有 2,048 EU 的 LV 装配机。120 tick 后机器仍为空闲，全部材料原样取回，出板 0 张。

用最终玩家包在中文客户端放置 10 座燃烧室蓝图，逐台拆掉一块外壁再原位修复。26 组仓位在成型、解体、复原三个状态共取得 2,088 个渲染面。成型和复原时底材贴合所在层，解体后恢复仓的电压机壳，三次读取的正面功能标志一致。还修复了工业燃烧室在区块卸载时请求重绘的问题。同一组 10 座燃烧室留在世界中，测试服现在可以正常保存并退出。另用跨区块的青铜和极限燃油燃烧室验证专服重启，两个独立进程记录到相同的 17 个部件，每个仓和消声器都重新关联到原控制器。开发环境常规 GameTest 通过 464 项，另跑燃烧室外观专项 2 项、零电路／酚醛专项 16 项。专服与独立客户端均读到剪线钳断开和接回的管臂，也确认两条木粉制板配方都已移除。专服另通过断管存档重启及干馏、制板中途重启验收。

### R10 校验

- 清单版本 `0.1.0-dev-phenolic-r10`
- 玩家包 SHA-256 `cf2af0aeb97051fe8e9717c897f586c7ebf6041c786a3254335ad7ebd62191f5`
- 内嵌附属 SHA-256 `df66c752f0c20c414511dbd32ab6a2e5f8ddb1eebabfcd408b99fe5dfc6abd50`
- 清单 SHA-256 `e8ffd70c2217d5f5a62a25ca3157ad9f31545bb3d74072bdfdef90ec359886cc`

R10 实机从预备原料、工具、蒸汽和结构方块起步，电路、热仓、控制器与板材均为零。默认 GameTest 通过 460 项，酚醛及电路专项通过 16 项，青铜压力专项通过 10 项。热釜在 647 K 无法固化，升到 648 K 后可加工。中途断热再恢复只出一张板。五种印刷酚醛基板入口均消耗空白板，最低档电路组装机本身需要两枚 MV 电路。

独立专服和客户端的配方检查逐项一致。实机在干馏进度 20/900 tick、固化进度 15/180 tick 时分别关服，两次重启均按原进度完工。正式玩家包的中文 EMI 只列出热釜固化和持有 MV 电路的装配机简化两种直接制板配方。

### R9 校验

- 清单版本 `0.1.0-dev-thermal-models-r9`
- 玩家包 SHA-256 `2b713153dd52590f91417777ca8212e9be23fc2cfa5e0fca8afc98df58b8880e`
- 内嵌附属 SHA-256 `63a1bedca8c3a0218c8b9e460e35f8ef91e8fb4f26a6e49d21a0166a33331704`
- 清单 SHA-256 `4619c490c68fcc24effd94c8f0858ca9895fcc74286caa0d701ac91310170e92`

### R8 校验

- 清单版本 `0.1.0-dev-pressure-tips-r8`
- 外层 .mrpack SHA-256 `116c2bae65c85a001d2fc46b04742f6e547d88fff1096264e16d33359b0383f3`
- 内嵌附属 SHA-256 `26e509453f737ab0eaa257f05425f3a9037b035843d2ef7bcf0ead7ef35015fc`
- 清单 SHA-256 `4cdc42769a6b2a9e11f4321dc1b99ddb160939f3835173a9f53068cfe97b5e51`

### R7 校验

- 清单版本 `0.1.0-dev-thermal-diagnostics-r7`
- 外层 .mrpack SHA-256 `ea31f393975c95696cd04456557d293f827b991efa6f969c4921f78c32ef7850`
- 内嵌附属 SHA-256 `686dca502ea5418a85b05cef6cf3dad91e4a128b74268f3b130b9526123a278f`
- 清单 SHA-256 `ad4ebaacff8f2cf3ebdfcd9363bdd38f862ad48c0a7fbd917cd1a479cc714fb7`

锁定清单见 [pack/modrinth.index.json](../pack/modrinth.index.json)，其中列出 11 个下载文件的 SHA-1 与 SHA-512。

## 服务端

使用能识别 .mrpack 的服务端安装器导入，或手动把 modrinth.index.json 中 env.server 为 required 的条目和内嵌附属安装到 Forge 47.4.18 专用服务器。原版 Forge 启动脚本不会解析 .mrpack 清单。无头专服不会安装着色器或 EMI。普通专服无需额外的模组开关。

## 辅助模组

| 用途 | R14 安装内容 | 安装位置 |
| --- | --- | --- |
| 连锁采集 | Ore Excavation 1.13.170。默认按住 R 采掘，可在控制设置中搜索 Excavate 改键。 | 客户端和服务端 |
| 渲染和光影 | Embeddium 0.3.31、Oculus 1.8.0。要使用着色器，可把自选光影包放入实例的 `shaderpacks`。 | 仅客户端 |
| 手持光源照明 | Sodium Dynamic Lights 1.0.10、Sodium Options API 1.0.10 | 仅客户端 |
| 内存和加载优化 | FerriteCore 6.0.1、ModernFix 5.27.15 | 客户端和服务端 |
| 配方、方块信息、中文搜索 | EMI 1.1.24、Jade 11.13.2、通用拼音搜索 4.6.3 | 客户端装三项，服务端装 Jade |

本机 GTSW 1.0.2 使用上述渲染及内存优化组合，连锁采集用 FTB Ultimine 2001.1.8。FTB 对包含其模组的整合包限定了 CurseForge 分发渠道，所以 R4 沿用 Ore Excavation。整合包通过作者的 Modrinth 下载源取得第三方文件。[GTSW 官方发行](https://www.curseforge.com/minecraft/modpacks/stellarisworkshop/files/all) · [FTB 许可](https://feed-the-beast.com/raw/docs/mod-license) · [Ore Excavation 发行版本](https://modrinth.com/mod/ore-excavation/version/Rh4rH5QS)

## 辨认热源、管道与仓口

- **铜导热管**的直段和转弯沿同一像素尺度铺铜面。隔热款的中心、延伸段和物品外表均为橡胶。
- **煤、熔岩与太阳能热源**按铅、青铜、钢、殷钢、铬、钛着色，普通用低压锅炉外壳，致密用高压锅炉外壳，太阳能款顶部可见集热板。配色依据 GTQT 1.8.7 整合包实际分发的 DrTech 模组及材料锭的色调。
- **独立放置的热仓**使用 ULV 至 UV 各自的电压机壳和热输入／输出标记。一般热力加工设备成形后使用脱氧钢仓壳，蒸汽多方块使用蒸汽机械方块。大型燃烧室的仓壳跟随该档结构的外壁。结构失效时恢复独立外壳，正面仍可辨认仓口功能。

## 青铜真空泵怎么接

让泵的抽气口（默认在背面，扳手可换面）贴住真空腔的一面，避开腔体的正面和排汽口（默认在背面）。让泵的正面朝空气，向泵供汽。真空腔做配方还需单独供汽。

下表计时从常压 101,325 Pa 开始，到空腔首次低于真空管的开工阈值 21,000 Pa。工作泵各自持续获得蒸汽，记录两台泵的合计耗汽。各泵每 20 tick 抽一次，摆放位置会使到达时间略有波动。

| 布局 | 抽气时间 | 耗汽量 |
| --- | ---: | ---: |
| 一台泵直连 | 约 3,220 tick | 约 25,800 mB |
| 两台泵分别直连，均有汽 | 约 2,410 tick | 约 38,600 mB |
| 一台泵经一节管 | 约 4,850 tick | 约 38,700 mB |
| 两台有汽的泵共用一节管 | 约 3,230 tick | 约 51,500 mB |
| 两台泵直连，只有一台有汽 | 约 4,810 tick | 约 38,600 mB |

泵、真空腔和每节管道各有一单位容积。单泵直连最省汽。要用双泵提速，每台泵每 20 tick 都要能取到 160 mB 蒸汽。可以观察每台泵正面是否排汽，并在腔体界面比较实际压力。

## 电路替换与青铜压力线的当前默认

普通单人和专服都会加载下面的默认配方，无需添加电路或压力系统的启动参数。

| EMI 中查看的产物 | 常驻替换后仍然可见的入口 |
| --- | --- |
| 基础／优质电子电路，LV／MV 成品 | 两条原生工作台配方被移除。热力电子处理器可制作两档成品。GTM 电路组装机仍可分别用熔锡、焊锡合金生产，合计四条。 |
| 覆膜印刷电路基板，LV 成品的原料 | 原生手工基础板配方被移除。热力化学反应釜和普通装配机 `gtceu:assembler/basic_circuit_board` 均可生产。 |
| 空白酚醛板 | 首张板由热力化学反应釜将 1 张浸渍基板和 250 mB 酚醛树脂在 648 K 固化。树脂需用热力蒸馏塔干馏所得的粗煤焦油。所有阶段均用热釜固化。 |
| 酚醛树脂印刷电路基板，MV 成品的原料 | 在工作台上用银线布线，或用过硫酸盐、氯化铁蚀刻。每种入口都要先取得空白板。 |
| 成品真空管 | 原生手工真空管被移除；青铜真空腔在 20,000 Pa 下制管，进入 LV 后由装配机批量制管。GTM 的普通装配机真空管路线保留。 |

SteamTech 1.9.0 将 LV／MV 成品手工入口移到热力电子加工台。当前首枚 MV 可在热力电子处理器制作。以后建成电路组装机，可以选择它的熔锡或焊锡合金配方。[SteamTech 原配方](https://github.com/GTQT/GregTech-SteamTech/blob/ccbb394cfc155b8df24cff064cfa9c75ed7af9c1/src/main/java/meowmel/gtsteam/loader/recipes/chain/ULVCircuitChain.java#L45-L68) · [旧版电路组装机](https://github.com/GTQT/GregTech/blob/1d6dcad959021ec1530238620211f55aef471daf/src/main/java/gregtech/loaders/recipe/CircuitRecipes.java#L1023-L1056) · [GTM 基板配方](https://github.com/GregTechCEu/GregTech-Modern/blob/91a79b8a7a2b62ec6277423e6c0ded4af89a831e/src/main/java/com/gregtechceu/gtceu/data/recipe/misc/CircuitRecipes.java#L778-L820)

### 砷化镓和机械部件的版本差异

R10 沿用 GTM 的 LV 搅拌机制作砷化镓粉，二极管在普通装配机制作。GTQT 1.8.7 分发的 GTQT-Core 移除了搅拌配方，并注册了电力高炉配方。各投入 1 份镓粉、砷粉，设定电路 2，1700 K、120 EU/t 加工 45 秒，得到 2 份砷化镓粉。1.9 的 GregTech 分支也将这两种粉送入高炉，源码参数为 1511 K、120 EU/t、60 秒。[1.8.7 实际使用的核心 JAR](https://www.curseforge.com/api/v1/mods/1076580/files/6995562/download) · [1.9 高炉配方](https://github.com/GTQT/GregTech/blob/0ebe16af83a59d95c013c70dc3299b6f69b891b8/src/main/java/gregtech/loaders/recipe/CircuitRecipes.java#L31-L39)

1.8.7 的 GTQT-Core 有专用部件组装配方表，用于电动马达等机械部件。1.9 的 GregTech 分支注册了单方块部件组装机，部分低压部件也有手工入口。二极管在该分支仍有普通装配机配方。后续移植 GTQT-Core 时可统一安排砷化镓和机械部件的替换，并用核心与 GTSteam 一同安装的首枚 MV 流程验收。[1.9 部件组装机](https://github.com/GTQT/GregTech/blob/0ebe16af83a59d95c013c70dc3299b6f69b891b8/src/main/java/gregtech/common/metatileentities/registration/MachineRegistration.java#L330-L332) · [低压马达配方与载入条件](https://github.com/GTQT/GregTech/blob/0ebe16af83a59d95c013c70dc3299b6f69b891b8/src/main/java/gregtech/loaders/recipe/ComponentRecipes.java#L26-L65) · [二极管配方](https://github.com/GTQT/GregTech/blob/0ebe16af83a59d95c013c70dc3299b6f69b891b8/src/main/java/gregtech/loaders/recipe/CircuitRecipes.java#L464-L471)

## 对照「蒸汽＋ULV 时代」设计图

图里的箭头包括制造原料、供能选择和阶段解锁。历史生存验收从有限的蒸汽库存连续做到首枚 MV 电路，证明所走路线的材料可得；当时特意保留了手工真空管，当前构建已改为青铜压力线制管。验收也使用了树脂离心和种子榨油入口。这些选择直接影响玩家会经历哪些节点。

| 图中的连接 | 按现有代码游玩时会发生什么 |
| --- | --- |
| 凝固缸 → 树脂处理 → 橡胶 | 凝固缸、乳胶和树脂处理、专用硫化工艺已移植。R4 将黏性树脂送入凝固缸制浆和盐析，每个沉淀锭研磨成 3 份生橡胶粉，接青铜蒸汽合金炉加硫制橡胶。乳清另行离心可回收胶水和盐水。专用压机已接乳胶粉，但旧 GregTech 压机另有生橡胶粉、生丁苯橡胶粉和聚二甲基硅氧烷粉三组输入，当前附属的压机未注册这三组。 |
| 农业发酵 → 种子油 → 蜡封木板 → 覆膜基板 | 种子油浸木板、加黏性树脂制覆膜基板，以及热化学釜制覆膜印刷电路基板均已实现。旧 GregTech 和 GTM 都可以直接萃取种子油，例如每份小麦种子产 10 mB。已核对的发酵配方产发酵生物质，未找到发酵产生种子油的直接配方。普通装配机另可用普通木板、4 张铜箔和 100 mB 胶水直接做覆膜印刷电路基板。 |
| 杂酚油 → 热力锅炉 → 热电子加工台 | 杂酚油可以供流体热源产 HU。热力蒸汽锅炉消耗 HU 和水产蒸汽；热力电子处理器从热输入仓取 HU。旧版和移植版的处理器控制器都由 4 个 ULV 机械臂、2 个 ULV 传送带、2 件 ULV 电路和 1 个坚固钢机壳合成。它能独立接入达到温度与供热要求的热源。 |
| 压力系统 → 真空管／ULV 电路 | 可核实的旧 GTQT-Core 有蒸汽喷射真空泵和真空腔。现代附属现在常驻移植这条路线：青铜泵把腔压抽到 20,000 Pa，真空腔制管，进入 LV 后由装配机批量制管。原生手工真空管已移除，GTM 的普通装配机真空管路线保留。GTM 的 ULV 电路标签收录真空管和 NAND 芯片，真空管可直接填入 ULV 电路槽。 |
| LV 电路 → 热力蒸馏塔／裂化机 | 控制器分别消耗 4 件和 2 件 LV 电路，两者各需 2 个 ULV 泵。这条阶段门槛已移植；任何符合 LV 标签的成品电路都可使用。 |
| 木化／煤化 → 合成气、酒糟、乙酸、沥青 | 木煤气、煤气及焦油均有通往合成气的路线。1000 mB 合成气蒸馏出 600 mB 氢、300 mB 一氧化碳、100 mB 甲烷。酒糟与乙酸来自发酵生物质分馏；木醋酸另可产乙酸。木焦油和煤焦油都可脱沥青。 |
| 沥青 → 电极 | 若图中指石墨电极，旧 GTQT-Core 有从浸渍石墨棒、流体沥青、碳粉到高炉制电极的后段。现代附属已可产沥青。旧核心配方引用核心自己的流体沥青，后续还需统一材料身份，并移植浸渍石墨棒和电极配方。 |

[旧 GregTech 硫化输入表](https://github.com/GTQT/GregTech/blob/1d6dcad959021ec1530238620211f55aef471daf/src/main/java/gregtech/loaders/recipe/chemistry/RubberRecipes.java#L16-L33) · [1.9 树脂离心配方](https://github.com/GTQT/GregTech-SteamTech/blob/ccbb394cfc155b8df24cff064cfa9c75ed7af9c1/src/main/java/meowmel/gtsteam/loader/recipes/chain/RubberChain.java#L189-L193) · [1.9 种子油浸木与覆膜](https://github.com/GTQT/GregTech-SteamTech/blob/ccbb394cfc155b8df24cff064cfa9c75ed7af9c1/src/main/java/meowmel/gtsteam/loader/recipes/chain/ULVCircuitChain.java#L23-L68)

压力和电极的归属依据公开 GTQT-Core 提交 `7ab5b236`，该提交自报 1.8.9。SteamTech 独立路线和控制器配方依据自报 1.9.0 的 `ccbb394c`。设计图是否还打算用整合包脚本强制其他阶段顺序，不能单从这两份代码确定。[核心真空腔配方](https://github.com/GTQT/GTQT-Core/blob/7ab5b236c4839b84de5a65d4b56b5655732740d1/src/main/java/keqing/gtqtcore/loaders/recipes/circuits/PrimitiveCircuits.java#L75-L112) · [SteamTech 对核心的条件分支](https://github.com/GTQT/GregTech-SteamTech/blob/ccbb394cfc155b8df24cff064cfa9c75ed7af9c1/src/main/java/meowmel/gtsteam/loader/recipes/chain/ULVCircuitChain.java#L107-L130) · [热力控制器合成](../src/main/java/dev/stellarquantum/steam/ThermalCrafting.java) · [现代煤、木化工的物料表](thermal-system.md#热力蒸馏裂化与煤化工) · [旧核心石墨电极](https://github.com/GTQT/GTQT-Core/blob/7ab5b236c4839b84de5a65d4b56b5655732740d1/src/main/java/keqing/gtqtcore/loaders/recipes/handlers/Electrolyzer.java#L34-L60)

## 待补的淋雨测试

R4 沿用 GTM 的 `config/gtceu.yaml` 默认值 `machines.shouldWeatherOrTerrainExplosion: false`，本机 GTSW 1.0.2 设为 `true`。开启后，普通分级电机和电力能源仓在服务端加载时订阅天气检查，内部有 EU 即可触发，空闲状态也在检查范围。天气判定检查机器本格和东南西北四个邻格。旁边有一格淋雨时，只遮机器正上方仍有风险。普通雨和雷雨均有随机分支，结果可能是起火或爆炸。[GTM 天气及流体判定](https://github.com/GregTechCEu/GregTech-Modern/blob/91a79b8a7a2b62ec6277423e6c0ded4af89a831e/src/main/java/com/gregtechceu/gtceu/api/machine/feature/IExplosionMachine.java#L23-L60)

| 后续用例 | 验收重点 |
| --- | --- |
| 带电普通电机和电力能源仓 | 露天、下雨、雨爆开启时分别覆盖起火和爆炸。保持同一机器，对照零 EU、晴天、配置关闭，以及带电空闲。 |
| 露天和遮盖 | 比较完全露天、只盖正上方、一侧仍露天、中心与四邻全部遮盖。在相同的随机分支下观测结果。 |
| 耐雨设备与多方块部件 | 用明确耐雨的 GTM 电泵作对照；检查蒸汽控制器、HU 热仓与有 EU 的电力能源仓各自的行为。 |
| LV–IV 电动乳胶收集机 | 旧版有明确耐雨豁免。现代移植继承普通电机，缺少该覆写。未来以旧版耐雨为回归预期，并单独处理这项已识别的差异。 |

计划在隔离服务端加载机器前配置天气爆炸开关，以确定性方式触发随机分支，同时观察机器方块和爆炸事件。ULV 爆炸强度可为零，机器仍可能被移除。邻接流体、锅炉干烧、热仓过温和太阳能雨天停机各有独立触发条件，应与雨爆分别验收。[旧版乳胶收集机豁免](https://github.com/GTQT/GregTech-SteamTech/blob/ccbb394cfc155b8df24cff064cfa9c75ed7af9c1/src/main/java/meowmel/gtsteam/common/metatileentities/single/MetaTileEntityLatexCollector.java#L157-L160) · [现代乳胶收集机](../src/main/java/dev/stellarquantum/steam/LatexCollectorMachine.java)
