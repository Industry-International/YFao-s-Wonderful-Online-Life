---
name: comment-style-pack
description: 为 YFao's Wonderful Online Life 编写、翻译或审查自定义结构评论风格包。适用于 pack.json、双语评论 JSON、评论槽位和服务端选包规则。
---

# 评论风格包规范

本文定义评论风格包格式第 1 版。联机加载和同步属于设计约定，当前示例供编写和评审使用。

## 编写风格包

1. 从 [完整示例](assets/old_forum/) 复制整个包目录，改成新的包 ID。ID 由小写英文字母、数字和下划线组成，`default` 保留给模组内置包。目录名就是 ID。
2. 编辑包根目录的 [pack.json](assets/old_forum/pack.json)。`format_version` 为整数 `1`，`name` 为显示名，`default_language` 为默认语言，`description` 可选。默认语言须有对应文件。
3. 在 `comments/` 下按语言写 UTF-8 JSON，例如 [zh_cn.json](assets/old_forum/comments/zh_cn.json) 和 [en_us.json](assets/old_forum/comments/en_us.json)。每种语言一份文件，根节点是评论组对象。
4. 按下表填入要替换的组。允许省略整组。填写某组时，保留全部槽位及数组顺序。标题、昵称和正文使用非空纯文本。两种语言在相同槽位表达对应内容。

| 评论组 | 第 1 版结构 |
| --- | --- |
| `canyon_wall` | 30 条短评字符串 |
| `canyon_popup` | 30 个对象，每个有 `name` 和 `body` |
| `echo_rock` | 10 段对话，每段是 3 层回复组成的数组，每层有 `title` 和 `body` |
| `canyon_deck` | `summary` 有 `title` 和 `body`。`entry`、`ridge`、`ramp` 分别是 2、3、3 条字符串 |

数组从零开始索引。`echo_rock[0][1]` 对应第一段对话的第二层。回声岩每段按游戏里的楼层顺序填写。发布前核对 JSON 键是否重复、字段是否拼对、类型和数量是否准确，以及默认语言文件是否齐全。错误位置应能定位到具体文件和字段，例如 `comments/zh_cn.json → echo_rock[0][1].body`。

## 服务端安装与交付约定

配置路径是 `config/yfaos_wonderful_online_life/style.toml`。包目录放在同级 `style_packs/` 中，安装时复制整份 `old_forum/`。

```toml
active_style_pack = "old_forum"
comment_language = "zh_cn"
```

服务端按配置选择一套文案。省略 `comment_language` 时采用包的默认语言，明确指定时要求对应语言文件存在。缺省评论组用同语言的内置组补齐。组内槽位缺失、字段无效或找不到同语言的内置组时，服务端报告错误并保留上次有效版本。首次启动加载失败时使用内置默认包并记录实际语言。

保存配置或启用包后，服务端按整套文案校验并热切换，将带版本号的完整文案发给在线及随后加入的玩家。客户端收齐后整体替换，同一槽位向所有玩家显示相同文案。浮窗仍按各玩家的时机触发。
