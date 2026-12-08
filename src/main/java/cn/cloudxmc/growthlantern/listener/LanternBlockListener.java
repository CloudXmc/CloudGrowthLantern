package cn.cloudxmc.growthlantern.listener;

import cn.cloudxmc.growthlantern.config.MessageManager;
import cn.cloudxmc.growthlantern.config.PluginSettings;
import cn.cloudxmc.growthlantern.manager.LanternRegistry;
import cn.cloudxmc.growthlantern.util.SchedulerUtil;
import net.momirealms.craftengine.bukkit.api.event.CustomBlockPlaceEvent;
import net.momirealms.craftengine.bukkit.api.event.CustomBlockBreakEvent;
import net.momirealms.craftengine.bukkit.api.event.CraftEngineReloadEvent;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.ChunkUnloadEvent;

/** CE 负责方块放置/支撑/掉落；只管理加速索引，不额外发放拆除物品。 */
public final class LanternBlockListener implements Listener {
    private final PluginSettings config;
    private final MessageManager messages;
    private final LanternRegistry registry;
    private final SchedulerUtil scheduler;
    public LanternBlockListener(PluginSettings config, MessageManager messages, LanternRegistry registry, SchedulerUtil scheduler) {
        this.config = config; this.messages = messages; this.registry = registry; this.scheduler = scheduler;
    }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void limit(CustomBlockPlaceEvent event) {
        if (!event.customBlock().id().toString().equals(config.current().lanternId())) return;
        var location = event.location();
        var ticket = registry.reserve(location);
        if (ticket == null) {
            event.setCancelled(true);
            var player = event.player();
            scheduler.entity(player, () -> messages.send(player, "lantern-limit"));
        } else {
            // 取消/异常都有过期清理；令牌比较避免旧任务删除后一次放置的预占。
            scheduler.region(location, () -> registry.cancelReservation(location, ticket), 4);
        }
    }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void placed(CustomBlockPlaceEvent event) {
        if (!event.customBlock().id().toString().equals(config.current().lanternId())) return;
        var location = event.location();
        var ticket = registry.reservation(location);
        scheduler.region(location, () -> registry.confirm(location, ticket));
    }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void broken(CustomBlockBreakEvent event) {
        if (!event.customBlock().id().toString().equals(config.current().lanternId())) return;
        var location = event.location();
        // 下一 tick 检查实际结果，不因最终取消破坏而误删索引。
        scheduler.region(location, () -> registry.observe(location));
    }
    @EventHandler(priority = EventPriority.MONITOR)
    public void chunkLoaded(ChunkLoadEvent event) {
        var chunk = event.getChunk();
        if (registry.mayRestore(event.getWorld().getUID(), chunk.getX(), chunk.getZ()))
            registry.restoreChunk(event.getWorld(), chunk.getX(), chunk.getZ());
    }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void chunkUnloaded(ChunkUnloadEvent event) {
        var chunk = event.getChunk();
        registry.unloadChunk(event.getWorld(), chunk.getX(), chunk.getZ());
    }
    @EventHandler(priority = EventPriority.MONITOR)
    public void reloaded(CraftEngineReloadEvent event) { registry.refresh(); }
}
