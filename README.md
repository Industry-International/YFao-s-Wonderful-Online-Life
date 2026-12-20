# YFao's Wonderful Online Life

> ★₊º❅窩の互聯網生活冇有如此精綵♡+º✡

你和朋友站在同一块路牌前。你读到「全村都爱面包」，他读到「全村都恨面包」。再等几秒，两边的支持率都是 **100%**。

这是一个把互联网里的段子变成地形和机关的 Minecraft Java 版冒险模组。你可以走进信息茧房，听评论区的回声，也可以在悬崖边给下一位路过的人留句话。

**开发版 `1.0-SNAPSHOT`** · Minecraft `1.21.1` · NeoForge `21.1.268` · Java `21` · TerraBlender `4.1.0.8`

## 第一次进世界

推荐新建一个普通主世界。想直接去看新地形，可以在允许使用命令的世界里逐条输入下面的命令，按返回的坐标前往。

```mcfunction
/locate biome yfaos_wonderful_online_life:information_cocoon
/locate biome yfaos_wonderful_online_life:comment_canyon
```

在创造模式中，点击**带红色角标的像素电脑**图标，打开「YFao 的奇妙网络生活」专页。也可以按用途在原版创造栏里找：

| 自然方块 | 功能方块 | 工具与实用物品 |
| --- | --- | --- |
| 高秆麦、麦束、勿荐我 | 麦田指路牌、稻友、回声岩 | 回声石、谏言笔 |

### 信息茧房：你喜欢麦田，所以这里还有麦田

沿着大路走，留意每个路口的水车和稻草人。想换个风景？看看木牌箭尾的刻纹，再找麦墙上缀着同样蓝花纹的束带。遇到麦穗广告时，按提示起跳就能跳过。下一条广告可能会教你怎么跳过广告。

<details>
<summary>怎么打开岔道？怎么让两个人读到相反的牌文？</summary>

- **转牌开路**：右键天然木牌，每次顺时针转 90°。让牌尖指向带蓝花纹的麦束，等木牌停稳，麦束就会向两侧分开。打开的通道会一直保留。
- **勿荐我**：只在林泉岸边自然生长的小野花，蓝色花瓣围着淡黄色花心。到了水边，推荐停下，聊天恢复原话。把花种回家，花瓣依然会呼吸发亮，偶尔飘起蓝色方晶。
- **对照推荐**：两人从同一块写着「面包买一送一」的天然木牌开始。一人正常右键，另一人双手空着潜行右键。沿大路再经过两个不同的路口，在第三块牌前停几秒，互相念出牌文和参与人数。

更多路线和联机玩法见[信息茧房指南](docs/INFORMATION_COCOON.md)。

</details>

### 评论区峡谷：往下翻，还有回复

在峡谷里找一组高低错落的回声岩，等它们都熄灭后，空手右键最上面那块。中层和下层会依次亮起，响起不同音高的回声。够不着？拿回声石对准岩壁右键投掷。击中方块时，只有落点三格内最近的回声岩会回应。若它正在发亮，等它熄灭再试。

**地形试玩**：`main` 的 `f90f906` 版本按三层岩台生成。[多层岩台与起伏谷床](https://github.com/Industry-International/YFao-s-Wonderful-Online-Life/blob/752d84190581fd9cf8a625ef7a27fb481d2f838c/docs/COMMENT_CANYON_TERRAIN.md)和[围观坡地](https://github.com/Industry-International/YFao-s-Wonderful-Online-Life/blob/752d84190581fd9cf8a625ef7a27fb481d2f838c/docs/SPECTATOR_SLOPES.md)的路线与定位命令适用于开发分支 `feat/10-spectator-slopes`（`752d841`）。请用该版本新建普通主世界复测。

### 地面谏言：前方有水，信不信由你

靠近地上的刻痕，按默认键 **V** 阅读谏言。同服玩家可以评价别人的留言。崖边那句「多亏了那一格水」究竟值几票，跳之前记得看一眼。

用**纸、墨囊、荧光墨囊各一份**无序合成谏言笔。持笔右键地面，选句式和词组拼出留言；潜行使用笔可以管理自己的谏言。详见[地面谏言指南](docs/GROUND_MESSAGES.md)。

## 启动与安装

### 从源码直接试玩

准备 Git 和 **JDK 21**。仓库自带 Gradle Wrapper，首次运行会下载构建依赖。以下命令适用于 Windows PowerShell：

```powershell
git clone https://github.com/Industry-International/YFao-s-Wonderful-Online-Life.git
cd YFao-s-Wonderful-Online-Life
.\gradlew.bat runClient
```

已经有源码时，直接在仓库根目录运行最后一条命令。macOS 和 Linux 使用 `sh gradlew runClient`。

### 安装到游戏或服务器

1. 在仓库根目录运行 `.\gradlew.bat build`（macOS / Linux：`sh gradlew build`），在 `build/libs/` 找到 `yfaos_wonderful_online_life-1.0-SNAPSHOT.jar`。已有模组 JAR 时直接从下一步开始。
2. 为 Minecraft Java 版 `1.21.1` 安装 [NeoForge](https://neoforged.net/) `21.1.268`，使用 Java 21 启动。将模组 JAR 和 [TerraBlender](https://www.curseforge.com/minecraft/mc-mods/terrablender) 的 **NeoForge 1.21.1** 版 `4.1.0.8` 一起放入该实例的 `mods/` 目录。
3. 联机时，服务端和每位玩家的客户端都安装相同版本的两个模组。升级前完整备份世界；在旧存档中寻找新地形时，前往尚未生成的区块。

## 参与开发

[模组设计概念](docs/DESIGN.md) 记录了玩法方向和创意储备。歪楼、杠精甲虫和下不来台的楼主等属于设计提案，开发进度见[任务分发讨论 #4](https://github.com/Industry-International/YFao-s-Wonderful-Online-Life/discussions/4)。

- **反馈问题**：在 [Issues](https://github.com/Industry-International/YFao-s-Wonderful-Online-Life/issues/new/choose) 里填写复现步骤、游戏和模组版本。地形问题请附上世界种子与坐标。
- **认领任务**：先读[开发与团队协作协议](AGENTS.md)，在讨论 #4 查重并认领。新增内容先发任务卡，每次提交一个可独立验收的目标。
- **本地验证**：在仓库根目录用 `.\gradlew.bat compileJava processResources` 检查编译和资源，用 `.\gradlew.bat runServer` 启动开发专服。版本配置见 [gradle.properties](gradle.properties)，运行任务见 [build.gradle](build.gradle)。

## 许可证

本项目采用 [GNU GPL v3](LICENSE)。
