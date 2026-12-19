# 评论区峡谷：围观坡地（Spectator Slopes）

围观坡地（`yfaos_wonderful_online_life:spectator_slopes`）在普通主世界的评论区峡谷外围生成。由外往里走，沙地或草坡间逐渐露出粗泥土和石头，然后出现红沙、红砂岩，最后由带浅沟的陶瓦岩肩接入[多层峡谷](COMMENT_CANYON_TERRAIN.md)。这里沿用原版方块。

## 游戏内观察

使用新世界、种子 `12345`，开启指令后执行：

```mcfunction
/gamemode spectator
/tp @s -4984 130 -4596 0 30
/locate biome yfaos_wonderful_online_life:spectator_slopes
```

沿正 Z 方向飞到 Z=-4476，这条剖面中有 116 格围观坡地。继续飞到 (-4962, 82, -4435) 可以看到东岸的下行路线。群系定位结果随执行位置而变，附近实测定位点为 (-5024, 100, -4512)。

## 生成边界

- 以 Y=100 的峡谷轮廓为参照，每 16 格采样，向外按 96 格目标半径插值。仅在气候合适的部分原版陆地生成，保留原峡谷、信息茧房、水域、海岸、洞穴群系及其他模组群系。岩肩处理限于海平面以上的自然地表。
- 群系选择使用原始群系查询，地表阶段从生成器的群系源读取邻近样点，避免远距离请求周围区块。近岸可能中断，斜穿边界时横向测得的宽度可能超过目标范围。
- 新地形仅在新生成区块出现。旧存档的新旧区块接缝和多人同步尚未实测。

## 专用服采样

环境：Minecraft 1.21.1、NeoForge 21.1.268、JDK 21。每个窗口 256×256 格，在 Y=100 每隔 4 格读一次群系。沿东西、南北方向查找两端均落在窗口内的“原版陆地 → 连续坡地 → 峡谷”剖面，宽度只计算坡地。完整剖面中宽度为 64–128 格的再检查地表。

| 种子 | 窗口西北角 X/Z | 坡地采样点 | 完整剖面 | 宽度达标 | 同时有三段地表 |
| ---: | :--- | ---: | ---: | ---: | ---: |
| 12345 | -5184 / -4608 | 1922 | 22 | 13 | 13 |
| 0 | 8336 / -3648 | 2594 | 41 | 32 | 23 |
| 42 | -2560 / -2912 | 762 | 0 | 0 | 0 |
| 42（补测） | -2688 / -2976 | 950 | 33 | 33 | 33 |

三段地表要求同一条达标剖面从外向内依次采到草方块、沙子或粗泥土，红沙或红砂岩，陶瓦或橙色陶瓦。脚本从 Y=175 向下检查至 Y=64，忽略草丛和枯萎灌木，排除流体和地表上方群系不匹配的点。每个窗口至少找到一条符合要求的剖面才返回成功。统计只描述选定窗口。

种子 42 的首窗有坡地，但河流、石岸与窗口边界截断了剖面，检测返回非零。向西移 128 格、向北移 64 格后，在 Z=-2976 从 X=-2596 到 -2464 测得 128 格坡地。种子 0 在 Z=-3520 从 X=8588 到 8480 测得 104 格坡地。

种子 12345 的原下行路线从 (-4962, 78, -4435) 到 (-4993, 9, -4430)，落差 69 格，跨 7 个区块、10 层平台。存档检查确认 277 个落脚点均保留。独立客户端存档中触发 (-4977, 35, -4425) 的上层回声岩后，中岩、下岩依次亮起。

## 复测命令

在仓库根目录执行，使用 Python 3.10+、NumPy、nbtlib 2.0.4 和 JDK 21。生成脚本会创建本地专用服并写入 EULA 配置，仅在同意 Minecraft EULA 时运行。每轮使用新的输出目录。每次检测先将结果写入对应存档目录的 `slopes.json`，再检查三段地表是否齐全。

```powershell
.\gradlew.bat --no-configuration-cache compileJava processResources build
$gen = 'scripts/inspect_comment_canyon.py'
$check = 'scripts/inspect_spectator_slopes.py'
python -B $gen generate build/check-slopes --seeds 12345 --corner -5184 -4608
python -B $check build/check-slopes/12345
python -B $gen generate build/check-slopes --seeds 0 --corner 8336 -3648
python -B $check build/check-slopes/0
python -B $gen generate build/check-slopes-west --seeds 42 --corner -2688 -2976
python -B $check build/check-slopes-west/42

# 单独复现取样边界截断：下方最后一条命令预期返回非零。
python -B $gen generate build/check-slopes --seeds 42 --corner -2560 -2912
python -B $check build/check-slopes/42
```