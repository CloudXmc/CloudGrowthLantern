package cn.cloudxmc.growthlantern.util;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.plugin.Plugin;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;

/** 唯一调度入口；除启动探测外均调用正式 API。 */
public final class SchedulerUtil implements AutoCloseable {
    private static Boolean folia;
    private final Plugin plugin;
    private final Set<Token> tasks = ConcurrentHashMap.newKeySet();
    private volatile boolean closed;
    // 只接收不可变文件快照。队列有界；停用时让已提交的最后一份快照写完，不阻塞 Region。
    private final ThreadPoolExecutor fileWriter = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS,
        new ArrayBlockingQueue<>(2), runnable -> {
            Thread thread = new Thread(runnable, "CloudGrowthLantern-file-writer");
            thread.setDaemon(false);
            return thread;
        }, new ThreadPoolExecutor.AbortPolicy());

    public SchedulerUtil(Plugin plugin) {
        this.plugin = plugin;
        detect();
    }

    private static synchronized void detect() {
        if (folia != null) return;
        try {
            Class.forName("io.papermc.paper.threadedregions.RegionizedServer");
            folia = true;
        } catch (ClassNotFoundException ignored) {
            folia = false;
        }
    }

    public boolean isOwner(Location location) {
        return folia ? Bukkit.isOwnedByCurrentRegion(location) : Bukkit.isPrimaryThread();
    }

    public boolean isOwner(Entity entity) {
        return folia ? Bukkit.isOwnedByCurrentRegion(entity) : Bukkit.isPrimaryThread();
    }

    public TaskHandle region(Location location, Runnable action) {
        return region(location, action, 1);
    }

    public TaskHandle region(Location location, Runnable action, long delay) {
        Token token = token();
        if (!token.cancelled.get()) {
            Runnable callback = () -> token.once(action);
            if (folia) token.attach(Bukkit.getRegionScheduler().runDelayed(plugin, location, t -> callback.run(), Math.max(1, delay))::cancel);
            else token.attach(Bukkit.getScheduler().runTaskLater(plugin, callback, Math.max(1, delay))::cancel);
        }
        return token;
    }

    public TaskHandle entity(Entity entity, Runnable action) {
        Token token = token();
        if (!token.cancelled.get()) {
            if (folia) {
                var task = entity.getScheduler().runDelayed(plugin, t -> token.once(action), token::cancel, 1);
                if (task == null) token.cancel(); else token.attach(task::cancel);
            } else token.attach(Bukkit.getScheduler().runTaskLater(plugin, () -> token.once(action), 1)::cancel);
        }
        return token;
    }

    public TaskHandle entityTimer(Entity entity, Runnable action, Runnable retired, long period) {
        Token token = token();
        if (!token.cancelled.get()) {
            Runnable callback = () -> {
                if (closed || token.cancelled.get()) return;
                try { action.run(); } catch (RuntimeException | LinkageError error) { token.cancel(); throw error; }
            };
            if (folia) {
                var task = entity.getScheduler().runAtFixedRate(plugin, t -> callback.run(), () -> {
                    token.cancel();
                    if (!closed) retired.run();
                }, 1, Math.max(1, period));
                if (task == null) { token.cancel(); retired.run(); } else token.attach(task::cancel);
            } else token.attach(Bukkit.getScheduler().runTaskTimer(plugin, () -> {
                if (!entity.isValid()) { token.cancel(); retired.run(); } else callback.run();
            }, 1, Math.max(1, period))::cancel);
        }
        return token;
    }

    public TaskHandle asyncTimer(Runnable action, long seconds) {
        Token token = token();
        if (!token.cancelled.get()) {
            Runnable callback = () -> { if (!closed && !token.cancelled.get()) action.run(); };
            if (folia) token.attach(Bukkit.getAsyncScheduler().runAtFixedRate(plugin, t -> callback.run(), seconds, seconds, TimeUnit.SECONDS)::cancel);
            else token.attach(Bukkit.getScheduler().runTaskTimerAsynchronously(plugin, callback, seconds * 20, seconds * 20)::cancel);
        }
        return token;
    }

    public void fileIO(Runnable action) {
        if (!closed) fileWriter.execute(action);
    }

    /** 只有 JVM 退出线程等待文件完成，Region/Global/Entity 均不等待。 */
    public TaskHandle shutdownBarrier(java.util.concurrent.CountDownLatch completion) {
        Thread hook = new Thread(() -> {
            try {
                if (!completion.await(10, TimeUnit.SECONDS)) System.err.println("[CloudGrowthLantern] 坐标保存超过 10 秒，请检查磁盘状态。");
            } catch (InterruptedException error) { Thread.currentThread().interrupt(); }
        }, "CloudGrowthLantern-shutdown-save");
        Runtime.getRuntime().addShutdownHook(hook);
        return () -> {
            try { Runtime.getRuntime().removeShutdownHook(hook); }
            catch (IllegalStateException ignored) { /* JVM 已进入退出阶段，hook 自行结束。 */ }
        };
    }

    public TaskHandle global(Runnable action) {
        Token token = token();
        if (!token.cancelled.get()) {
            if (folia) token.attach(Bukkit.getGlobalRegionScheduler().run(plugin, t -> token.once(action))::cancel);
            else token.attach(Bukkit.getScheduler().runTask(plugin, () -> token.once(action))::cancel);
        }
        return token;
    }

    private Token token() {
        Token token = new Token();
        tasks.add(token);
        if (closed) token.cancel();
        return token;
    }

    @Override public void close() {
        closed = true;
        tasks.forEach(Token::cancel);
        tasks.clear();
        fileWriter.shutdown();
    }

    private final class Token implements TaskHandle {
        private final AtomicBoolean cancelled = new AtomicBoolean();
        private volatile Runnable cancelDelegate;
        void attach(Runnable delegate) {
            cancelDelegate = delegate;
            if (cancelled.get()) { cancelDelegate = null; delegate.run(); }
        }
        void once(Runnable action) {
            try { if (!closed && !cancelled.get()) action.run(); }
            finally { cancel(); }
        }
        @Override public void cancel() {
            if (!cancelled.compareAndSet(false, true)) return;
            Runnable delegate = cancelDelegate;
            cancelDelegate = null;
            if (delegate != null) delegate.run();
            tasks.remove(this);
        }
    }
}
