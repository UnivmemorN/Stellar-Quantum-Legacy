package dev.stellarquantum.steam;

import com.tterrag.registrate.util.entry.BlockEntry;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/**
 * Structure casings shared by the 1.9 non-thermal utility multiblocks.
 *
 * <p>GTSteam 1.9 registers these as {@code BlockMultiblockCasing0.TANK_WALL} and
 * {@code BlockMultiblockCasing1.SOLAR_COLLECTOR}. They carry no tile entity and are used both as
 * the large fluid tank's shell and as the solar boiler's heat collector surface.</p>
 */
public final class UtilityBlocks {
    public static final BlockEntry<Block> SOLAR_COLLECTOR = GTSteamModern.REGISTRATE
            .block("solar_collector", Block::new)
            .initialProperties(() -> Blocks.IRON_BLOCK)
            .properties(properties -> properties.strength(5.0F, 10.0F)
                    .isValidSpawn((state, level, pos, entityType) -> false))
            .item(BlockItem::new).build()
            .register();

    public static final BlockEntry<Block> TANK_WALL = GTSteamModern.REGISTRATE
            .block("tank_wall", Block::new)
            .initialProperties(() -> Blocks.IRON_BLOCK)
            .properties(properties -> properties.strength(5.0F, 10.0F)
                    .isValidSpawn((state, level, pos, entityType) -> false))
            .item(BlockItem::new).build()
            .register();

    private UtilityBlocks() {}

    public static void init() {
        // Load the block definitions before Forge fires the block registry event.
    }
}
