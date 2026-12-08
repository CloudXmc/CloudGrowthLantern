package cn.cloudxmc.growthlantern.config;

import cn.cloudxmc.growthlantern.model.LampPosition;
import cn.cloudxmc.growthlantern.util.SchedulerUtil;
import org.bukkit.configuration.file.YamlConfiguration;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.AtomicMoveNotSupportedException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;

/** 恢复坐标索引；CE 自身负责真实方块持久化，本文件不代替区块存档。 */
public final class LanternStore {
    private final Path path;
    private final Logger logger;
    private final SchedulerUtil scheduler;
    private final AtomicReference<List<LampPosition>> pending = new AtomicReference<>();
    private final AtomicBoolean writing = new AtomicBoolean();
    private java.nio.channels.FileChannel lockChannel;
    private java.nio.channels.FileLock lock;
    private boolean stopping;
    private final java.util.concurrent.CountDownLatch completion = new java.util.concurrent.CountDownLatch(1);
    private cn.cloudxmc.growthlantern.util.TaskHandle shutdownBarrier;
    public LanternStore(Path path, Logger logger, SchedulerUtil scheduler) {
        this.path = path; this.logger = logger; this.scheduler = scheduler;
    }
    // 仅插件启动生命周期读取，绝不从 Region 生长/放置回调读取文件。
    public List<LampPosition> load() throws Exception {
        Files.createDirectories(path.getParent());
        lockChannel = java.nio.channels.FileChannel.open(path.resolveSibling(path.getFileName() + ".lock"),
            java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.WRITE);
        try {
            lock = lockChannel.tryLock();
            if (lock == null) throw new java.io.IOException("旧实例正在保存，请稍后重新启用");
            List<LampPosition> result = read();
            shutdownBarrier = scheduler.shutdownBarrier(completion);
            return result;
        } catch (Exception error) { release(); throw error; }
    }
    private List<LampPosition> read() throws Exception {
        if (!Files.exists(path)) return List.of();
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.load(path.toFile());
        List<LampPosition> result = new ArrayList<>();
        var section = yaml.getConfigurationSection("lanterns");
        if (section == null) return List.of();
        for (String key : section.getKeys(false)) {
            if (result.size() >= 4096) break;
            String base = "lanterns." + key + ".";
            double x = yaml.getDouble(base + "x"), z = yaml.getDouble(base + "z");
            if (!Double.isFinite(x) || !Double.isFinite(z) || Math.abs(x) > 30000000 || Math.abs(z) > 30000000) continue;
            result.add(new LampPosition(UUID.fromString(key), UUID.fromString(yaml.getString(base + "world", "")), x, yaml.getInt(base + "y"), z));
        }
        return List.copyOf(result);
    }
    public synchronized void save(List<LampPosition> snapshot) {
        if (stopping) return;
        pending.set(List.copyOf(snapshot));
        startWriter();
    }
    public synchronized void close(List<LampPosition> snapshot) {
        if (stopping) return;
        stopping = true;
        pending.set(List.copyOf(snapshot));
        startWriter();
    }
    private void release() {
        try { if (lock != null && lock.isValid()) lock.release(); }
        catch (java.io.IOException error) { logger.warning("释放坐标存储锁失败：" + error.getMessage()); }
        try { if (lockChannel != null) lockChannel.close(); }
        catch (java.io.IOException error) { logger.warning("关闭坐标存储文件失败：" + error.getMessage()); }
        completion.countDown();
        if (shutdownBarrier != null) shutdownBarrier.cancel();
    }
    private synchronized void startWriter() {
        if (!writing.compareAndSet(false, true)) return;
        scheduler.fileIO(() -> {
            while (true) {
                List<LampPosition> snapshot;
                synchronized (LanternStore.this) {
                    snapshot = pending.getAndSet(null);
                    if (snapshot == null) { writing.set(false); if (stopping) release(); return; }
                }
                write(snapshot);
            }
        });
    }
    private void write(List<LampPosition> snapshot) {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.options().setHeader(List.of("灯笼恢复坐标，自动维护，请勿手动修改。", "UUID 由世界和方块坐标生成；world 为世界 UUID；x/z 为方块中心，y 为格底高度。", "上限 4096；不保存玩家、背包或区块数据；不用于强制加载区块。"));
        yaml.createSection("lanterns");
        for (LampPosition position : snapshot) {
            String base = "lanterns." + position.entityId() + ".";
            yaml.set(base + "world", position.worldId().toString());
            yaml.set(base + "x", position.x()); yaml.set(base + "y", position.y()); yaml.set(base + "z", position.z());
        }
        try {
            Files.createDirectories(path.getParent());
            Path temporary = path.resolveSibling(path.getFileName() + ".tmp");
            Files.writeString(temporary, yaml.saveToString(), java.nio.charset.StandardCharsets.UTF_8);
            try { Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
            catch (AtomicMoveNotSupportedException ignored) { Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING); }
        } catch (Exception error) { logger.warning("保存灯笼恢复坐标失败：" + error.getMessage()); }
    }
}
