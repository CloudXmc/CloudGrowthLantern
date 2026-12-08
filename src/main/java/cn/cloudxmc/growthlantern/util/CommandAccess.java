package cn.cloudxmc.growthlantern.util;

import cn.cloudxmc.growthlantern.config.MessageManager;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public final class CommandAccess {
    private final MessageManager messages;
    public CommandAccess(MessageManager messages) { this.messages = messages; }
    public boolean admin(CommandSender sender) {
        if (sender.hasPermission("growthlantern.admin")) return true;
        messages.send(sender, "no-permission"); return false;
    }
    public Player player(CommandSender sender) {
        if (sender instanceof Player player) return player;
        messages.send(sender, "player-only"); return null;
    }
}
