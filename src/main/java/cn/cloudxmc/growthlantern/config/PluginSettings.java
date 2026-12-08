package cn.cloudxmc.growthlantern.config;

import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import java.io.File;
import java.io.IOException;
import java.util.Set;
import java.util.stream.Collectors;

public final class PluginSettings {
    private final JavaPlugin plugin;
    private volatile Settings current;
    public PluginSettings(JavaPlugin plugin) { this.plugin = plugin; }
    public Settings current() { return current; }

    public void reload() throws Exception {
        File file = new File(plugin.getDataFolder(), "config.yml");
        if (!file.exists()) plugin.saveResource("config.yml", false);
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.load(file);
        String id = yaml.getString("lantern.id", "cloudx:growth_lantern");
        if (!id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) throw new IOException("灯笼 ID 格式无效");
        Set<Material> vanilla = yaml.getStringList("growth.vanilla-crops").stream().map(name -> {
            Material material = Material.matchMaterial(name);
            if (material == null || !material.isBlock()) throw new IllegalArgumentException("作物材质无效: " + name);
            return material;
        }).collect(Collectors.toUnmodifiableSet());
        double chance = yaml.getDouble("growth.bonus-chance", .35);
        double height = yaml.getDouble("particles.height", .12);
        if (!Double.isFinite(chance) || chance < 0 || chance > 1 || !Double.isFinite(height) || height < .05 || height > 1) {
            throw new IOException("概率或粒子高度超出范围");
        }
        current = new Settings(id, range(yaml.getInt("lantern.max-active", 1024), 1, 4096),
            range(yaml.getInt("growth.speed", 10), 1, 10), chance,
            vanilla, Set.copyOf(yaml.getStringList("growth.custom-crops")), yaml.getBoolean("particles.enabled", true),
            range(yaml.getInt("particles.period-ticks", 20), 10, 200), range(yaml.getInt("particles.points", 48), 16, 96), height);
    }
    private static int range(int value, int min, int max) {
        if (value < min || value > max) throw new IllegalArgumentException("配置整数超出范围: " + value);
        return value;
    }
    public record Settings(String lanternId, int maxActive, int speed, double bonusChance, Set<Material> vanillaCrops,
        Set<String> customCrops, boolean particlesEnabled, int particlePeriod, int particlePoints, double particleHeight) { }
}
