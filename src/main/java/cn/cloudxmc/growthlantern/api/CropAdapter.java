package cn.cloudxmc.growthlantern.api;

import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.property.IntegerProperty;
import net.momirealms.craftengine.core.block.property.Property;
import org.bukkit.Material;
import org.bukkit.block.data.Ageable;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.BlockData;

import java.util.Set;

/**
 * 原版与 CraftEngine 26.9.2 作物的只读状态适配，不修改年龄或多段方块。
 * 调用方应在作物所属 Region 获取 BlockData；本类不访问世界或相邻方块。
 */
public final class CropAdapter {
    private static final String RICE_ID = "kaleidoscopecookery:rice_crop";

    /** 判断白名单内作物是否尚未成熟，并排除多段作物的重复入口。 */
    public boolean canAccelerate(BlockData data, Set<Material> vanillaCrops,
                                 Set<String> customCrops) {
        // 必须先识别 CE：其底层载体材质不能误走原版作物判断。
        ImmutableBlockState customState = CraftEngineBlocks.getCustomBlockState(data);
        if (customState != null) {
            return canAccelerateCustom(customState, customCrops);
        }

        if (!vanillaCrops.contains(data.getMaterial()) || !(data instanceof Ageable ageable)) {
            return false;
        }
        // 瓶子草的上半株不独立追加骨粉，整株变化交给原版底段逻辑。
        if (data.getMaterial() == Material.PITCHER_CROP
                && (!(data instanceof Bisected bisected)
                || bisected.getHalf() != Bisected.Half.BOTTOM)) {
            return false;
        }
        return ageable.getAge() < ageable.getMaximumAge();
    }

    private boolean canAccelerateCustom(ImmutableBlockState state, Set<String> customCrops) {
        String id = state.owner().value().id().toString();
        if (!customCrops.contains(id)) {
            return false;
        }

        Property<?> ageProperty = state.owner().value().getProperty("age");
        if (!(ageProperty instanceof IntegerProperty age) || !state.contains(age)
                || state.get(age) >= age.max) {
            return false;
        }

        // 森罗水稻三段共用年龄，只接受 location=0；缺失契约时不猜测底段。
        // 其他配置为白名单的多段 CE 作物若也有 location，同样只接受底段。
        Property<?> locationProperty = state.owner().value().getProperty("location");
        if (locationProperty == null) {
            return !RICE_ID.equals(id);
        }
        return locationProperty instanceof IntegerProperty location
                && state.contains(location) && state.get(location) == 0;
    }
}
