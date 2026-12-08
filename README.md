<p align="center">
  <img src=".github/assets/cloudxmc.png" width="112" alt="CloudXmc">
</p>

<h1 align="center">CloudGrowthLantern</h1>

<p align="center"><strong>CloudGrowthLantern 生长灯笼玩法插件与 CraftEngine 内容包。</strong></p>

<p align="center">
  <img src=".github/assets/cloudxmc-project.svg" alt="服务端插件">
  <img src=".github/assets/cloudxmc-status.svg" alt="源码迁移">
</p>

<p align="center">
  <a href="https://github.com/CloudXmc">组织首页</a> ·
  <a href="docs/organization/MIGRATION.md">来源与整理记录</a> ·
  <a href="docs/organization/CONTRIBUTING.zh-CN.md">参与贡献</a>
</p>

---

作者 xWtree · https://github.com/CloudXmc

目标：Folia/Paper 1.21.11、CraftEngine 26.9.2、Java 21 字节码。森罗作物需要 KaleidoscopeCookeryPlugin 及对应 CE 资源。未启动真实服务器验收。

## 本版修正

将旧家具方案改为 CE 自定义灯笼方块。原版灯笼模型、地面/悬挂形状作为基准，支撑判断与含水交互由 CE 方块行为处理，支撑失效后的掉落由 CE 方块 loot 处理。Java 只登记范围和追加生长，不另发拆除掉落。它是 CE 自定义方块，并非直接修改所有 minecraft:lantern；普通灯笼贴图不受本包修改。

深紫灯框、浅紫灯芯，保留原版三帧灯芯动画，没有外置晶簇或底座。背包、快捷栏、展示框使用紫色原版平面图标，手持和掉落物使用三维模型。资源加载、实体方块渲染、碰撞、支撑失效和含水效果仍需实机核验，编译和网页预览不能证明这些行为已在游戏中通过。

为同时保留原版灯笼碰撞且不修改全服普通灯笼，CE 在该自定义方块上覆盖略微放大的紫色模型。客户端剔除覆盖模型时可能露出原版载体；挂环边缘、远处剔除与重面闪烁需要实际客户端检查。

## 安装与旧版升级

1. 新装时将 `CloudGrowthLantern-1.2.0.jar` 放进服务器 `plugins/`。
2. 将 `cloudx-growth-lantern-ce-1.2.0.zip` 内的 `cloudx_growth_lantern` 放到 `plugins/CraftEngine/resources/`。这是 CE 内容包，不能直接当客户端资源包安装。
3. 用服务器现有 CE 流程加载配置、重新生成并分发客户端资源包，随后重启服务器。
4. `/growthlantern give 1` 领取，或使用工作台合成：四角铜锭、四边紫水晶碎片、中间原版灯笼，产出一个。

从 1.0.x/1.1.x 升级：先备份世界和 CE 资源，在旧版仍加载时正常拆下原先放置的家具灯笼，再停服替换 JAR 和整个同名 CE 内容包目录。不要混装旧包；旧家具不会自动变成新方块。物品 ID 仍为 `cloudx:growth_lantern`，回收物品可在新包加载后重新放置。新索引使用 `block-lanterns.yml`，不要将旧 `lanterns.yml` 复制过来。

## 范围与速度

蓝色圆环表示水平半径 3 格，范围按作物方块中心判断；灯笼所在层上下各 3 层，整体为圆柱。多个灯笼覆盖不叠加。粒子默认每秒刷新，可调高度、点数、间隔及开关。

`growth.speed` 为 1～10 档，默认 10；1 档不追加，N 档在一次正常生长后最多提供 N−1 次原生骨粉机会，每次按 `growth.bonus-chance` 独立抽取，默认 35%。10 档表示最多 9 次追加机会，不能称为精确 10 倍自然生长。成熟、失去覆盖、骨粉失败或保护插件取消生长后终止；自身追加不递归。外部骨粉也可能触发一轮追加。不消耗骨粉，不自动收割。

原版默认白名单：小麦、胡萝卜、马铃薯、甜菜根、可可、甜浆果、火把花、瓶子草、西瓜茎、南瓜茎。森罗默认：番茄、生菜、辣椒、水稻。青/红辣椒是同一种作物的不同收获；水稻仅处理底段，通过厨房插件的骨粉逻辑同步整株。甘蔗、仙人掌、下界疣、树木、竹子、机器等不在当前支持范围；仅添加材质名不能让不支持骨粉的方块获得加速。

不强制加载区块。玩家拆除下一 tick 复核，物理破坏等最多 10 tick 由所属 Region 心跳发现；跨 Region 范围快照存在该短暂失效窗口。区块卸载取消任务，重新加载按已知坐标恢复。异常停电可能损失最后两秒索引，缺失索引的实际方块需重新放置登记。

## 管理与存档

- `/growthlantern give [1~64]`：给自己物品，背包空间不足不发放。
- `/growthlantern reload`：异步重载配置和消息，刷新索引。
- `/growthlantern help`：帮助；别名 `/cgl`；配套 Tab 补全。
- `growthlantern.admin`：管理权限，默认 OP。普通放置、合成不要求该权限。

配置和消息自动生成，使用中文注释与 MiniMessage。已有配置不会覆盖；可手动加入 `growth.speed: 10`，缺少也按 10。`lantern.max-active` 仍默认 1024，上限 4096，是数量保护，与生长速度 10 档无关。

`block-lanterns.yml` 只记录方块坐标；同名 `.lock` 文件防止新旧实例同时写入，不要删除。关服排空最后快照，Region 不等待磁盘；正常 JVM 退出另有最多 10 秒保存屏障。磁盘故障、强制杀进程不保证保存成功。正常安装升级使用整服重启，不在运行中替换文件。

## 验证与构建

静态审查记录见 `REVIEW.md`；真实服务器待验收：CE 配置加载、客户端资源包、地面/悬挂碰撞、支撑失效恰好掉一个自定义物品、创造模式、含水桶交互、水流和爆炸、保护插件取消、作物加速与水稻整株、跨 Region、卸载/重启/重载。网页是模型预览，非游戏截图。

依赖均 compileOnly，不打入成品；MiniMessage 与调度 API 由目标服务器提供，CE API 由 CraftEngine 提供。没有为此修改或部署现有测试服。当前无经济或占位符功能，仅保留 Vault/PlaceholderAPI 软依赖声明。

使用 Java 21 以上执行 `gradlew.bat build`；合法取得的 CraftEngine 26.9.2 JAR 放在 `lib/craft-engine-26.9.2.jar`。源码包不包含第三方 JAR，Gradle 解析其他编译依赖。
