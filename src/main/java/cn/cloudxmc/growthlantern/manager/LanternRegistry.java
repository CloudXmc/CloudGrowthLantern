package cn.cloudxmc.growthlantern.manager;

import cn.cloudxmc.growthlantern.api.LanternBlockAdapter;
import cn.cloudxmc.growthlantern.config.LanternStore;
import cn.cloudxmc.growthlantern.config.PluginSettings;
import cn.cloudxmc.growthlantern.model.LampPosition;
import cn.cloudxmc.growthlantern.util.SchedulerUtil;
import cn.cloudxmc.growthlantern.util.TaskHandle;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicBoolean;

/** 跨 Region 查询仅使用方块坐标快照，绝不查询别区方块。 */
public final class LanternRegistry implements AutoCloseable {
    private static final long HEARTBEAT_TTL = 3_000_000_000L;
    private final PluginSettings config;
    private final SchedulerUtil scheduler;
    private final LanternBlockAdapter blocks;
    private final LanternStore store;
    private final RangeParticles particles;
    private final ConcurrentMap<UUID, LampPosition> known = new ConcurrentHashMap<>();
    private final ConcurrentMap<ChunkKey, java.util.Set<UUID>> knownChunks = new ConcurrentHashMap<>();
    private final ConcurrentMap<UUID, Session> active = new ConcurrentHashMap<>();
    private final ConcurrentMap<UUID, Reservation> reservations = new ConcurrentHashMap<>();
    private final ConcurrentMap<ChunkKey, ConcurrentMap<UUID, Session>> chunks = new ConcurrentHashMap<>();
    // 锁内只更改有界内存索引，不访问 live state、文件或调度器。
    private final Object admission = new Object();
    private final AtomicBoolean dirty = new AtomicBoolean();
    private volatile boolean closed;

