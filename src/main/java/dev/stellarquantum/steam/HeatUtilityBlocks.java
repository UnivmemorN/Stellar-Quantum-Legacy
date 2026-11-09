package dev.stellarquantum.steam;

import com.tterrag.registrate.util.entry.BlockEntry;

import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/**
 * Structure casings owned by the final thermal utility batch.
 *
 * <p>{@link #BASIC_SERPENTINE} is the 1.9 {@code BlockSerpentine.SerpentineType.BASIC} element
 * used by the interior of the heat radiator. The real source class exists at
 * {@code meowmel/gtsteam/common/block/blocks/BlockSerpentine.java}: it extends a variant active
 * block with {@code Material.IRON}, {@code setHardness(0.5f)}, {@code setResistance(0.5f)},
 * {@code SoundType.METAL}, no creature spawns and {@code setHarvestLevel("wrench", 2)}. The single
 * source variant ({@code BASIC}) has no bloom and no ticking behaviour, so the port is one plain
 * block with the source strength, the metal base properties and the source-like wrench/pickaxe
 * harvest role (see the block loot table and block tags). Its texture is the exact 1.9
 * {@code assets/gregtech/textures/blocks/casings/serpentine/serpentine.png} (the unused
 * {@code _serpentine_bloom} variant is not shipped). Its survival workbench recipe is supplied by
 * the separate survival-access batch.</p>
 */
public final class HeatUtilityBlocks {

    public static final BlockEntry<Block> BASIC_SERPENTINE = GTSteamModern.REGISTRATE
            .block("basic_serpentine", Block::new)
            // Blocks.IRON_BLOCK supplies the source material base (metal sound, tool required);
            // the source's 0.5F hardness/resistance are applied on top of it.
            .initialProperties(() -> Blocks.IRON_BLOCK)
            .properties(properties -> properties.strength(0.5F, 0.5F)
                    .isValidSpawn((state, level, pos, entityType) -> false))
            .item(BlockItem::new).build()
            .register();

    private HeatUtilityBlocks() {}

    public static void init() {
        // Load the block definitions before Forge fires the block registry event.
    }
}
