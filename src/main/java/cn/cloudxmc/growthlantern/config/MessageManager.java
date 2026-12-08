package cn.cloudxmc.growthlantern.config;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import java.io.File;

public final class MessageManager {
    private final JavaPlugin plugin;
    private final MiniMessage mini = MiniMessage.miniMessage();
    private volatile YamlConfiguration messages;
    public MessageManager(JavaPlugin plugin) { this.plugin = plugin; }
    public void reload() throws Exception {
        File file = new File(plugin.getDataFolder(), "messages.yml");
        if (!file.exists()) plugin.saveResource("messages.yml", false);
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.load(file);
        messages = yaml;
    }
    public Component text(String key) { return mini.deserialize(messages.getString(key, key)); }
    public void send(CommandSender sender, String key) {
        sender.sendMessage(mini.deserialize(messages.getString("prefix", "") + messages.getString(key, key)));
    }
    public void amount(CommandSender sender, int amount) {
        String input = messages.getString("prefix", "") + messages.getString("given", "");
        sender.sendMessage(mini.deserialize(input.replace("{amount}", "<amount>"), Placeholder.unparsed("amount", Integer.toString(amount))));
    }
    public void help(CommandSender sender) { messages.getStringList("help").forEach(line -> sender.sendMessage(mini.deserialize(line))); }
    /** 供后续界面复用的多色渐变；文本先转义，防止注入 MiniMessage 标签。 */
    public Component gradient(String text, String... colors) {
        if (colors.length < 2) return Component.text(text);
        for (String color : colors) if (!color.matches("#[0-9a-fA-F]{6}")) throw new IllegalArgumentException("RGB 格式无效");
        return mini.deserialize("<gradient:" + String.join(":", colors) + ">" + mini.escapeTags(text) + "</gradient>");
    }
}
