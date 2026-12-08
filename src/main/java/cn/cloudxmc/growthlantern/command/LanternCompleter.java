package cn.cloudxmc.growthlantern.command;

import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import java.util.List;
import java.util.Locale;

public final class LanternCompleter implements TabCompleter {
    @Override public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission("growthlantern.admin")) return List.of();
        List<String> options = args.length == 1 ? List.of("give", "reload", "help") :
            args.length == 2 && args[0].equalsIgnoreCase("give") ? List.of("1", "8", "16", "32", "64") : List.of();
        String partial = args.length == 0 ? "" : args[args.length - 1].toLowerCase(Locale.ROOT);
        return options.stream().filter(value -> value.startsWith(partial)).toList();
    }
}
