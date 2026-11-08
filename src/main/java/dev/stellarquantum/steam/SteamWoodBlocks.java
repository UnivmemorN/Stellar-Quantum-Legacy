package dev.stellarquantum.steam;

import com.tterrag.registrate.util.entry.BlockEntry;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/**
 * GTSteam 1.9 sealed wood structure casings. The steam brewing vat is built from these blocks, so
 * they are registered next to the material instead of being merged into the galvanized porcelain
 * casing block.
 */
public final class SteamWoodBlocks {
    public static final BlockEntry<Block> SEALED_WOOD_WALL = GTSteamModern.REGISTRATE
            .block("sealed_wood_wall", Block::new)
            .initialProperties(() -> Blocks.IRON_BLOCK)
            .properties(properties -> properties.strength(5.0F, 10.0F)
                    .isValidSpawn((state, level, pos, entityType) -> false))
            .item(BlockItem::new).build()
            .register();
    public static final BlockEntry<Block> SEALED_WOOD_BOTTOM = GTSteamModern.REGISTRATE
            .block("sealed_wood_bottom", Block::new)
            .initialProperties(() -> Blocks.IRON_BLOCK)
            .properties(properties -> properties.strength(5.0F, 10.0F)
                    .isValidSpawn((state, level, pos, entityType) -> false))
            .item(BlockItem::new).build()
            .register();

    private SteamWoodBlocks() {}

    public static void init() {
        // Load the block and item definitions before Forge fires the registry events.
    }
}
