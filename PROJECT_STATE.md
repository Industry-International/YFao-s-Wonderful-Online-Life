# YFao's Wonderful Online Life 项目交接

记录编号：`WOL-20261217-3190842` · 更新时间：2026-12-17T18:46:35+08:00（本机时间）

项目根目录（本机）：`E:\MOD\YFaos Wonderful Online Life`。下文相对路径均以项目根目录为准。

## 保存时的状态

本次仅保存进度。上一阶段目标是拆分设计与开发文档、明确一次只做一个目标，并让本地默认推送指向主分支。验收依据是两份文档及表单引用一致、合并提交与远端一致、推送预演指向正确。以上检查已通过。下一项开发目标尚未指派。

- [PR #6](https://github.com/Industry-International/YFao-s-Wonderful-Online-Life/pull/6) 已合并。本地 `main`、`origin/main` 与本次查询的远端主分支均为 `3190842626c9232f4b2f9175f1a167614c5b302a`。已包含文档拆分提交 `0543b00` 和团队任务索引指引。
- 写入前工作区干净；本次只新增本地未跟踪的 `PROJECT_STATE.md`。换机或重新克隆时需另行携带此文件。当前没有待交接的后台进程。保存时仓库没有开放的 Issue 或 PR。
- 先前已核对 Markdown 渲染、相对链接、任务表单 YAML 和 `git diff --check`；PR 的 Gitignore 检查通过。此阶段是文档与协作流程变更，未验证模组编译、打包、客户端或专用服务端。

## 已确认的决定与资料

- [开发与团队协作协议](AGENTS.md) 管理开发范围、任务认领、Git 评审与验收。每轮只交付一个独立可验收的结果；必要的代码、资源和测试可以一起完成。其他目标另列待办，验证并汇报后等待下一次指派。
- [模组设计概念](docs/DESIGN.md) 管理玩法、选梗标准、创意设计卡和试玩目标，取代之前将设计写在开发协议中的安排。用户选择一本正经的荒诞冒险；首批「评论区考古」包含歪楼、杠精和楼主，属于设计储备。[模组入口](src/main/java/org/yfao/wol.java) 仍是示例注册，尚未实现上述玩法。
- [任务表单](.github/ISSUE_TEMPLATE/task.yml) 与 [PR 模板](.github/pull_request_template.md) 已同步单目标要求。新任务从最新主分支开独立分支，提交、推送、创建 PR 分别依照明确指令执行，合并前由非作者团队成员评审。
- 用户选定默认推送主分支。本机仓库的 `remote.pushDefault=origin`、`remote.origin.push=refs/heads/main:refs/heads/main` 已用 `git push --dry-run --porcelain` 验证。即使位于开发分支，裸 `git push` 也只推送本地 main；获准推送当前任务分支时明确指定 `git push origin HEAD`。该设置只在本机生效。
- [版本配置](gradle.properties) 和 [构建脚本](build.gradle)：Minecraft 1.21.1、NeoForge 21.1.268、Java 21，Mod ID 为 `yfaos_wonderful_online_life`。Parchment 配置为 1.21.11，与目标版本不同，兼容性未验证。涉及映射时先核实，版本调整单独讨论。

## 恢复第一步

1. 在上述目录核对本记录编号，查看 [讨论 #4「任务分发」](https://github.com/Industry-International/YFao-s-Wonderful-Online-Life/discussions/4) 的索引与相关评论，再运行 `git status --short --branch`、`git rev-parse HEAD`、`git ls-remote origin refs/heads/main`。核对文档、最新任务归属、分支与提交变化；有差异时先列出，保留现有工作。
2. 恢复核验的完成标准：能指出当前分支、与快照的差异、有效协议与设计文档，并明确是否已有用户指定的单一目标。若尚未指派，等待用户选择。
3. **候选，未认领：** 讨论 #4 的「实现顶帖砖与载人上升机制」保存时为待认领。若用户选择该任务，先复核认领状态。只验证右键让砖与乘客上升三格、上方受阻和重复触发时状态一致、联机队友能触发且各端同步。歪楼遗迹与首领另行立项。
