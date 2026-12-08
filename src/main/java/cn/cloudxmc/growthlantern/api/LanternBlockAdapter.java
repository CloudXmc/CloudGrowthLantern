package cn.cloudxmc.growthlantern.api;

import cn.cloudxmc.growthlantern.model.LampPosition;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.api.CraftEngineItems;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** CE 公开方块与物品 API；调用者在读取方块前确认 Region owner。 */
public final class LanternBlockAdapter {
    public boolean matches(Block block, String id) {
        var state = CraftEngineBlocks.getCustomBlockState(block);
        return state != null && state.owner().value().id().toString().equals(id);
    }
    public LampPosition position(Location location) {
        int x = location.getBlockX(), y = location.getBlockY(), z = location.getBlockZ();
        UUID world = location.getWorld().getUID();
        UUID id = UUID.nameUUIDFromBytes((world + ":" + x + ":" + y + ":" + z).getBytes(StandardCharsets.UTF_8));
        return new LampPosition(id, world, x + .5, y, z + .5);
    }
    public ItemStack item(String id, Player player) {
        var definition = CraftEngineItems.byId(id);
        return definition == null ? null : definition.buildBukkitItem(player);
    }
}
