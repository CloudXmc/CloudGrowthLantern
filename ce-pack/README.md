# 紫色加速灯笼 CE 内容包 1.2.0

作者 xWtree · https://github.com/CloudXmc

目标 Minecraft/Folia 1.21.11、CraftEngine 26.9.2。主物品与方块 ID 均为 cloudx:growth_lantern。安装必须配套 1.2.0 Java 插件；该版本已完成方块识别、索引与监听器整合并构建通过。

## 变更前链路与范围

| 分类 | 入口及调用链 | 执行上下文、边界与生命周期 | 处理 |
| --- | --- | --- | --- |
| must_fix | 原 furniture_item → 家具展示实体/interaction；没有灯笼方块支撑检测 | 由 CE 管理家具；外观实体不能提供原版实体碰撞、支撑失效更新 | 改 block_item → CE 自定义方块 → hangable_block；不再注册家具 |
| must_fix | 放置 → hanging 属性 → 对应 lantern 外观状态 → BukkitBlockShape | 方块更新在真实 owner；内容包不新增调度、共享缓存或 Java 跨区访问 | 四种 hanging/waterlogged 组合逐一绑定 lantern 状态，不用 barrier |
| must_fix | 支撑邻居更新 → HangableBlockBehavior.updateShape → 空气 → 方块掉落流程 → CE loot | CE/核心处理更新与战利品；不额外生成物品，避免重复掉落 | 单池单条目自定义物品；实际失支撑掉落仍需 Folia 1.21.11 验收 |
| must_fix | 放置/水桶 → waterlogged 属性 → CE 自动 WaterloggedBlockBehavior → fluid_state | CE 26.9.2 自动加入行为；没有独立注册的 waterlogged_block 类型 | 声明布尔属性，湿状态显式 fluid_state: water；不写不存在的行为 |
| suggested_fix | 客户端 lantern 载体 + 紫色 entity_renderer 同屏渲染 | 渲染元素生命周期归 CE 方块系统，卸载/破坏后由 CE 清理 | 保留原版资源；覆盖模型微放大并给原版零厚度挂环增加极薄厚度，降低重面闪烁 |
| defer | 世界内旧版家具 → 新版 CE 灯笼方块 | 旧家具仍是实体，不能当作新方块读取 | 1.2.0 Java 已使用方块识别与索引；历史家具不会自动转换，升级时须单独处理 |
| uncertain | CE 第三方调度、核心邻居更新、领地取消、水桶和重载链路 | 静态配置不证明第三方内部满足 Folia 八项规则 | 保留实机验收缺口，不宣称服务器通过 |

## 原版与 CE 的区别

这是 CE 自定义方块：碰撞/选中形状取自对应原版 lantern 状态，放置与支撑生存由 CE 的 hangable_block 复现，含水由 CE 自动组合行为处理。服务端内部方块身份不是原版 LanternBlock，不能称为“原版本体只换贴图”。

客户端载体仍显示普通灯笼，独立紫色覆盖模型附着在自定义方块位置；不替换 minecraft 的灯笼纹理或 blockstates，也不使用 transparent: true 清空原版灯笼。普通灯笼不会因此整体变紫或消失。覆盖法的边缘、透明挂环及远距离观感仍须真实客户端检查；CE 剔除覆盖模型时可能露出原版载体。

## 外观与物品

保留地面、吊挂两个原版轮廓 3D 模型及各自十个 display 上下文；GUI/快捷栏、展示框使用紫色二维图标。深紫框、浅紫灯芯，保留三帧动画，没有新增底座或晶簇。

方块渲染使用独立的 ground_overlay / ceiling_overlay 物品及模型，只能显示，不能放置、合成或掉落；地面、吊挂均掉落主物品。覆盖模型只对原版零厚度挂环增加 0.02 模型单位的厚度，另使用 1.01 倍渲染比例；这不修改服务器碰撞。标准手持/掉落 3D 模型保持原样。

## 安装与迁移

将本目录作为 cloudx_growth_lantern 放到 plugins/CraftEngine/resources/，替换同名旧内容目录，再按服主既有流程重载 CE 并生成、分发资源包。新配置无 default 模板依赖。

