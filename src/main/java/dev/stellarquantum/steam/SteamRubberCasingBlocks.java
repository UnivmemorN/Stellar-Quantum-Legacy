package dev.stellarquantum.steam;

import com.tterrag.registrate.util.entry.BlockEntry;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** The two dedicated wooden casings of the GTSteam 1.9 coagulation tank. */
public final class SteamRubberCasingBlocks {
    public static final BlockEntry<Block> REINFORCED_TREATED_WOOD_WALL = GTSteamModern.REGISTRATE
            .block("reinforced_treated_wood_wall", Block::new)
            .initialProperties(() -> Blocks.OAK_PLANKS)
            .properties(properties -> properties.strength(2.0F, 6.0F).isValidSpawn(
                    (state, level, pos, entityType) -> false))
            .item(BlockItem::new)
            .build()
            .register();
    public static final BlockEntry<Block> REINFORCED_TREATED_WOOD_BOTTOM = GTSteamModern.REGISTRATE
            .block("reinforced_treated_wood_bottom", Block::new)
            .initialProperties(() -> Blocks.OAK_PLANKS)
            .properties(properties -> properties.strength(2.0F, 6.0F).isValidSpawn(
                    (state, level, pos, entityType) -> false))
            .item(BlockItem::new)
            .build()
            .register();

    private SteamRubberCasingBlocks() {}

    public static void init() {
        // Load both block definitions before Forge's block registry event.
    }
}
