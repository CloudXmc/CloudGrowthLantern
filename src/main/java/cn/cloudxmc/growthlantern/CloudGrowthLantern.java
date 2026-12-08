package cn.cloudxmc.growthlantern;

import cn.cloudxmc.growthlantern.api.LanternBlockAdapter;
import cn.cloudxmc.growthlantern.command.LanternCommand;
import cn.cloudxmc.growthlantern.command.LanternCompleter;
import cn.cloudxmc.growthlantern.config.LanternStore;
import cn.cloudxmc.growthlantern.config.MessageManager;
import cn.cloudxmc.growthlantern.config.PluginSettings;
import cn.cloudxmc.growthlantern.listener.LanternBlockListener;
import cn.cloudxmc.growthlantern.listener.GrowthListener;
import cn.cloudxmc.growthlantern.manager.LanternRegistry;
import cn.cloudxmc.growthlantern.util.SchedulerUtil;
import org.bukkit.Bukkit;
import org.bukkit.event.HandlerList;
import org.bukkit.plugin.java.JavaPlugin;

public final class CloudGrowthLantern extends JavaPlugin {
    private SchedulerUtil scheduler;
    private LanternRegistry registry;
    @Override public void onEnable() {
        scheduler = new SchedulerUtil(this);
        MessageManager messages = new MessageManager(this);
        try {
            messages.reload();
            var dependency = Bukkit.getPluginManager().getPlugin("CraftEngine");
            if (dependency == null || !dependency.isEnabled()) {
                Bukkit.getConsoleSender().sendMessage(messages.text("missing-dependency"));
                Bukkit.getPluginManager().disablePlugin(this); return;
            }
            initialize(messages);
        } catch (Exception | LinkageError error) {
            getLogger().severe("加速灯笼未能启用，请检查配置与 CraftEngine 版本：" + error.getMessage());
            Bukkit.getPluginManager().disablePlugin(this);
        }
    }
    private void initialize(MessageManager messages) throws Exception {
        PluginSettings config = new PluginSettings(this);
        config.reload();
        LanternBlockAdapter furniture = new LanternBlockAdapter();
        LanternStore store = new LanternStore(getDataFolder().toPath().resolve("block-lanterns.yml"), getLogger(), scheduler);
        var saved = store.load();
        registry = new LanternRegistry(config, scheduler, furniture, store);
        // 先导入旧坐标；后续初始化失败时 onDisable 也不会用空索引覆盖存档。
        registry.start(saved);
        Bukkit.getPluginManager().registerEvents(new LanternBlockListener(config, messages, registry, scheduler), this);
        Bukkit.getPluginManager().registerEvents(new GrowthListener(config, registry, scheduler), this);
        var command = java.util.Objects.requireNonNull(getCommand("growthlantern"));
        command.setExecutor(new LanternCommand(config, messages, registry, furniture, scheduler));
        command.setTabCompleter(new LanternCompleter());
    }
    @Override public void onDisable() {
        HandlerList.unregisterAll(this);
        if (registry != null) { registry.close(); registry = null; }
        if (scheduler != null) { scheduler.close(); scheduler = null; }
    }
}
