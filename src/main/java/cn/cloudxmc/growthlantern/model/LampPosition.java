package cn.cloudxmc.growthlantern.model;

import java.util.UUID;

/** 唯一跨线程传播的数据：没有 World、Entity 等 live 引用。 */
public record LampPosition(UUID entityId, UUID worldId, double x, int y, double z) {
    public boolean covers(int blockX, int blockY, int blockZ) {
        double dx = blockX + .5 - x;
        double dz = blockZ + .5 - z;
        return Math.abs(blockY - y) <= 3 && dx * dx + dz * dz <= 9.000001;
    }
    public int chunkX() { return ((int) Math.floor(x)) >> 4; }
    public int chunkZ() { return ((int) Math.floor(z)) >> 4; }
}
