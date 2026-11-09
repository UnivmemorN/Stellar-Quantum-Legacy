package dev.stellarquantum.steam;

import com.tterrag.registrate.util.entry.BlockEntry;

import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/**
 * The dedicated dirt evaporation bed of the heat evaporation pond.
 *
 * <p>The block is a plain dirt-like casing: hardness and resistance 0.5, vanilla dirt sound,
 * shovel-mineable and no creature spawning. The texture is the source 1.9
 * {@code evaporation_bed} texture copied verbatim, not a generated replacement.</p>
 */
public final class EvaporationBlocks {

    public static final BlockEntry<Block> DIRT_EVAPORATION_BED = GTSteamModern.REGISTRATE
            .block("evaporation_bed_dirt", Block::new)
            .initialProperties(() -> Blocks.DIRT)
            .properties(properties -> properties.strength(0.5F, 0.5F).isValidSpawn(
                    (state, level, pos, entityType) -> false))
            .item(BlockItem::new)
            .build()
            .register();

    private EvaporationBlocks() {}

    public static void init() {
        // Load the block definition before Forge's block registry event.
    }
}