    public LanternRegistry(PluginSettings config, SchedulerUtil scheduler, LanternBlockAdapter blocks, LanternStore store) {
        this.config = config; this.scheduler = scheduler; this.blocks = blocks; this.store = store;
        this.particles = new RangeParticles(scheduler);
    }
    public void start(List<LampPosition> saved) {
        saved.stream().limit(4096).forEach(this::remember);
        restoreKnown();
        scheduler.asyncTimer(this::flush, 2);
    }
    public UUID reserve(Location location) {
        if (closed || !scheduler.isOwner(location)) return null;
        LampPosition position = blocks.position(location);
        UUID id = position.entityId();
        synchronized (admission) {
            if (closed || reservations.containsKey(id)) return null;
            if (!known.containsKey(id) && known.size() + reservations.size() >= config.current().maxActive()) return null;
            UUID ticket = UUID.randomUUID();
            reservations.put(id, new Reservation(position, ticket));
            return ticket;
        }
    }
    public UUID reservation(Location location) {
        var reservation = reservations.get(blocks.position(location).entityId());
        return reservation == null ? null : reservation.ticket();
    }
    public void cancelReservation(Location location, UUID ticket) {
        if (ticket != null) reservations.computeIfPresent(blocks.position(location).entityId(),
            (id, reservation) -> reservation.ticket().equals(ticket) ? null : reservation);
    }
    /** 事件返回至少一 tick 后复核；只有真正放置的方块才记入存档。 */
    public void confirm(Location location, UUID ticket) {
        try { observe(location); }
        finally { cancelReservation(location, ticket); }
    }
    public void observe(Location location) {
        if (closed || !scheduler.isOwner(location)) return;
        World world = location.getWorld();
        if (!world.isChunkLoaded(location.getBlockX() >> 4, location.getBlockZ() >> 4)) return;
        LampPosition position = blocks.position(location);
        if (!blocks.matches(location.getBlock(), config.current().lanternId())) {
            destroyed(position.entityId()); return;
        }
        Session session = new Session(position);
        synchronized (admission) {
            if (closed || active.containsKey(position.entityId())) return;
            if (!known.containsKey(position.entityId()) && known.size() >= 4096) return;
            remember(position);
            if (active.size() >= config.current().maxActive()) return;
            active.put(position.entityId(), session);
            chunks.compute(key(position), (key, bucket) -> {
                if (bucket == null) bucket = new ConcurrentHashMap<>();
                bucket.put(position.entityId(), session);
                return bucket;
            });
        }
        try { heartbeat(location, session); }
        catch (RuntimeException | LinkageError error) { deactivate(position.entityId(), session); throw error; }
    }
    private void heartbeat(Location location, Session session) {
        UUID id = session.position.entityId();
        if (closed || active.get(id) != session) return;
        if (!scheduler.isOwner(location)) { deactivate(id, session); return; }
        World world = location.getWorld();
        if (!world.isChunkLoaded(location.getBlockX() >> 4, location.getBlockZ() >> 4)) {
            deactivate(id, session); return;
        }
        if (!blocks.matches(location.getBlock(), config.current().lanternId())) {
            destroyed(id); return;
        }
        session.heartbeat = System.nanoTime();
        var settings = config.current();
        if (settings.particlesEnabled() && session.ticks >= session.nextRing) {
            session.nextRing = session.ticks + settings.particlePeriod();
            particles.draw(world, session.position, settings, () -> !closed && active.get(id) == session);
        }
        session.ticks += 10;
        TaskHandle task = scheduler.region(location, () -> {
            try { heartbeat(location, session); }
            catch (RuntimeException | LinkageError error) { deactivate(id, session); throw error; }
        }, 10);
        session.task = task;
        if (closed || active.get(id) != session) task.cancel();
    }
    private static ChunkKey key(LampPosition position) { return new ChunkKey(position.worldId(), position.chunkX(), position.chunkZ()); }
    private void remember(LampPosition position) {
        synchronized (admission) {
            if (closed) return;
            LampPosition previous = known.put(position.entityId(), position);
            if (position.equals(previous)) return;
            knownChunks.computeIfAbsent(key(position), key -> ConcurrentHashMap.newKeySet()).add(position.entityId());
            dirty.set(true);
        }
    }
    private void deactivate(UUID id, Session session) {
        if (!active.remove(id, session)) return;
        chunks.computeIfPresent(key(session.position), (key, bucket) -> {
            bucket.remove(id, session); return bucket.isEmpty() ? null : bucket;
        });
        TaskHandle task = session.task;
        if (task != null) task.cancel();
    }
    public void unloadChunk(World world, int x, int z) {
        ChunkKey chunk = new ChunkKey(world.getUID(), x, z);
        reservations.forEach((id, reservation) -> {
            if (!key(reservation.position()).equals(chunk)) return;
            var position = reservation.position();
            Location location = new Location(world, position.x(), position.y(), position.z());
            // ChunkUnloadEvent 尚在 owner 且区块仍有效，补记确认窗口内真正落地的方块。
            if (scheduler.isOwner(location) && blocks.matches(location.getBlock(), config.current().lanternId())) remember(position);
            reservations.remove(id, reservation);
        });
        var bucket = chunks.get(chunk);
        if (bucket != null) bucket.forEach(this::deactivate);
    }
    private void destroyed(UUID id) {
        Session session = active.get(id);
        if (session != null) deactivate(id, session);
        synchronized (admission) {
            LampPosition previous = known.remove(id);
            if (previous != null) {
                knownChunks.computeIfPresent(key(previous), (key, ids) -> {
                    ids.remove(id); return ids.isEmpty() ? null : ids;
                });
                dirty.set(true);
            }
        }
    }
    public boolean covers(UUID world, int x, int y, int z) {
        if (closed) return false;
        long now = System.nanoTime();
        for (int cx = (x - 3) >> 4; cx <= (x + 3) >> 4; cx++) {
            for (int cz = (z - 3) >> 4; cz <= (z + 3) >> 4; cz++) {
                var bucket = chunks.get(new ChunkKey(world, cx, cz));
                if (bucket == null) continue;
                for (Session session : bucket.values()) {
                    if (active.get(session.position.entityId()) == session
                            && now - session.heartbeat <= HEARTBEAT_TTL && session.position.covers(x, y, z)) return true;
                }
            }
        }
        return false;
    }
    public boolean mayRestore(UUID world, int x, int z) { return knownChunks.containsKey(new ChunkKey(world, x, z)); }
    public void restoreKnown() {
        if (closed) return;
        known.values().stream().map(LanternRegistry::key).distinct().forEach(key -> {
            World world = Bukkit.getWorld(key.world());
            if (world != null) restoreChunk(world, key.x(), key.z());
        });
    }
    public void restoreChunk(World world, int x, int z) {
        if (closed) return;
        Location anchor = new Location(world, x * 16 + .5, 64, z * 16 + .5);
        scheduler.region(anchor, () -> {
            if (closed || !scheduler.isOwner(anchor) || !world.isChunkLoaded(x, z)) return;
            var ids = knownChunks.get(new ChunkKey(world.getUID(), x, z));
            if (ids == null) return;
            for (UUID id : ids) {
                LampPosition position = known.get(id);
                if (position != null) observe(new Location(world, position.x(), position.y(), position.z()));
            }
        }, 2);
    }
    public void refresh() {
        active.forEach(this::deactivate);
        scheduler.global(this::restoreKnown);
    }
    private void flush() {
        List<LampPosition> snapshot;
        synchronized (admission) {
            if (closed || !dirty.getAndSet(false)) return;
            snapshot = List.copyOf(known.values());
        }
        store.save(snapshot);
    }
    @Override public void close() {
        List<LampPosition> snapshot;
        synchronized (admission) { closed = true; snapshot = List.copyOf(known.values()); }
        active.forEach(this::deactivate);
        chunks.clear(); store.close(snapshot);
        known.clear(); knownChunks.clear(); reservations.clear();
    }
    private record ChunkKey(UUID world, int x, int z) { }
    private record Reservation(LampPosition position, UUID ticket) { }
    private static final class Session {
        private final LampPosition position;
        private volatile long heartbeat = System.nanoTime();
        private volatile TaskHandle task;
        private long ticks, nextRing;
        private Session(LampPosition position) { this.position = position; }
    }
}
