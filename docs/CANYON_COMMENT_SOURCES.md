# 评论区峡谷 · 评论出处

- **来源**：Hongbin Miao，《[Kun_Bilibili（坤坤B站数据）](https://www.kaggle.com/datasets/hongbinmiao/kun-bilibili-b/versions/2)》，版本 2（2023-06-27）。数据集按单一关键词收集，以下短评不代表全站。
- **选择**：30 个视频均含「搞笑」或「抽象」原标签。猎奇侧重恐怖、惊悚和都市传说类恶搞；meme 侧重表情包、鬼畜和接梗。「猎奇」「meme」是选编方向，并非索引里的同名标签。
- **处理**：中文摘自 100 条不同评论，只去掉站内表情代码和首尾空白，未使用弹幕。英文为模组意译。HUD 昵称为虚构；回声岩话题和楼层为游戏编排，同组来自同一视频。数据表未提供父评论字段，楼序不表示原站回复关系。
- **许可**：Kaggle 标注数据集为 [GNU Free Documentation License 1.3](https://www.gnu.org/licenses/fdl-1.3.html)。此标注针对数据集，不代表单条评论另有 GPL 授权。发布前需复核摘录与译文的再分发条件。

## 按视频查找

语言键省略前缀 `comment.yfaos_wonderful_online_life.`。按 BV 号在 `datasets/kun_utils/kun_search.csv` 中查 `aid` 和 `tag`，再用评论号（`rpid`）在 `datasets/kun_comments/{aid}.csv` 中核对 `comment`。链接指向原视频，评论以该版数据集为准。

| 视频 | 原标签（节选） | 语言键 → 评论号 |
| --- | --- | --- |
| [BV1hR4y1X71n](https://www.bilibili.com/video/BV1hR4y1X71n/) | 我的世界、搞笑、沙雕 | `canyon_popup.0.body` → 136211311008<br>`canyon_popup.18.body` → 137347310448<br>`canyon_wall.2` → 134818682512<br>`echo_rock.0.0.body` → 136523441728<br>`echo_rock.0.1.body` → 136276863760<br>`echo_rock.0.2.body` → 134514502256<br>`canyon_deck.ridge.0` → 134397264864<br>`canyon_deck.ridge.1` → 135054068816<br>`canyon_deck.ridge.2` → 134453906704 |
| [BV1Ja411N7K5](https://www.bilibili.com/video/BV1Ja411N7K5/) | 搞笑、恶搞 | `canyon_popup.1.body` → 125865769824<br>`canyon_popup.28.body` → 125815672272<br>`canyon_wall.9` → 127976907120<br>`echo_rock.1.0.body` → 125882532672<br>`echo_rock.1.1.body` → 125857169744<br>`echo_rock.1.2.body` → 125882112816 |
| [BV1FB4y1j7Ex](https://www.bilibili.com/video/BV1FB4y1j7Ex/) | 搞笑、抽象 | `canyon_popup.2.body` → 135451000976<br>`canyon_popup.29.body` → 134011060864<br>`canyon_wall.13` → 134385221936 |
| [BV1JT411V7Ni](https://www.bilibili.com/video/BV1JT411V7Ni/) | 搞笑、鬼畜 | `canyon_popup.3.body` → 118689127792 |
| [BV1dP4y127aw](https://www.bilibili.com/video/BV1dP4y127aw/) | 搞笑、沙雕、恶搞 | `canyon_popup.4.body` → 137342880560<br>`canyon_popup.27.body` → 137216156288<br>`canyon_wall.8` → 137547694992 |
| [BV1ie411g7vE](https://www.bilibili.com/video/BV1ie411g7vE/) | 我的世界、搞笑 | `canyon_popup.5.body` → 129482368848<br>`canyon_wall.10` → 131601832256<br>`canyon_deck.entry.0` → 135094658448<br>`canyon_deck.entry.1` → 135094668144 |
| [BV1Q541147mu](https://www.bilibili.com/video/BV1Q541147mu/) | 营销号、搞笑、音乐 | `canyon_popup.6.body` → 122127512576<br>`canyon_popup.26.body` → 121630215040<br>`canyon_deck.summary.title` → 131991947840<br>`canyon_deck.summary.body` → 133381087184 |
| [BV1iB4y1V7X8](https://www.bilibili.com/video/BV1iB4y1V7X8/) | 搞笑、搞笑配音、沙雕 | `canyon_popup.7.body` → 126699261264<br>`canyon_popup.22.body` → 128297993856<br>`canyon_wall.11` → 136136865296<br>`canyon_wall.24` → 127017552384 |
| [BV15E411j7id](https://www.bilibili.com/video/BV15E411j7id/) | 搞笑、恐怖、恶搞、沙雕 | `canyon_popup.8.body` → 2689496735<br>`canyon_wall.12` → 2785005444 |
| [BV1L3411w7pG](https://www.bilibili.com/video/BV1L3411w7pG/) | 我的世界、搞笑 | `canyon_popup.9.body` → 120220490960<br>`canyon_wall.1` → 118991380624<br>`canyon_wall.29` → 120949592224 |
| [BV1Ae4y1S7Mz](https://www.bilibili.com/video/BV1Ae4y1S7Mz/) | 抽象、搞笑、鬼畜、整活 | `canyon_popup.10.body` → 133600811728<br>`canyon_popup.25.body` → 133357060128<br>`canyon_wall.3` → 133467701984<br>`canyon_wall.15` → 133452718112<br>`canyon_wall.26` → 133349840224<br>`echo_rock.8.0.body` → 133556896304<br>`echo_rock.8.1.body` → 133515192096<br>`echo_rock.8.2.body` → 135469920848 |
| [BV1XU4y1r7hF](https://www.bilibili.com/video/BV1XU4y1r7hF/) | 我的世界、恐怖地图、搞笑、沙雕、鬼畜 | `canyon_popup.11.body` → 128353288416<br>`canyon_wall.28` → 128397338112 |
| [BV1Ve4y147D2](https://www.bilibili.com/video/BV1Ve4y147D2/) | 搞笑、表情包、鬼畜 | `canyon_popup.12.body` → 138388081088<br>`canyon_wall.5` → 138624684448<br>`echo_rock.2.0.body` → 137094133280<br>`echo_rock.2.1.body` → 135506280128<br>`echo_rock.2.2.body` → 135608379808 |
| [BV1Qe4y1s7Er](https://www.bilibili.com/video/BV1Qe4y1s7Er/) | 搞笑 | `canyon_popup.13.body` → 137622706496<br>`canyon_wall.4` → 137022817312<br>`canyon_wall.17` → 137262509440<br>`echo_rock.4.0.body` → 138386062208<br>`echo_rock.4.1.body` → 136865826768<br>`echo_rock.4.2.body` → 136852287424 |
| [BV1vv411873T](https://www.bilibili.com/video/BV1vv411873T/) | 搞笑、恐怖 | `canyon_popup.14.body` → 120356405184<br>`canyon_wall.6` → 4311662782<br>`canyon_wall.20` → 101130166480<br>`canyon_deck.ramp.0` → 124182464672<br>`canyon_deck.ramp.1` → 123305510736<br>`canyon_deck.ramp.2` → 113129373648 |
| [BV1g4411J7Pt](https://www.bilibili.com/video/BV1g4411J7Pt/) | 恶搞、搞笑、恐怖电影、恐怖 | `canyon_popup.15.body` → 2354217445<br>`canyon_wall.14` → 3652135446<br>`echo_rock.9.0.body` → 113493695840<br>`echo_rock.9.1.body` → 127865394416<br>`echo_rock.9.2.body` → 122269137360 |
| [BV1V24y1d7aF](https://www.bilibili.com/video/BV1V24y1d7aF/) | 搞笑 | `canyon_popup.16.body` → 132608196800 |
| [BV1qG411s7vm](https://www.bilibili.com/video/BV1qG411s7vm/) | 搞笑、鬼畜 | `canyon_popup.17.body` → 121939044000 |
| [BV1hd4y1q7A5](https://www.bilibili.com/video/BV1hd4y1q7A5/) | 交响乐、搞笑 | `canyon_popup.19.body` → 135116095328<br>`canyon_wall.21` → 137963024592<br>`echo_rock.7.0.body` → 136887468512<br>`echo_rock.7.1.body` → 136354680112<br>`echo_rock.7.2.body` → 134513492048 |
| [BV1eB4y1879T](https://www.bilibili.com/video/BV1eB4y1879T/) | 搞笑 | `canyon_popup.20.body` → 134637599264<br>`canyon_wall.25` → 137769579712 |
| [BV1q94y1D794](https://www.bilibili.com/video/BV1q94y1D794/) | 抽象 | `canyon_popup.21.body` → 126103729936<br>`canyon_wall.22` → 125675856400 |
| [BV1n4411W7CH](https://www.bilibili.com/video/BV1n4411W7CH/) | 搞笑、恐怖、抽象、惊悚、鬼畜调教、恶搞 | `canyon_popup.23.body` → 1735917833<br>`canyon_wall.0` → 1857685012 |
| [BV13t4y157KU](https://www.bilibili.com/video/BV13t4y157KU/) | 鬼畜调教、搞笑 | `canyon_popup.24.body` → 123091866336<br>`echo_rock.3.0.body` → 121974613296<br>`echo_rock.3.1.body` → 135041501072<br>`echo_rock.3.2.body` → 121961062256 |
| [BV11Z4y1e7VT](https://www.bilibili.com/video/BV11Z4y1e7VT/) | 搞笑、沙雕、鬼畜调教 | `canyon_wall.7` → 129706033328 |
| [BV1wS4y1s71S](https://www.bilibili.com/video/BV1wS4y1s71S/) | 我的世界、沙雕、搞笑、鬼畜 | `canyon_wall.16` → 128370507216<br>`echo_rock.5.0.body` → 127518152608<br>`echo_rock.5.1.body` → 127685154880<br>`echo_rock.5.2.body` → 128916148176 |
| [BV1Sa411b7A6](https://www.bilibili.com/video/BV1Sa411b7A6/) | 都市传说、恐怖、搞笑、鬼畜 | `canyon_wall.18` → 130453246880 |
| [BV1kt4y1C7c8](https://www.bilibili.com/video/BV1kt4y1C7c8/) | 搞笑、恶搞 | `canyon_wall.19` → 5033014345 |
| [BV164411Y7Vf](https://www.bilibili.com/video/BV164411Y7Vf/) | 我的世界、搞笑 | `canyon_wall.23` → 4240915879 |
| [BV1yz4y1R7Gt](https://www.bilibili.com/video/BV1yz4y1R7Gt/) | 搞笑、鬼畜 | `canyon_wall.27` → 3006949661 |
| [BV1me4y1t7Ch](https://www.bilibili.com/video/BV1me4y1t7Ch/) | 恐怖游戏、搞笑 | `echo_rock.6.0.body` → 131457456368<br>`echo_rock.6.1.body` → 132769386544<br>`echo_rock.6.2.body` → 131259231152 |