安装必须配套 1.2.0 Java 插件，使用其 LanternBlockAdapter、LanternRegistry 和方块监听器识别本包方块，不能搭配旧版家具插件。世界里旧版家具不自动转换，不能把旧实体坐标直接当成新方块。目录内已有的 1.0.0 ZIP 是历史家具成品，不是本次 1.2.0 交付。

配方维持 1 个原版灯笼、4 个紫水晶碎片、4 个铜锭，产出 1 个加速灯笼；蓝圈、作物加速及速度上限由 Java 负责，本次内容包不实现速度参数。

## 已核对的契约与证据

以下路径相对于项目工作区；真实 growth-lantern/lib/craft-engine-26.9.2.jar 的 javap 结果作为版本契约权威，本地源码用于定位：

- bukkit/.../block/behavior/BukkitBlockBehaviors.java：注册 hangable_block；真实 JAR 存在相同注册字段及行为类。
- bukkit/.../block/behavior/HangableBlockBehavior.java：updateStateForPlacement 选择上下朝向，canSurvive 检查支撑面的中心，updateShape 失支撑返回空气；真实 JAR 已核对相应调用。
- bukkit/.../block/BukkitBlockManager.java：createBlockBehavior 遇到 waterlogged 布尔属性自动追加 WaterloggedBlockBehavior；applyPlatformSettings 用 visualBlockState 构造 BukkitBlockShape，真实 JAR 已核对。
- bukkit/.../block/BukkitBlockShape.java：getShape/getCollisionShape 委托原版载体；support_shape 只控制支撑形状，不能拿它替代实体碰撞。
- core/.../block/AbstractBlockManager.java：states.appearances 的 state 决定外观与基础形状；variant 使用 appearance 及 settings，没有另一个可随意填写的 shape 字段。
- bukkit/.../block/entity/renderer/constant/ItemDisplayBlockEntityElementConfig.java：支持 item、scale、position、display_transform；默认 NONE、方块中心，渲染不等于家具。
- core/.../block/setting/BlockSettingsModifiers.java：支持 fluid_state，water 表示源水；四种状态分开声明，避免干湿混用。
- bukkit/.../plugin/injector/BlockStateGenerator.java：GetDropsInterceptor 调用 state.getDrops 接入核心掉落列表。失支撑返回 AIR 后由原生 updateOrDestroy 调用此链路；本配置不增加第二条掉落链路。具体物理更新、游戏规则与取消事件语义仍须实机确认。

## 本次静态检查结果

- SnakeYAML 2.4 的 SafeConstructor 解析两份 YAML，禁止重复键；主物品 block_item、hangable_block、四状态载体与流体设置、覆盖物品引用、单次自定义掉落均通过检查。
- 五份模型 JSON 可解析；两个原有三维物品模型各保留十个 display 上下文；两个覆盖模型继承原模型，各四个 elements，只有零厚度面增厚到 0.02 模型单位，原 UV/面定义保持一致。
- 背包图标为 16×16；方块纹理为 16×48 三帧，同名动画元数据可解析；没有新增 assets/minecraft 全局覆盖。
- 真实 26.9.2 JAR 的 javap 核对了 HangableBlockBehavior 支撑/含水更新、BukkitBlockManager 自动含水与形状委托、展示元素的 scale/position/display_transform，以及 PushReaction.POPPED 注册契约。

以上是配置和资源静态检查，不是项目构建、游戏截图或服务器运行验收。

## 三轮静态复核与验收边界

1. 功能与范围：主物品 ID、配方、紫色材质、标准物品展示上下文保留。家具配置移除，新增 CE 方块配置与仅渲染用物品。
2. Folia/性能：内容包不新增线程、调度、集合、跨区读写；没有自定义计时器、interaction 或 furniture。CE 内部 Folia 实现不由本配置担保。
3. 生命周期：方块覆盖元素归 CE 管理，无独立实体注册表或额外掉落任务；旧家具不自动转换，升级时须清理历史实例。

配套 Java 1.2.0 已构建通过，尚未完成真实服务器验收。需在 Folia 1.21.11 + CE 26.9.2 实测：四状态放置；实体阻挡/选中箱；上下支撑打掉后只掉一个自定义灯笼；水桶含水/取水；创造与生存挖掘；爆炸与活塞；领地取消；区块卸载、重启及 CE 重载；普通灯笼外观不变；覆盖模型无闪烁或橙色边缘。这些项目没有被静态审查或构建结果代替。
