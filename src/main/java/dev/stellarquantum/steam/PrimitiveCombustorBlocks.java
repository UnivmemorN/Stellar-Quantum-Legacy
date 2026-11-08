package dev.stellarquantum.steam;

import com.tterrag.registrate.util.entry.BlockEntry;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/**
 * GTSteam 1.9 pressure tanks and fireboxes, the four structure blocks of the primitive
 * combustor batch.
 *
 * <p>In the 1.9 source these are {@code BlockMultiblockCasing1.LOW_PRESSURE_TANK} /
 * {@code HIGH_PRESSURE_TANK} and {@code BlockFireboxCasing0.ITEM_FIREBOX} /
 * {@code FLUID_FIREBOX}. The barrels are plain casing blocks with no tile entity; the
 * controller owns all working state. The fireboxes are deliberately not active blocks: the
 * source firebox block states only switched the casing renderer, while this port draws the
 * active overlay on the controller.</p>
 *
 * <p>Textures are the native GTM 7.5.3 casings/fireboxes (native assets are reused, no new
 * PNG is shipped): the low pressure tank uses the bronze plated brick casing, the high
 * pressure tank the solid steel casing, and the two fireboxes the bronze/steel native firebox
 * textures.</p>
 */
public final class PrimitiveCombustorBlocks {

    /** Source {@code LOW_PRESSURE_TANK}: low pressure boiler shell. */
    public static final BlockEntry<Block> LOW_PRESSURE_TANK = casing("low_pressure_tank");
    /** Source {@code HIGH_PRESSURE_TANK}: high pressure boiler shell. */
    public static final BlockEntry<Block> HIGH_PRESSURE_TANK = casing("high_pressure_tank");
    /** Source {@code ITEM_FIREBOX}: solid fuel firebox floor. */
    public static final BlockEntry<Block> ITEM_FIREBOX = casing("item_firebox");
    /** Source {@code FLUID_FIREBOX}: liquid fuel firebox floor. */
    public static final BlockEntry<Block> FLUID_FIREBOX = casing("fluid_firebox");

    private static BlockEntry<Block> casing(String name) {
        return GTSteamModern.REGISTRATE
                .block(name, Block::new)
                .initialProperties(() -> Blocks.IRON_BLOCK)
                .properties(properties -> properties.strength(5.0F, 10.0F)
                        .isValidSpawn((state, level, pos, entityType) -> false))
                .item(BlockItem::new).build()
                .register();
    }

    /** The pressure tank of {@code profile}'s grade. */
    public static BlockEntry<Block> tankFor(PrimitiveCombustorProfile profile) {
        return profile.highPressure() ? HIGH_PRESSURE_TANK : LOW_PRESSURE_TANK;
    }

    /** The firebox matching {@code profile}'s fuel family. */
    public static BlockEntry<Block> fireboxFor(PrimitiveCombustorProfile profile) {
        return profile.fluidFuel() ? FLUID_FIREBOX : ITEM_FIREBOX;
    }

    private PrimitiveCombustorBlocks() {}

    public static void init() {
        // Load the block definitions before Forge fires the block registry event.
    }
}
