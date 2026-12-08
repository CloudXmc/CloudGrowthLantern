package cn.cloudxmc.growthlantern.listener;

import cn.cloudxmc.growthlantern.api.CropAdapter;
import cn.cloudxmc.growthlantern.config.PluginSettings;
import cn.cloudxmc.growthlantern.manager.LanternRegistry;
import cn.cloudxmc.growthlantern.util.SchedulerUtil;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.property.IntegerProperty;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Ageable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockGrowEvent;

import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Folia 1.21.11：生长事件 owner → 坐标及新状态快照 → 至少下一 tick 的同 Region 骨粉。
 * must_fix：不在 MONITOR 改事件；不跨 Region 读取灯笼实体；不把事件或 Block 留给任务。
 * 任务生命周期由 SchedulerUtil 统一管理，本类无缓存；骨粉递归标记在 finally 清除。
 * uncertain：事件没有生长来源字段，外部骨粉也可能触发一轮追加，不能称为仅自然生长。
 */
public final class GrowthListener implements Listener {
    private final PluginSettings config;
    private final LanternRegistry lanterns;
    private final SchedulerUtil scheduler;
    private final CropAdapter crops = new CropAdapter();
    private final ThreadLocal<Boolean> applyingBonus = new ThreadLocal<>();

    public GrowthListener(PluginSettings config, LanternRegistry lanterns,
                          SchedulerUtil scheduler) {
        this.config = config;
        this.lanterns = lanterns;
        this.scheduler = scheduler;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockGrow(BlockGrowEvent event) {
        if (Boolean.TRUE.equals(applyingBonus.get())) {
            return;
        }
        // 普通事件的 get() 也会建立空 ThreadLocal 条目，立即清理，避免留在 Region 线程上。
        applyingBonus.remove();
        if (event.isAsynchronous()) {
            return;
        }

        Location location = event.getBlock().getLocation();
        if (!scheduler.isOwner(location)) {
            return;
        }
        UUID worldId = location.getWorld().getUID();
        if (!covers(worldId, location)) {
            return;
        }

        var settings = config.current();
        double chance = settings.bonusChance();
        if (settings.speed() <= 1 || !Double.isFinite(chance) || chance <= 0.0) {
            return;
        }
        // 事件触发时，世界方块可能尚未写入新年龄，必须保存 event 新状态的独立副本。
        BlockData expected = event.getNewState().getBlockData().clone();
        if (!crops.canAccelerate(expected, settings.vanillaCrops(), settings.customCrops())
                || !hasGrown(event.getBlock().getBlockData(), expected)) {
            return;
        }

        // 仅传位置与 BlockData 副本，不保留 event、BlockState 或 Block。
        scheduler.region(location, () -> applyBonus(worldId, location, expected, settings.speed() - 1));
    }

    private void applyBonus(UUID worldId, Location location, BlockData expected, int maxAttempts) {
        if (!scheduler.isOwner(location)) {
            return;
        }
        // 世界已卸载、同名世界被重建或区块已卸载时直接终止，不为加速强制加载。
        World world = Bukkit.getWorld(worldId);
        if (world == null || world != location.getWorld()
                || !world.isChunkLoaded(location.getBlockX() >> 4, location.getBlockZ() >> 4)
                || !covers(worldId, location)) {
            return;
        }

        applyingBonus.set(Boolean.TRUE);
        try {
            // 单次事件只调度一次；有界循环最多 9 次，不递归、不手工修改年龄。
            for (int attempt = 0; attempt < Math.min(9, maxAttempts); attempt++) {
                if (!scheduler.isOwner(location)
                        || !world.isChunkLoaded(location.getBlockX() >> 4, location.getBlockZ() >> 4)
                        || !covers(worldId, location)) {
                    return;
                }
                var settings = config.current();
                double chance = settings.bonusChance();
                // 重载调低档位立即生效，调高则不扩大已经排队的这一轮。
                if (attempt >= settings.speed() - 1 || !Double.isFinite(chance) || chance <= 0.0) {
                    return;
                }
                Block block = world.getBlockAt(location.getBlockX(), location.getBlockY(), location.getBlockZ());
                BlockData current = block.getBlockData();
                // 精确比较全部状态，避免收获、替换、含水变化或其他生长使用过期奖励。
                if (!current.equals(expected)
                        || !crops.canAccelerate(current, settings.vanillaCrops(), settings.customCrops())) {
                    return;
                }
                if (ThreadLocalRandom.current().nextDouble() >= Math.min(1.0, chance)) {
                    continue;
                }
                // 森罗水稻整株同步交给厨房插件；返回 true 不代表保护插件允许了实际生长。
                if (!block.applyBoneMeal(BlockFace.UP)
                        || !scheduler.isOwner(location)
                        || !world.isChunkLoaded(location.getBlockX() >> 4, location.getBlockZ() >> 4)
                        || !covers(worldId, location)) {
                    return;
                }
                BlockData grown = block.getBlockData();
                if (!hasGrown(current, grown)) {
                    return;
                }
                expected = grown.clone();
            }
        } finally {
            applyingBonus.remove();
        }
    }

    /** 只读取年龄判断真实推进；骨粉取消、无变化或换成其他作物时不继续追加。 */
    private boolean hasGrown(BlockData before, BlockData after) {
        ImmutableBlockState customBefore = CraftEngineBlocks.getCustomBlockState(before);
        ImmutableBlockState customAfter = CraftEngineBlocks.getCustomBlockState(after);
        if (customBefore != null || customAfter != null) {
            if (customBefore == null || customAfter == null
                    || !customBefore.owner().value().id().equals(customAfter.owner().value().id())) {
                return false;
            }
            var property = customBefore.owner().value().getProperty("age");
            return property instanceof IntegerProperty age
                    && customBefore.contains(age) && customAfter.contains(age)
                    && customAfter.get(age) > customBefore.get(age);
        }
        return before.getMaterial() == after.getMaterial()
                && before instanceof Ageable oldAge && after instanceof Ageable newAge
                && newAge.getAge() > oldAge.getAge();
    }

    private boolean covers(UUID worldId, Location location) {
        return lanterns.covers(worldId, location.getBlockX(), location.getBlockY(), location.getBlockZ());
    }
}
