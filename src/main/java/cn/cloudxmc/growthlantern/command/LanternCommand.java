package cn.cloudxmc.growthlantern.command;

import cn.cloudxmc.growthlantern.api.LanternBlockAdapter;
import cn.cloudxmc.growthlantern.config.MessageManager;
import cn.cloudxmc.growthlantern.config.PluginSettings;
import cn.cloudxmc.growthlantern.manager.LanternRegistry;
import cn.cloudxmc.growthlantern.util.CommandAccess;
import cn.cloudxmc.growthlantern.util.SchedulerUtil;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.inventory.ItemStack;

public final class LanternCommand implements CommandExecutor {
    private final PluginSettings config;
    private final MessageManager messages;
    private final LanternRegistry registry;
    private final LanternBlockAdapter furniture;
    private final SchedulerUtil scheduler;
    private final CommandAccess access;
    private final java.util.concurrent.atomic.AtomicBoolean reloading = new java.util.concurrent.atomic.AtomicBoolean();
    public LanternCommand(PluginSettings config, MessageManager messages, LanternRegistry registry, LanternBlockAdapter furniture, SchedulerUtil scheduler) {
        this.config = config; this.messages = messages; this.registry = registry; this.furniture = furniture; this.scheduler = scheduler;
        this.access = new CommandAccess(messages);
    }
    @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!access.admin(sender)) return true;
        String sub = args.length == 0 ? "help" : args[0].toLowerCase(java.util.Locale.ROOT);
        switch (sub) {
            case "give" -> {
                var player = access.player(sender);
                if (player == null) return true;
                int amount;
                try { amount = args.length == 1 ? 1 : Integer.parseInt(args[1]); }
                catch (NumberFormatException error) { messages.send(sender, "invalid-amount"); return true; }
                if (amount < 1 || amount > 64 || args.length > 2) { messages.send(sender, "invalid-amount"); return true; }
                scheduler.entity(player, () -> give(player, amount));
            }
            case "reload" -> reload(sender);
            default -> messages.help(sender);
        }
        return true;
    }
    private void reload(CommandSender sender) {
        if (!reloading.compareAndSet(false, true)) { messages.send(sender, "reload-busy"); return; }
        try {
            scheduler.fileIO(() -> {
                String result;
                try { config.reload(); messages.reload(); registry.refresh(); result = "reloaded"; }
                catch (Exception error) { result = "reload-failed"; }
                finally { reloading.set(false); }
                String key = result;
                if (sender instanceof org.bukkit.entity.Player player) scheduler.entity(player, () -> messages.send(player, key));
                else scheduler.global(() -> messages.send(sender, key));
            });
        } catch (java.util.concurrent.RejectedExecutionException error) {
            reloading.set(false); messages.send(sender, "reload-busy");
        }
    }
    private void give(org.bukkit.entity.Player player, int amount) {
        if (!player.isOnline() || !access.admin(player)) return;
        ItemStack item = furniture.item(config.current().lanternId(), player);
        if (item == null) { messages.send(player, "missing-item"); return; }
        // 先在本实体 owner 中拟定完整新背包，空间不足不改任何槽位。
        ItemStack[] storage = player.getInventory().getStorageContents();
        int remaining = amount;
        for (int i = 0; i < storage.length; i++) {
            ItemStack existing = storage[i];
            if (existing == null || existing.getType().isAir()) continue;
            if (!existing.isSimilar(item)) continue;
            int room = Math.max(0, Math.min(item.getMaxStackSize(), player.getInventory().getMaxStackSize()) - existing.getAmount());
            int add = Math.min(remaining, room);
            if (add > 0) { storage[i] = existing.clone(); storage[i].setAmount(existing.getAmount() + add); remaining -= add; }
        }
        for (int i = 0; i < storage.length && remaining > 0; i++) {
            if (storage[i] != null && !storage[i].getType().isAir()) continue;
            int add = Math.min(remaining, Math.min(item.getMaxStackSize(), player.getInventory().getMaxStackSize()));
            storage[i] = item.clone(); storage[i].setAmount(add); remaining -= add;
        }
        if (remaining > 0) { messages.send(player, "inventory-full"); return; }
        player.getInventory().setStorageContents(storage);
        messages.amount(player, amount);
    }
}
