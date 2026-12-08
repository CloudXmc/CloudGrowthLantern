package cn.cloudxmc.growthlantern.manager;

import cn.cloudxmc.growthlantern.config.PluginSettings;
import cn.cloudxmc.growthlantern.model.LampPosition;
import cn.cloudxmc.growthlantern.util.SchedulerUtil;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.World;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

public final class RangeParticles {
    private static final Particle.DustOptions BLUE = new Particle.DustOptions(Color.fromRGB(65, 170, 255), .8f);
    private final SchedulerUtil scheduler;
    public RangeParticles(SchedulerUtil scheduler) { this.scheduler = scheduler; }
    public void draw(World world, LampPosition position, PluginSettings.Settings settings, BooleanSupplier active) {
        // 仅任务内部使用的局部集合，不在 Region 之间共享可变集合。
        Map<Long, List<Point>> chunks = new HashMap<>();
        for (int i = 0; i < settings.particlePoints(); i++) {
            double angle = 2 * Math.PI * i / settings.particlePoints();
            Point point = new Point(position.x() + 3 * Math.cos(angle), position.y() + settings.particleHeight(), position.z() + 3 * Math.sin(angle));
            int cx = ((int) Math.floor(point.x())) >> 4, cz = ((int) Math.floor(point.z())) >> 4;
            chunks.computeIfAbsent((((long) cx) << 32) ^ (cz & 0xffffffffL), key -> new ArrayList<>()).add(point);
        }
        for (List<Point> points : chunks.values()) {
            List<Point> snapshot = List.copyOf(points);
            Point first = snapshot.getFirst();
            Location anchor = new Location(world, first.x(), first.y(), first.z());
            scheduler.region(anchor, () -> {
                if (!active.getAsBoolean() || !scheduler.isOwner(anchor) || !world.isChunkLoaded(anchor.getBlockX() >> 4, anchor.getBlockZ() >> 4)) return;
                for (Point point : snapshot) world.spawnParticle(Particle.DUST, point.x(), point.y(), point.z(), 1, 0, 0, 0, 0, BLUE);
            });
        }
    }
    private record Point(double x, double y, double z) { }
}
